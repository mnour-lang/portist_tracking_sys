package com.portist.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.autoSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException

/* مستندات الحمولات والشحنات: قائمتها وإضافتها وعرضها. من يرى ومن يضيف قرار الخادم (lib/docs.js)، وما هنا إخفاء للأزرار فقط */

/** الشحنة كلها، ومعها حمولاتها */
const val ALL = "-"
/** أصحاب المستندات في هذا المكان. حمولة استُلمت دون شبكة ولم تصل بعد لها مستنداتها أيضاً */
fun holders(d: Data, ship: String, cid: String): List<Holder> =
    if (ship == "WH") listOfNotNull(d.loads[cid]?.let { holderOfLoad(it) } ?: d.ops.firstOrNull { it.kind == FieldOp.Kind.LOAD && it.id == cid }?.let { holderOfLoad(it.args.obj("load"), cid) })
    else d.ships[ship]?.let { sh -> val l = cargoOf(sh).map { holderOf(sh, it) }; if (cid == ALL) listOf(holderOf(sh)) + l else l.filter { it.cid == cid } }.orEmpty()

/** مستندات حمولة أو شحنة كما هي الآن: ما على الخادم، وما ينتظر الإرسال من هذا الجوال، وما ينقص بعدهما */
class Attached(val items: List<Attachment>, val mine: List<FieldOp>, val lack: List<AttachKind>) { val n get() = items.size + mine.size }
fun AppModel.attached(d: Data, h: Holder): Attached { val at = attachments(h.ship, h.cid); val l = at?.of(h.cid).orEmpty(); val mine = d.ops.papers(h).filter { o -> l.none { it.id == o.id } }; val soon = mine.filter { it.waiting }.map { AttachKind.of(it.args.str("k")) }
    return Attached(l, mine, (at?.lack(h.cid) ?: d.missing.firstOrNull { it.ship == h.ship && it.cid == h.cid }?.kinds.orEmpty()) - soon.toSet()) }
/** ما ينقص الشحنة وحمولاتها، دون ما ينتظر الإرسال */
fun lackOf(d: Data, sh: Doc): List<Pair<String, List<AttachKind>>> = lacking(sh, d.missing.mapNotNull { m -> if (m.ship != sh.str("code")) return@mapNotNull null; val h = holders(d, m.ship, m.cid.ifEmpty { ALL }).firstOrNull() ?: return@mapNotNull null
    val soon = d.ops.papers(h).filter { it.waiting }.map { AttachKind.of(it.args.str("k")) }.toSet(); (m.kinds - soon).takeIf { it.isNotEmpty() }?.let { Missing(m.ship, m.cid, it) } })
/** أول أربعة، ثم عدد الباقي */
fun lackLines(l: List<Pair<String, List<AttachKind>>>) = l.take(if (l.size > 5) 4 else 5).map(::lackText) + if (l.size > 5) listOf("و${l.size - 4} غيرها") else emptyList()

/** سطر المستندات في بطاقة الحمولة وصفحتها: عددها، وما ينقص منها */
@Composable fun AttachLine(x: Attached, modifier: Modifier = Modifier, open: () -> Unit) = Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = open).heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val wait = LocalSignals.current.wait; val c = MaterialTheme.colorScheme
    Icon(Icons.Outlined.Description, null, Modifier.size(20.dp), c.primary)
    Column(Modifier.weight(1f)) { Text(if (x.n == 0) "المستندات" else "المستندات (${x.n})", color = c.primary, style = MaterialTheme.typography.titleSmall); if (x.lack.isNotEmpty()) Text("ينقص: ${kindsText(x.lack)}", color = wait, style = MaterialTheme.typography.bodySmall) }
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), c.outline)
}

