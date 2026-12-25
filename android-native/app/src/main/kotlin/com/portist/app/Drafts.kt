package com.portist.app

import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.portist.core.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

/* ما كُتب ولم يُحفظ: يبقى على الجوال، ولا يغادر المستخدم نموذجاً فيه كلام دون سؤال */

/** of: نوع النموذج، name: ما يعرفه به صاحبه، كاسم العميل */
class Kept(val id: String, val of: String, val by: String, val at: Long, val name: String, val d: Doc) {
    fun toDoc() = doc("id" to id, "of" to of, "by" to by, "at" to at, "name" to name, "d" to d)
    companion object { fun of(x: Doc) = Kept(x.str("id"), x.str("of"), x.str("by"), x.long("at"), x.str("name"), x.obj("d")) }
}

/** مسودات هذا الجوال: تبقى بعد إغلاق التطبيق وتسجيل الخروج، ولا يراها إلا صاحبها. لا تصل إلى الخادم، وتُحذف بعد شهر من آخر تعديل */
class Drafts(app: PortistApp) {
    private val file = AtomicFile(File(app.filesDir, "drafts.json"))
    @OptIn(ExperimentalCoroutinesApi::class) private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val all = MutableStateFlow(try { Json.parseToJsonElement(String(file.readFully())).jsonArray.map { Kept.of(it.jsonObject) }.filter { System.currentTimeMillis() - it.at < 30 * 86_400_000L } } catch (_: Exception) { emptyList() })
    val list: StateFlow<List<Kept>> = all
    fun put(x: Kept) { if (x.by.isNotEmpty() && all.value.none { it.id == x.id && it.by == x.by && it.d == x.d }) edit { l -> l.filter { it.id != x.id || it.by != x.by } + x } }
    fun drop(id: String, by: String) { if (all.value.any { it.id == id && it.by == by }) edit { l -> l.filter { it.id != id || it.by != by } } }
    /** رسالة لم تُرسل: نص واحد لكل محادثة */
    fun text(id: String, by: String) = all.value.firstOrNull { it.id == id && it.by == by }?.d?.str("t").orEmpty()
    /** عدد النماذج التي لم تكتمل */
    fun mine(by: String) = all.value.count { it.by == by && it.of != "text" }
    private fun edit(f: (List<Kept>) -> List<Kept>) { all.update(f); scope.launch { val b = JsonArray(all.value.map { it.toDoc() }).toString().toByteArray(); try { val o = file.startWrite(); try { o.write(b); file.finishWrite(o) } catch (e: IOException) { file.failWrite(o) } } catch (_: IOException) {} } }
}

/** حال نموذج مفتوح. title: ما يُقال عند مغادرته دون حفظ */
class Draft internal constructor(private val model: AppModel, internal var title: String, internal val of: String, private val by: String, private val at: MutableState<Start>, now0: Doc, private val open: (Doc) -> Unit) {
    /** id: رقم المسودة، first: ما فُتح به النموذج، kept: فُتح من مسودة محفوظة */
    internal class Start(val id: String, val first: Doc, val kept: Boolean)
    internal var now by mutableStateOf(now0); internal var name = ""; internal var ready = true
    private var closed by mutableStateOf(false); private val changed by derivedStateOf { !closed && now != at.value.first }
    /** فيه ما سيضيع إن غادر */
    val dirty get() = ready && changed
    /** يُكتب على الجوال ما دام فيه ما لم يُحفظ، ويُمحى إن تراجع المستخدم عن كل ما كتبه */
    internal fun put() { val m = at.value; if (of.isEmpty() || closed || !ready) return; if (dirty || m.kept) model.drafts.put(Kept(m.id, of, by, System.currentTimeMillis(), name, now)) else model.drafts.drop(m.id, by) }
    /** حُفظ النموذج، أو اختار صاحبه تجاهله */
    fun done() { closed = true; if (of.isNotEmpty()) model.drafts.drop(at.value.id, by) }
    internal fun keep() { put(); closed = true; model.say("حُفظت المسودة على هذا الجوال") }
    /** نموذج جديد في الصفحة نفسها بعد حفظ الأول */
    fun again(first: Doc) { at.value = Start(newId("d"), first, false); now = first; closed = false }
    internal fun resume(x: Kept) { at.value = Start(x.id, x.d, true); now = x.d; open(x.d) }
    internal fun others(l: List<Kept>) = if (of.isEmpty() || dirty || at.value.kept || closed) emptyList() else l.filter { it.of == of && it.by == by && it.id != at.value.id }.sortedByDescending { it.at }
    internal fun remove(x: Kept) = model.drafts.drop(x.id, by)
    internal val drafts get() = model.drafts.list
    /** في نموذجي الفاتورة والعرض «مسودة» حالة للمستند نفسه على الخادم، فلا يحمل الاسم معنيين */
    internal val label get() = if (of == "invoice" || of == "quote") "حفظ على الجوال" else "حفظ كمسودة"
}
private val StartSaver = Saver<MutableState<Draft.Start>, String>({ m -> m.value.let { doc("id" to it.id, "first" to it.first, "kept" to it.kept).toString() } }, { s -> Json.parseToJsonElement(s).jsonObject.let { mutableStateOf(Draft.Start(it.str("id"), it.obj("first"), it.bool("kept"))) } })