// ---------- القائمة ----------
@Composable fun AttachScreen(model: AppModel, d: Data, u: User, ship: String, cid: String, nav: NavController) {
    val all = cid == ALL; val list = holders(d, ship, cid).filter { u.seesAttachments(it.stock) }; val unsent = ship == "WH" && cid !in d.loads
    val busy = remember { mutableStateOf(false) }; var open by rememberSaveable { mutableStateOf("") }; var need by remember { mutableStateOf<Holder?>(null) }; var del by remember { mutableStateOf<Pair<Holder, Attachment>?>(null) }; var failed by remember { mutableStateOf(false) }
    val wait = loading(model, ship, cid, unsent, d.files, model.fresh) { if (!unsent) failed = !model.loadAttached(ship, cid) }; val ready = unsent || model.attachments(ship, cid) != null
    val shown = list.map { it to model.attached(d, it) }; fun add(h: Holder, k: AttachKind? = null) = nav.go("attachnew", h.ship, h.cid.ifEmpty { ALL }, k?.key ?: ALL)
    // ما فُتح للعرض: مستند على الخادم، أو ملف على هذا الجوال ينتظر الإرسال
    val now = shown.firstNotNullOfOrNull { (h, a) -> a.items.firstOrNull { it.id == open }?.let { Triple(h, it, false) } ?: a.mine.firstOrNull { it.id == open }?.let { Triple(h, pending(model, it), true) } }
    if (now != null) { val (h, x, mine) = now; val can = u.addsAttachments(h.stock); AttachViewer(model, x, h, { open = "" }, if (can && !mine) ({ nav.go("attachedit", ship, h.cid.ifEmpty { ALL }, x.id) }) else null, if (can || mine) ({ del = h to x }) else null) }
    else Page(if (all) "مستندات الشحنة" else "المستندات", { nav.popBackStack() }, sub = if (all) ltr(ship) else list.firstOrNull()?.let { h -> h.code.ifEmpty { if (ship == "WH") "" else ship }.let { if (it.isEmpty()) h.title else "${h.title}، ${ltr(it)}" } }.orEmpty(), busy = busy.value, loading = wait, bottom = {
        list.singleOrNull()?.takeIf { !all && u.addsAttachments(it.stock) }?.let { h -> Dock { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ add(h) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("إضافة مستند") }
            // المطلوب يُحفظ على الخادم، وهو لا يعرف حمولة لم تصله
            if (!unsent) OutlinedButton({ need = h }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = ready && !busy.value, shape = MaterialTheme.shapes.medium) { Text("تحديد المطلوب") }
        } } }
    }) { p ->
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (list.isEmpty()) item { Empty("الحمولة غير موجودة", "ربما حُذفت من جهاز آخر") }
            else if (!ready && failed) item { Empty("تعذر جلب المستندات", "تُحفظ على الخادم، فيحتاج عرضها اتصالاً. وما تضيفه الآن يُحفظ على هذا الجوال ويُرسل وحده", Icons.Outlined.CloudOff) }
            items(if (all || ready) shown else shown.filter { it.second.n > 0 || it.second.lack.isNotEmpty() }, { it.first.cid }) { (h, a) -> val can = u.addsAttachments(h.stock)
                if (!all && a.n == 0 && a.lack.isEmpty()) Empty("لا مستندات بعد", if (can) "أضف فاتورة البضاعة أو البيان الجمركي أو غيرهما: صوّر الورقة أو اختر ملفها" else "تظهر هنا فاتورة البضاعة والبيان الجمركي وغيرهما بعد إضافتها", Icons.Outlined.Description)
                else Panel(pad = 0, foot = if (all && can) listOf(Link("إضافة مستند") { add(h) }, Link("تحديد المطلوب") { need = h }) else emptyList()) {
                    if (all) Column(Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp)) { Text(h.title, style = MaterialTheme.typography.titleMedium); h.facts().let { if (it.isNotEmpty()) Muted(it) } }
                    a.lack.forEach { k -> AttachRow({ Mark(Icons.Outlined.WarningAmber, tint = LocalSignals.current.wait) }, k.label, "مطلوب، لم يُضف بعد", if (can) ({ add(h, k) }) else null, "إضافة", soft = true) }
                    a.mine.forEach { o -> val x = pending(model, o); AttachRow({ Sort(x) }, x.label, facts(x), { open = o.id }) { if (o.waiting) Text(if (d.offline) "بانتظار الشبكة" else progress(o, x), color = LocalSignals.current.wait, style = MaterialTheme.typography.bodySmall) else Text("لم يقبله الخادم: ${term(o.note)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
                    a.items.forEach { x -> AttachRow({ Sort(x) }, x.label, facts(x), { open = x.id }) { Muted(listOf(if (x.by.isEmpty()) "" else own(x.by), clock(x.ts), sizeOf(x.size)).filter { it.isNotEmpty() }.joinToString(" · ")) } }
                    if (a.n == 0 && a.lack.isEmpty()) Muted(if (ready) "لا مستندات بعد" else if (failed) "تعذر جلبها دون اتصال" else "جارٍ التحميل…", Modifier.padding(16.dp, 4.dp, 16.dp, 14.dp)) else Spacer(Modifier.height(6.dp))
                }
            }
            if (list.isNotEmpty()) item { Muted("للاستعمال الداخلي: لا تظهر للعميل ولا لمن يسجّل التسليم فقط") }
        }
    }
    need?.let { h -> NeedSheet(model.attachments(ship, cid)?.need?.get(h.cid).orEmpty(), busy.value, { need = null }) { l -> model.act(busy) { model.api.askAttachments(h, l); model.asked(ship, cid, h.cid, l); need = null; model.say(if (l.isEmpty()) "لم يعد أي مستند مطلوباً" else "حُفظ المطلوب"); model.filed() } } }
    del?.let { (h, x) -> if (x.ts == 0L) Confirm("مستند لم يصل إلى الخادم", "لن يُرسل إن حذفته، ولا يمكن استعادته.", "حذف", true, { del = null }) { open = ""; model.act(busy) { model.outbox.discard(x.id) } }
        else Confirm("حذف المستند؟", "يُحذف نهائياً من الخادم.", "حذف", true, { del = null }) { model.act(busy) { model.api.deleteAttachment(x, h.ref); open = ""; model.say("حُذف المستند"); model.filed() } } }
}
private val Holder.title get() = if (cid.isEmpty()) WHOLE else if (name.isBlank()) "بلا اسم" else own(name)
/** رقم الشحنة إن لزم، وكود الحمولة، وبضاعتها */
private fun Holder.facts(ship: String = "") = listOfNotNull(ship.takeIf { it.isNotEmpty() }?.let(::ltr), code.takeIf { it.isNotEmpty() }?.let(::ltr), goods.takeIf { it.isNotBlank() }?.let(::own)).joinToString(" · ")
/** مستند ما زال على هذا الجوال، بشكل المحفوظ على الخادم. لا تاريخ إضافة له بعد */
private fun pending(model: AppModel, o: FieldOp) = Attachment(o.args.with("id" to o.id, "size" to (model.outbox.file(o.id)?.length() ?: 0L)))
private fun progress(o: FieldOp, x: Attachment): String { val sent = o.args.num("sent") * 3_000_000; return if (sent > 0 && x.size > 0) "جارٍ الإرسال: ${ltr("${(sent * 100 / x.size).toInt().coerceAtMost(99)}%")}" else "جارٍ الإرسال…" }
private fun facts(x: Attachment) = listOf(x.no, x.date).filter { it.isNotEmpty() }.joinToString(" · ") { ltr(it) }
@Composable private fun Sort(x: Attachment) = if (x.pdf) Mark("PDF") else Mark(Icons.Outlined.Image)
@Composable private fun AttachRow(mark: @Composable () -> Unit, title: String, sub: String, open: (() -> Unit)?, end: String = "", soft: Boolean = false, more: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().then(if (open == null) Modifier else Modifier.clickable(onClick = open)).heightIn(min = 60.dp).padding(16.dp, 8.dp, 12.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    mark(); Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); if (sub.isNotEmpty()) Text(sub, color = if (soft) LocalSignals.current.wait else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall); more() }
    if (open != null) if (end.isEmpty()) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline) else Text(end, Modifier.padding(horizontal = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
}

/** ما يجب أن يوجد قبل انطلاق الشحنة */
@Composable private fun NeedSheet(first: List<AttachKind>, busy: Boolean, close: () -> Unit, save: (List<AttachKind>) -> Unit) { var on by rememberSaveable { mutableStateOf(first.map { it.key }) }
    Sheet("المستندات المطلوبة", close, "حفظ", !busy && on.toSet() != first.map { it.key }.toSet(), { save(AttachKind.asked.filter { it.key in on }) }) {
        Muted("اختر المستندات التي يجب أن تكون موجودة قبل انطلاق الشحنة. يظهر تنبيه إلى أن تُضاف، ولا يمنع العمل")
        AttachKind.asked.forEach { k -> Toggle(k.label, k.key in on, { on = if (it) on + k.key else on - k.key }) }
    }
}

// ---------- الإضافة والتعديل ----------
/** old: رقم مستند يُعدَّل نوعه ورقمه وتاريخه، وملفه يبقى. وإلا فمستند جديد، وkind نوعه إن عُرف */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun AttachFormScreen(model: AppModel, d: Data, u: User, ship: String, cid: String, kind: String, old: String, back: () -> Unit) {
    val ctx = LocalContext.current; val h = rememberSaveable(ship, cid, saver = HolderSaver) { holders(d, ship, cid).firstOrNull() ?: Holder("", "", "", "") }; val busy = remember { mutableStateOf(false) }; var shooting by rememberSaveable { mutableStateOf(false) }; var drop by remember { mutableStateOf<String?>(null) }
    val was = remember { model.attachments(ship, cid)?.items?.firstOrNull { it.id == old } }
    if (h.ship.isEmpty() || (old.isNotEmpty() && was == null)) { LaunchedEffect(Unit) { back() }; return }
    // الملف المختار في مجلد مؤقت لهذا النموذج وحده، ويُمحى ما بقي من نموذج سابق لم يُحفظ
    val key = rememberSaveable { newId("f") }; val box = remember { File(File(ctx.cacheDir, "attachnew"), key) }; LaunchedEffect(Unit) { withContext(Dispatchers.IO) { box.parentFile!!.listFiles()?.forEach { if (it.name != key) it.deleteRecursively() }; box.mkdirs() } }
    var f by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(was?.let { doc("k" to it.kind.key, "t" to it.title, "no" to it.no, "date" to it.date) } ?: doc("k" to (AttachKind.entries.firstOrNull { it.key == kind }?.key ?: ""), "t" to "", "no" to "", "date" to "", "pdf" to "", "size" to 0L, "pages" to emptyList<String>())) }
    fun set(k: String): (String) -> Unit = { f = f.with(k to it) }
    val pages = f.strs("pages"); val pdf = f.str("pdf"); val k = AttachKind.entries.firstOrNull { it.key == f.str("k") }; val draft = rememberDraft(model, if (was == null) "المستند لم يُحفظ بعد" else "التعديل لم يُحفظ بعد", f)
    // ما اختير ينتظر دوره هنا ثم يُنسخ إلى التطبيق مصغَّراً. من يصوّر بالعرض ثم يعدّل جواله لا تضيع منه صفحة: التجهيز يكمل بعد التدوير.
    // يُحفظان بقيمتهما كما يُحفظ f، لا بالمرجع: ما يتغير بعد الحفظ لا يخرج من الانتظار صفحةً لم تُضف إلى f المحفوظ
    var got by rememberSaveable(stateSaver = autoSaver()) { mutableStateOf(emptyList<String>()) }; var wait by rememberSaveable(stateSaver = autoSaver()) { mutableStateOf(emptyList<String>()) }; val prep = got.isNotEmpty() || wait.isNotEmpty(); fun queue(l: List<String>) { wait = (wait + l).distinct() }
    LaunchedEffect(wait.firstOrNull()) { val x = wait.firstOrNull() ?: return@LaunchedEffect; val from = Uri.parse(x.removePrefix(PDF))
        try {
            if (x.startsWith(PDF)) { val to = File(box, "new"); val name = withContext(Dispatchers.IO) { box.mkdirs(); ctx.take(from, to); to.renameTo(File(box, "pdf")); ctx.nameOf(from) }; f = f.with("pdf" to name, "size" to File(box, "pdf").length(), "pages" to emptyList<String>()) }
            else { val n = newId("g"); withContext(Dispatchers.IO) { box.mkdirs(); Shrink.page(ctx, from, File(box, n)) }; f = f.with("pdf" to "", "size" to 0L, "pages" to f.strs("pages") + n) }
        } catch (e: CancellationException) { throw e } catch (e: ApiException) { model.say(e.message!!) } catch (_: Exception) { model.say("تعذر قراءة الصورة") }
        wait = wait - x
    }
    // نوع كل ملف يُقرأ أولاً، وقد يتأخر إن كان في خدمة سحابية: ما اختير محفوظ منذ لحظة اختياره
    LaunchedEffect(got) { val l = got; if (l.isEmpty()) return@LaunchedEffect
        try { val kinds = withContext(Dispatchers.IO) { l.map { ctx.mime(Uri.parse(it)) } }; val papers = kinds.count { it == Attachment.PDF }
            if (kinds.any { it != Attachment.PDF && !it.startsWith("image/") }) throw ApiException("ملف غير مدعوم (PDF أو صورة فقط)"); if (papers > 1 || papers in 1 until l.size) throw ApiException("اختر ملف PDF واحداً، أو صور صفحات المستند نفسه")
            queue(l.map { (if (papers == 1) PDF else "") + it })
        } catch (e: CancellationException) { throw e } catch (e: ApiException) { model.say(e.message!!) } catch (_: Exception) { model.say("تعذر قراءة الملف") }
        got = emptyList()
    }
    val cam = rememberCamera(model) { shooting = true }; val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { got = it.map(Uri::toString) }
    if (shooting) { Shots("تصوير المستند", false, { shooting = false }, "صوّر كل صفحة وحدها، ثم اضغط «تم»", true) { l -> shooting = false; queue(l.map(Uri::toString)) }; return }
    FormPage(if (was == null) "إضافة مستند" else "تعديل بيانات المستند", back, if (was == null) "حفظ المستند" else "حفظ", busy.value, {
        if (k == null) model.say("اختر نوع المستند") else if (was == null && pdf.isEmpty() && pages.isEmpty()) model.say("أضف ملف المستند أو صوره أولاً") else model.act(busy) {
            if (was != null) { model.api.saveAttachment(was, k, f.str("t"), f.str("no"), f.str("date"), h.ref); draft.done(); model.say("حُفظت بيانات المستند"); back(); model.filed(); return@act }
            // صورة واحدة تُرسل كما هي، والصفحات تُجمع في ملف PDF واحد
            val file = withContext(Dispatchers.IO) { if (pdf.isNotEmpty()) File(box, "pdf") else if (pages.size == 1) File(box, pages[0]) else File(box, "all").also { o -> try { o.outputStream().buffered().use { s -> pdfPages(pages.map { File(box, it) }, s) } } catch (_: IOException) { throw ApiException("تعذر حفظ الملف على الجوال. تحقق من المساحة المتاحة فيه") } } }
            if (!file.exists()) throw ApiException("لم يعد الملف على هذا الجوال. أضفه من جديد"); if (file.length() > ATTACH_MAX) throw ApiException("الملف أكبر من 15 ميغابايت")
            model.outbox.add(FieldOp.paper(u, h, k, f.str("t"), f.str("no"), f.str("date"), pdf, if (pdf.isEmpty() && pages.size == 1) "image/jpeg" else Attachment.PDF), file = file); withContext(Dispatchers.IO) { box.deleteRecursively() }; draft.done(); if (model.data.value.offline) model.say(LATER); back()
        }
    }, !prep, draft = draft) {
        Column { Text(h.title, style = MaterialTheme.typography.titleMedium); h.facts(if (ship == "WH") "" else ship).let { if (it.isNotEmpty()) Muted(it) } }
        Head("نوع المستند"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AttachKind.entries.forEach { x -> Choice(x == k, x.label) { f = f.with("k" to x.key) } } }
        if (k == AttachKind.OTHER) Field("اسم المستند", f.str("t"), { set("t")(it.take(80)) })
        if (was == null) { Head("الملف")
            if (pdf.isNotEmpty()) Panel(pad = 12) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark("PDF"); Column(Modifier.weight(1f)) { Text(own(pdf), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis); Muted(sizeOf(f.long("size"))) }; IconButton({ f = f.with("pdf" to "", "size" to 0L) }) { Icon(Icons.Outlined.Close, "إزالة الملف") } } }
            if (pages.isNotEmpty() || prep) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.forEachIndexed { i, n -> key(n) { val b by produceState<Bitmap?>(null, n) { value = withContext(Dispatchers.IO) { runCatching { Shrink.load(ctx, Uri.fromFile(File(box, n)), 240) }.getOrNull() } }
                    Box(Modifier.size(96.dp, 128.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, LocalSignals.current.line, MaterialTheme.shapes.small).clickable(onClickLabel = tr("حذف الصفحة")) { drop = n }) { b?.let { Image(it.asImageBitmap(), tr("الصفحة ${i + 1}"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Icon(Icons.Outlined.Close, null, Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).background(Color(0xB3000000), androidx.compose.foundation.shape.CircleShape).padding(3.dp), Color.White); Text("${i + 1}", Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color(0xB3000000), MaterialTheme.shapes.extraSmall).padding(7.dp, 1.dp), color = Color.White, style = MaterialTheme.typography.labelSmall) } } }
                if (prep) Box(Modifier.size(96.dp, 128.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant).semanticsLabel("جارٍ التجهيز…"), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
            }
            // هامش أضيق: كلمة طويلة بخط كبير لا تنقسم بين سطرين
            val tight = PaddingValues(12.dp, 8.dp)
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(cam, Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp), enabled = !prep, shape = MaterialTheme.shapes.medium, contentPadding = tight) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(if (pages.isEmpty()) "تصوير الورقة" else "تصوير صفحة أخرى") }
                OutlinedButton({ try { files.launch(if (pages.isEmpty()) arrayOf(Attachment.PDF, "image/*") else arrayOf("image/*")) } catch (_: ActivityNotFoundException) { model.say("لا يوجد تطبيق ملفات على هذا الجهاز") } }, Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp), enabled = !prep, shape = MaterialTheme.shapes.medium, contentPadding = tight) { Icon(Icons.Outlined.AttachFile, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(if (pages.isEmpty()) "ملف PDF أو صور" else "إضافة صور أخرى") }
            }
            Muted("ملف PDF واحد حتى 15 ميغابايت، أو صور صفحات المستند نفسه وتُجمع في ملف واحد")
        }
        Field("رقم المستند (اختياري)", f.str("no"), { set("no")(it.take(60)) }); DateField("تاريخ المستند (اختياري)", f.str("date"), set("date"))
    }
    drop?.let { n -> Confirm("حذف الصفحة ${pages.indexOf(n) + 1}؟", "لم تُحفظ بعد، فلا يمكن استرجاعها.", "حذف", true, { drop = null }) { f = f.with("pages" to pages - n) } }
}
private const val PDF = "pdf "
private val HolderSaver = androidx.compose.runtime.saveable.Saver<Holder, String>({ doc("ship" to it.ship, "cid" to it.cid, "load" to it.load, "name" to it.name, "code" to it.code, "goods" to it.goods).toString() }, { s -> DocSaver.restore(s)!!.let { Holder(it.str("ship"), it.str("cid"), it.str("load"), it.str("name"), it.str("code"), it.str("goods")) } })
private fun Context.nameOf(u: Uri) = (try { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null } ?: u.lastPathSegment?.substringAfterLast('/')).orEmpty().ifBlank { "document.pdf" }.take(120)
private fun Context.mime(u: Uri) = contentResolver.getType(u)?.takeIf { it != "application/octet-stream" } ?: nameOf(u).lowercase().let { n -> if (n.endsWith(".pdf")) Attachment.PDF else if (Regex("\\.(jpe?g|png|webp|heic)$").containsMatchIn(n)) "image/*" else "" }
/** ينسخ الملف إلى التطبيق: إذن قراءته من تطبيق آخر لا يدوم حتى تعود الشبكة */
private fun Context.take(u: Uri, to: File): Unit = try {
    var n = 0L; val first = ByteArray(1024); var got = 0
    (contentResolver.openInputStream(u) ?: throw IOException()).use { i -> to.outputStream().use { o -> val b = ByteArray(65536); while (true) { val r = i.read(b); if (r < 0) break; if (got < first.size) { val k = minOf(r, first.size - got); b.copyInto(first, got, 0, k); got += k }; n += r; if (n > ATTACH_MAX) throw ApiException("الملف أكبر من 15 ميغابايت"); o.write(b, 0, r) } } }
    if ("%PDF-" !in String(first, 0, got, Charsets.ISO_8859_1)) throw ApiException("ملف غير مدعوم (PDF أو صورة فقط)") else Unit
} catch (_: IOException) { throw ApiException("تعذر قراءة الملف") } catch (_: SecurityException) { throw ApiException("تعذر قراءة الملف") }

// ---------- العرض ----------
/** ملف مفتوح: صفحاته صور تُرسم حين يصل إليها القارئ */
interface Book : Closeable { val pages: Int; fun page(i: Int): Bitmap }
/** قارئ PDF، وله بديل في الاختبارات */
interface PdfReader { fun open(f: File): Book }
object PhonePdf : PdfReader {
    /** أطول ضلع للصفحة: تبقى مقروءة عند تكبيرها */
    private const val LONG = 2400f
    override fun open(f: File): Book { val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); val r = try { PdfRenderer(fd) } catch (e: Exception) { fd.close(); throw e }
        return object : Book { override val pages = r.pageCount
            // لا تُفتح في القارئ إلا صفحة واحدة في وقت واحد
            @Synchronized override fun page(i: Int): Bitmap { val p = r.openPage(i); try { val k = LONG / maxOf(p.width, p.height, 1); return Bitmap.createBitmap(maxOf(1, (p.width * k).toInt()), maxOf(1, (p.height * k).toInt()), Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } finally { p.close() } }
            @Synchronized override fun close() = r.close() } }
}
private fun picture(ctx: Context, f: File) = object : Book { override val pages = 1; override fun page(i: Int) = Shrink.load(ctx, Uri.fromFile(f), 2400).let { b -> if (!b.hasAlpha()) b else Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { o -> android.graphics.Canvas(o).run { drawColor(android.graphics.Color.WHITE); drawBitmap(b, 0f, 0f, null) } } }; override fun close() {} }