/**
 * now: كل ما يكتبه المستخدم في النموذج، وopen يعيده إليه. of فارغ لتعديل سجل محفوظ: يُسأل قبل المغادرة ولا مسودة له، كي لا تُكتب نسخة قديمة فوق أحدث منها.
 * ready: وصلت بيانات النموذج إن كانت تُجلب.
 */
@Composable fun rememberDraft(model: AppModel, title: String, now: Doc, of: String = "", name: String = "", ready: Boolean = true, open: (Doc) -> Unit = {}): Draft {
    val at = rememberSaveable(ready, saver = StartSaver) { mutableStateOf(Draft.Start(newId("d"), now, false)) }; val by = remember { model.user.value?.id.orEmpty() }; val go by rememberUpdatedState(open)
    val x = remember(at, of) { Draft(model, title, of, by, at, now) { go(it) } }; SideEffect { x.title = title; x.ready = ready; x.name = name; x.now = now }
    if (of.isNotEmpty()) { LaunchedEffect(x, now) { delay(800); x.put() }; DisposableEffect(x) { onDispose { x.put() } } }
    return x
}

/** نموذج فيه ما لم يُحفظ: ثلاثة اختيارات، والرجوع يعني متابعة الكتابة */
@Composable internal fun Leave(x: Draft, stay: () -> Unit, go: () -> Unit) { val can = x.of.isNotEmpty()
    Question(x.title, if (can) "كتبت بيانات ولم تضغط حفظ. المسودة تبقى على هذا الجوال، وتجدها عند فتح النموذج من جديد." else "عدّلت بيانات ولم تضغط حفظ.", if (can) x.label else null, "متابعة الكتابة", "تجاهل ما كُتب", { x.keep(); go() }, stay, { x.done(); go() })
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Question(title: String, text: String, keep: String?, stay: String, drop: String, onKeep: () -> Unit, onStay: () -> Unit, onDrop: () -> Unit) = BasicAlertDialog(onStay) { val c = MaterialTheme.colorScheme; val m = MaterialTheme.shapes.medium; val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainer) { Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp, 24.dp, 24.dp, 16.dp), Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge); Text(text, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
        if (keep != null) { Button(onKeep, wide, shape = m) { Text(keep) }; OutlinedButton(onStay, wide, shape = m) { Text(stay) } } else Button(onStay, wide, shape = m) { Text(stay) }
        TextButton(onDrop, Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = c.error)) { Text(drop) }
    } }
}

/** أول النموذج: ما بدأه صاحبه من قبل ولم يكمله. يختفي حين يبدأ الكتابة، ويبقى محفوظاً */
@Composable internal fun Unfinished(x: Draft) { val all by x.drafts.collectAsStateWithLifecycle(); val l = x.others(all); var del by remember { mutableStateOf<Kept?>(null) }
    if (l.isNotEmpty()) Panel(pad = 0) { l.forEachIndexed { i, k -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSignals.current.line)
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(Icons.Outlined.EditNote, tint = LocalSignals.current.wait)
            Column(Modifier.weight(1f)) { Text(k.name.ifBlank { "بلا اسم" }, style = MaterialTheme.typography.titleSmall); Muted("مسودة لم تكتمل، ${clock(k.at)}") }
            TextButton({ x.resume(k) }) { Text("متابعة") }; IconButton({ del = k }) { Icon(Icons.Outlined.Close, "حذف المسودة", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
    } }
    del?.let { k -> Confirm("حذف المسودة؟", "يضيع ما كُتب فيها، ولم يصل إلى الخادم.", "حذف", true, { del = null }) { x.remove(k) } }
}

/** نص رسالة لم تُرسل: يبقى لمحادثته حتى تُرسل أو يُمسح. on: لا يُحفظ أثناء تعديل رسالة قديمة */
@Composable fun Unsent(model: AppModel, id: String, text: String, on: Boolean = true) { val by = remember { model.user.value?.id.orEmpty() }
    fun put(t: String) { if (t.isBlank()) model.drafts.drop(id, by) else model.drafts.put(Kept(id, "text", by, System.currentTimeMillis(), "", doc("t" to t))) }
    val last = rememberUpdatedState(text to on); LaunchedEffect(id, text, on) { if (on) { delay(400); put(text) } }; DisposableEffect(id) { onDispose { last.value.let { (t, ok) -> if (ok) put(t) } } }
}
@Composable fun unsent(model: AppModel, id: String) = remember { model.drafts.text(id, model.user.value?.id.orEmpty()) }