/** ملف المستند على الجوال: ما لم يُرسل بعد من قائمة الإرسال، وغيره يُنزَّل مرة ويبقى في مجلد مؤقت حتى تسجيل الخروج */
private suspend fun AppModel.fileOf(ctx: Context, x: Attachment, step: (Int) -> Unit = {}): File = withContext(Dispatchers.IO) { outbox.file(x.id)?.let { return@withContext it }
    val dir = File(ctx.cacheDir, "attach"); val f = File(dir, x.id + x.ext); if (f.length() == x.size && x.size > 0) { f.setLastModified(System.currentTimeMillis()); return@withContext f }
    val t = File(dir, "${x.id}.part"); try { dir.mkdirs(); t.outputStream().use { api.download(x, it, step) }; t.renameTo(f) } catch (_: IOException) { throw ApiException("لا مساحة كافية لفتح الملف") } finally { t.delete() }
    var sum = 0L; dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { sum += it.length(); if (sum > 120_000_000 && it != f) it.delete() }; f }
/** نسخة باسم يدل على صاحبها، كما يسميها الموقع */
private fun named(ctx: Context, f: File, x: Attachment, h: Holder): File { val name = listOf(if (h.name == WHOLE) h.ship else h.name, if (x.kind == AttachKind.OTHER && x.title.isNotEmpty()) x.title else tr(x.kind.label), x.no).filter { it.isNotBlank() }.joinToString(" - ").replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), "-").take(110)
    val dir = File(papers(ctx), "out"); dir.deleteRecursively(); dir.mkdirs(); return try { f.copyTo(File(dir, name + x.ext), true) } catch (_: IOException) { throw ApiException("لا مساحة كافية لتجهيز الملف") } }

/** المستند بعرض الشاشة: السحب ينتقل بين صفحاته، واللمستان أو الإصبعان للتكبير */
@Composable private fun AttachViewer(model: AppModel, x: Attachment, h: Holder, close: () -> Unit, edit: (() -> Unit)?, remove: (() -> Unit)?) {
    BackHandler(onBack = close); OnBlack(false); val ctx = LocalContext.current; val w = Color.White; val busy = remember { mutableStateOf(false) }; val reader = remember { (ctx.applicationContext as PortistApp).pdf }; val saver = rememberSaver(model)
    var step by remember(x.id) { mutableIntStateOf(0) }; var fail by remember(x.id) { mutableStateOf("") }; var book by remember(x.id) { mutableStateOf<Book?>(null) }; var again by remember { mutableIntStateOf(0) }; var here by remember(x.id) { mutableStateOf(false) }
    LaunchedEffect(x.id, again) { fail = ""; if (book == null) try { val f = model.fileOf(ctx, x) { step = it }; here = true; book = withContext(Dispatchers.IO) { if (x.pdf) reader.open(f) else picture(ctx, f) } } catch (e: CancellationException) { throw e } catch (e: ApiException) { fail = e.message!! } catch (_: Exception) { fail = "لا يمكن عرض هذا الملف هنا. قد يكون محمياً بكلمة سر" } }
    DisposableEffect(x.id) { onDispose { book?.close() } }
    fun out(then: suspend (File) -> Unit) = model.act(busy) { val f = model.fileOf(ctx, x); then(withContext(Dispatchers.IO) { named(ctx, f, x, h) }) }
    fun other() = out { f -> try { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ctx.out(f), x.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: ActivityNotFoundException) { model.say("لا يوجد تطبيق يفتح هذا الملف") } }
    Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) { Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(close) { Icon(Icons.Outlined.Close, "إغلاق", tint = w) }
            Column(Modifier.weight(1f)) { Text(x.label, color = w, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); facts(x).let { if (it.isNotEmpty()) Text(it, color = w.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            IconButton({ out { f -> if (!send(ctx, listOf(ctx.out(f)), x.mime, "", "")) model.say("تعذر فتح تطبيق للمشاركة") } }, enabled = here && !busy.value) { Icon(Icons.Outlined.Share, "مشاركة", tint = if (here) w else w.copy(alpha = .4f)) }
            IconButton({ out { f -> saver(listOf(f), x.mime) } }, enabled = here && !busy.value) { Icon(Icons.Outlined.Download, "حفظ على الجوال", tint = if (here) w else w.copy(alpha = .4f)) }
            MenuButton("خيارات المستند", listOfNotNull(if (here) Triple("فتح في تطبيق آخر", false, ::other) else null, edit?.let { Triple("تعديل البيانات", false, it) }, remove?.let { Triple("حذف المستند", true, it) }), w)
        }
        val b = book
        if (b != null) Sheets(b, Modifier.weight(1f))
        else Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (fail.isEmpty()) { CircularProgressIndicator(color = w); Text(if (x.parts > 1 && !here) "جارٍ التحميل: ${step + 1} من ${x.parts}" else "جارٍ التحميل…", color = w.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium) }
            else { Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(40.dp), w.copy(alpha = .8f)); Text(fail, color = w, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                Button({ if (here) other() else again++ }, Modifier.heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text(if (here) "فتح في تطبيق آخر" else "إعادة المحاولة") } }
        }
    }; Messages(Modifier.align(Alignment.BottomCenter)) }
}
@Composable private fun Sheets(b: Book, modifier: Modifier) { val page = rememberPagerState { b.pages }; var free by remember { mutableStateOf(true) }
    HorizontalPager(page, modifier.fillMaxWidth(), pageSpacing = 16.dp, userScrollEnabled = free, key = { it }) { i ->
        val p by produceState<Result<Bitmap>?>(null, b, i) { value = withContext(Dispatchers.IO) { runCatching { b.page(i) } } }
        if (p?.isFailure == true) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("تعذر عرض هذه الصفحة", color = Color.White) } else Zoomable(p?.getOrNull(), "الصفحة ${i + 1} من ${b.pages}", i == page.settledPage) { free = it }
    }
    if (b.pages > 1) Text("${page.currentPage + 1} من ${b.pages}", Modifier.fillMaxWidth().padding(12.dp), color = Color.White, textAlign = TextAlign.Center)
}
