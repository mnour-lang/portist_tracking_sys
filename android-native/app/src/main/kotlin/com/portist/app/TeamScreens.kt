package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.portist.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/* المهام والتعليقات والدردشة، وربطها بسجلات العمل */

fun NavController.open(r: Record, id: String) = when (r) { Record.SHIPMENT -> go("ship", id); Record.LOAD -> go("load", id); Record.INVOICE -> go("invoice", id); Record.RECEIPT -> go("receipt", id); Record.CUSTOMER -> go("customer", id) }
/** ما يعرفه الموظف به: رقم المستند، أو اسم العميل، أو كود الحمولة */
fun Data.nameOf(r: Record, id: String): String = when (r) { Record.CUSTOMER -> customers.all[id]?.str("name")?.let(::own) ?: "محذوف"; Record.LOAD -> loads[id]?.str("code")?.let(::ltr) ?: "محذوفة"; else -> ltr(id) }
@Composable private fun RecordLink(d: Data, r: Record, id: String, nav: NavController) = Row(Modifier.clip(MaterialTheme.shapes.small).clickable { nav.open(r, id) }.heightIn(min = 40.dp).padding(end = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(Icons.Outlined.Link, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary); Text("${r.label} ${d.nameOf(r, id)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
private fun recordOf(t: Doc) = Record.of(t.str("rt"))?.let { it to t.str("rid") }

// ---------- المهام ----------
private val TASK_ST = listOf("open" to "مفتوحة", "doing" to "قيد التنفيذ", "done" to "منجزة"); private val PRIO = listOf("0" to "منخفضة", "1" to "عادية", "2" to "عالية")

@Composable fun TasksScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var all by rememberSaveable { mutableStateOf(false) }; var list by remember { mutableStateOf<List<Doc>?>(null) }; val busy = remember { mutableStateOf(false) }; val t = today(); val men = d.inbox.long("men").toInt(); val tcm = d.inbox.long("tcm").toInt()
    val load = loading(model, all) { list = model.api.tasks(all) }
    Page("المهام", { nav.popBackStack() }, busy = busy.value, loading = load, actions = { if (u.can("tkm")) IconButton({ nav.go("rules") }) { Icon(Icons.Outlined.AutoMode, "المهام التلقائية") } }, fab = { Fab("مهمة جديدة") { nav.go("task", "new") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (u.can("tkm")) item { Chips(listOf(Triple(false, "مهامي", null as Int?), Triple(true, "كل الفريق", null)), all) { list = null; all = it } }
        if (men + tcm > 0) item { Notice("", listOfNotNull(if (men > 0) counted(men, "إشارة واحدة إليك في التعليقات لم تُقرأ", "إشارتان إليك في التعليقات لم تُقرآ", "إشارات إليك في التعليقات لم تُقرأ", "إشارة إليك في التعليقات لم تُقرأ") else null, if (tcm > 0) counted(tcm, "تعليق جديد على مهامك", "تعليقان جديدان على مهامك", "تعليقات جديدة على مهامك", "تعليقاً جديداً على مهامك") else null)) }
        val by = list.orEmpty().groupBy { dueOf(it, t) }
        Due.entries.forEach { g -> by[g]?.let { l -> item(g.name) { Head("${g.label} (${l.size})", Modifier.padding(top = 4.dp)) }; items(l, { it.str("id") }) { x -> TaskCard(d, u, x, g, busy.value, nav) { done -> model.act(busy) { model.api.saveTask(doc("id" to x.str("id"), "st" to if (done) "done" else "open")); list = model.api.tasks(all); model.refresh() } } } } }
        if (list?.isEmpty() == true) item { Empty("لا مهام", "أضف مهمة وأسندها لأحد الزملاء") }
    } }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun TaskCard(d: Data, u: User, x: Doc, g: Due, busy: Boolean, nav: NavController, done: (Boolean) -> Unit) = Panel(onClick = { nav.go("task", key(x)) }, pad = 8) { Row {
    Checkbox(g == Due.DONE, done, Modifier.semanticsLabel(if (g == Due.DONE) "إعادة فتح ${own(x.str("title"))}" else "إنجاز ${own(x.str("title"))}"), enabled = !busy)
    Column(Modifier.weight(1f).padding(end = 8.dp).padding(vertical = 8.dp)) {
        Text(x.str("title"), style = MaterialTheme.typography.titleSmall)
        val sub = listOf(if (x.str("who") == u.id) "" else x.str("wn"), if (x.str("by") == x.str("who") || x.str("by") == u.id || x.bool("auto")) "" else "من ${own(x.str("byn"))}", if (x.str("due").isEmpty() || g == Due.TODAY) "" else "حتى ${ltr(x.str("due"))}").filter { it.isNotEmpty() }.joinToString("، "); if (sub.isNotEmpty()) Muted(sub)
        val tags = listOfNotNull(if (g == Due.LATE) "متأخرة" to Tone.BAD else null, if (x.str("st") == "doing") "قيد التنفيذ" to Tone.WAIT else null, if (x.long("prio") == 2L && g != Due.DONE) "أولوية عالية" to Tone.WAIT else null, if (x.bool("auto")) "تلقائية" to Tone.PLAIN else null)
        if (tags.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { tags.forEach { (s, t) -> Tag(s, t) } }
        recordOf(x)?.let { (r, id) -> RecordLink(d, r, id, nav) }
    }
} }
/** المهمة مع سجلها: صاحبها قد لا يكون أنا، فتُجلب من مهام السجل */
private fun key(x: Doc) = recordOf(x)?.let { (r, id) -> "${x.str("id")}:${r.key}:$id" } ?: x.str("id")

/** key: رقم المهمة أو new، وبعده نوع السجل المرتبط ورقمه إن وُجد */
@Composable fun TaskScreen(model: AppModel, d: Data, u: User, key: String, nav: NavController) {
    val part = key.split(":", limit = 3); val id = part[0]; val isNew = id == "new"; val rec = part.getOrNull(2)
    var x by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(if (isNew) doc("title" to "", "body" to "", "who" to u.id, "due" to "", "prio" to 1, "st" to "open", "rt" to if (rec != null) part[1] else "", "rid" to rec.orEmpty()) else EMPTY) }; var staff by remember { mutableStateOf<List<Doc>>(emptyList()) }; val busy = remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }
    val load = loading(model, key) { staff = model.api.staff(); if (!isNew && x.isEmpty()) x = (model.api.tasks(false).ifNone(id) { if (rec != null) model.api.tasksOn(part[1], rec) else emptyList() }.ifNone(id) { if (u.can("tkm")) model.api.tasks(true) else emptyList() }).firstOrNull { it.str("id") == id } ?: throw ApiException("المهمة غير موجودة، ربما حُذفت") }
    fun set(k: String): (String) -> Unit = { x = x.with(k to it) }
    val mayEdit = isNew || u.can("tkm") || x.str("by") == u.id; val mayMark = mayEdit || x.str("who") == u.id
    val draft = rememberDraft(model, "المهمة لم تُحفظ بعد", x, if (isNew) "task" else "", x.str("title"), x.isNotEmpty()) { x = it }
    FormPage(if (isNew) "مهمة جديدة" else "مهمة", { nav.popBackStack() }, "حفظ المهمة", busy.value, { model.act(busy) { model.api.saveTask(x.with("prio" to x.num("prio"))); draft.done(); model.say("حُفظت المهمة"); nav.popBackStack(); model.refresh() } }, x.str("title").isNotBlank() && mayMark && staff.isNotEmpty(), loading = load, draft = draft) {
        if (!isNew && x.isEmpty()) return@FormPage
        Field("عنوان المهمة", x.str("title"), set("title"), enabled = mayEdit); if (!isNew) { if (mayMark) Pick("الحالة", x.str("st"), TASK_ST, set("st"), Modifier.fillMaxWidth()) else Line("الحالة", TASK_ST.firstOrNull { it.first == x.str("st") }?.second.orEmpty()) }
        if (mayEdit) { Pick("المسؤول", x.str("who"), staff.map { it.str("id") to it.str("name") }, set("who"), Modifier.fillMaxWidth()); DateField("تاريخ الاستحقاق", x.str("due"), set("due")); Pick("الأولوية", x.str("prio"), PRIO, set("prio"), Modifier.fillMaxWidth()) }
        else Column { Line("المسؤول", x.str("wn")); Line("الاستحقاق", ltr(x.str("due"))); Line("أسندها", x.str("byn")) }
        Field("التفاصيل", x.str("body"), set("body"), lines = 4, enabled = mayEdit)
        recordOf(x)?.let { (r, i) -> RecordLink(d, r, i, nav) }
        if (!isNew) { if (u.can("cm")) OutlinedButton({ nav.go("comments", "task", id, x.str("title").ifEmpty { "المهمة" }) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.AutoMirrored.Outlined.Comment, null); Spacer(Modifier.width(8.dp)); Text("التعليقات") }; if (mayEdit) TextButton({ del = true }, Modifier.fillMaxWidth()) { Text("حذف المهمة", color = MaterialTheme.colorScheme.error) } }
    }
    if (del) Confirm("حذف المهمة؟", "تختفي من قائمة المسؤول عنها أيضاً.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteTask(id); model.say("حُذفت المهمة"); nav.popBackStack(); model.refresh() } }
}
private suspend fun List<Doc>.ifNone(id: String, more: suspend () -> List<Doc>) = if (any { it.str("id") == id }) this else more()

/** القواعد التي ينشئ بها الخادم مهاماً من نفسه */
@Composable fun RulesScreen(model: AppModel, back: () -> Unit) {
    var r by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(EMPTY) }; var staff by remember { mutableStateOf<List<Doc>>(emptyList()) }; val busy = remember { mutableStateOf(false) }
    val load = loading(model, Unit) { staff = model.api.staff(); if (r.isEmpty()) r = model.api.taskRules() }
    fun set(k: String, vararg v: Pair<String, Any?>) { r = r.with(k to r.obj(k).with(*v)) }
    val draft = rememberDraft(model, "القواعد لم تُحفظ بعد", r, ready = r.isNotEmpty())
    FormPage("المهام التلقائية", back, "حفظ وتشغيل الآن", busy.value, { model.act(busy) { val n = model.api.saveTaskRules(TaskRule.entries.fold(r) { a, k -> a.with(k.key to a.obj(k.key).with("on" to if (a.obj(k.key).bool("on")) 1 else 0, "days" to a.obj(k.key).num("days"))) }); draft.done(); model.say(if (n == 0) "حُفظت القواعد، ولا حالات جديدة الآن" else "حُفظت القواعد وأُنشئت ${counted(n, "مهمة واحدة", "مهمتان", "مهام", "مهمة")}"); back(); model.refresh() } }, r.isNotEmpty(), loading = load, draft = draft) {
        Muted("ينشئ الخادم المهمة مرة واحدة لكل حالة، ولا يكررها بعد إنجازها. ينظر في آخر 60 يوماً فقط.")
        if (r.isNotEmpty()) TaskRule.entries.forEach { k -> val x = r.obj(k.key); Panel {
            Toggle(k.label, x.bool("on"), { set(k.key, "on" to if (it) 1 else 0) }, k.hint)
            if (x.bool("on")) { Spacer(Modifier.height(8.dp)); Pick("المسؤول", x.str("who"), listOf("" to "المدير الأعلى أو أول مدير") + staff.map { it.str("id") to it.str("name") }, { set(k.key, "who" to it) }, Modifier.fillMaxWidth()); if (k == TaskRule.STORED) Field("بعد كم يوماً", x.str("days"), { v -> set(k.key, "days" to v) }, Modifier.padding(top = 10.dp), number = true, error = if (x.num("days") in 1.0..365.0) null else "من 1 إلى 365") }
        } }
    }
}

// ---------- رسائل ----------
private fun day(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()
private fun dayName(x: LocalDate) = when (x) { LocalDate.now() -> "اليوم"; LocalDate.now().minusDays(1) -> "أمس"; else -> ltr("$x") }
private fun hour(ts: Long) = ltr(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")))

private class Feed(private val load: suspend () -> List<Doc>) { var list by mutableStateOf<List<Doc>?>(null); suspend fun again() { list = load() } }
/** يجلب الرسائل عند الفتح ثم بهدوء ما دامت الصفحة أمام المستخدم */
@Composable private fun rememberFeed(model: AppModel, every: Long, load: suspend () -> List<Doc>): Feed {
    val f = remember { Feed(load) }; val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { model.act { f.again(); model.refresh() }; owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(every); try { f.again() } catch (_: ApiException) {} } } }
    return f
}
/** زاوية الفقاعة القريبة من صاحبها أضيق */
private fun bubble(mine: Boolean) = RoundedCornerShape(16.dp, 16.dp, if (mine) 4.dp else 16.dp, if (mine) 16.dp else 4.dp)
private val MENTION = Regex("@[^\\s@]+")
@Composable private fun said(t: String) = buildAnnotatedString { append(t); MENTION.findAll(t).forEach { addStyle(SpanStyle(MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1) } }

@Composable private fun Bubbles(f: Feed, me: String, empty: String, p: PaddingValues, top: (@Composable () -> Unit)? = null, foot: @Composable (Doc) -> Unit = {}, menu: (Doc) -> List<Triple<String, Boolean, () -> Unit>>) = Column(Modifier.fillMaxSize().padding(p)) {
    val list = f.list; val st = rememberLazyListState(); LaunchedEffect(list?.lastOrNull()?.str("id")) { if (!list.isNullOrEmpty()) st.scrollToItem(0) }
    top?.invoke()
    if (list?.isEmpty() == true) Empty("لا رسائل بعد", empty)
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), st, PaddingValues(16.dp, 12.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) { val l = list.orEmpty().asReversed(); itemsIndexed(l, { _, m -> m.str("id") }) { i, m -> val mine = m.str("uid") == me; val acts = menu(m); val on = day(m.long("ts"))
        Column(Modifier.fillMaxWidth()) {
            if (l.getOrNull(i + 1)?.let { day(it.long("ts")) } != on) Muted(dayName(on), Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp))
            Row(Modifier.align(if (mine) Alignment.End else Alignment.Start).widthIn(max = 320.dp).background(if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, bubble(mine)).border(1.dp, if (mine) Color.Transparent else LocalSignals.current.line, bubble(mine))) {
                Column(Modifier.weight(1f, false).padding(12.dp, 8.dp)) { if (!mine) Text(m.str("un"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(said(m.str("b").ifEmpty { m.str("body") }), style = LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content)); foot(m); Muted(listOf(hour(m.long("ts")), if (m.long("ed") > 0) "معدّل" else "", if (m.bool("pin")) "مثبّت" else "").filter { it.isNotEmpty() }.joinToString("، ")) }
                if (acts.isNotEmpty()) MenuButton("خيارات الرسالة", acts)
            }
        }
    } }
}
/** نص والمؤشر في آخره: ليكتب المستخدم بعد ما أُدرج له لا قبله */
private fun ends(t: String) = TextFieldValue(t, TextRange(t.length))
/** above: ما سيُرسل مع النص، وtools: أزرار قبل الحقل */
@Composable private fun Composer(text: TextFieldValue, set: (TextFieldValue) -> Unit, busy: Boolean, hint: String, label: String = "إرسال", above: @Composable () -> Unit = {}, tools: @Composable () -> Unit, send: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Column { HorizontalDivider(color = LocalSignals.current.line); Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp)) {
    above(); Row(verticalAlignment = Alignment.CenterVertically) { tools(); OutlinedTextField(text, set, Modifier.weight(1f), placeholder = { Text(hint, maxLines = 1) }, maxLines = 5, shape = MaterialTheme.shapes.medium, colors = boxes()); Spacer(Modifier.width(8.dp))
        FilledIconButton(send, Modifier.size(56.dp), enabled = text.text.isNotBlank() && !busy, shape = MaterialTheme.shapes.medium) { Icon(if (label == "إرسال") Icons.AutoMirrored.Outlined.Send else Icons.Outlined.Check, label) } }
} } }
/** سطر فوق حقل الكتابة يمكن التراجع عنه */
@Composable private fun Attached(text: String, drop: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); IconButton(drop) { Icon(Icons.Outlined.Close, "تراجع") } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun People(title: String, list: List<Doc>, close: () -> Unit, pick: (Doc) -> Unit) = ModalBottomSheet(close) { LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) { item { Head(title) }; if (list.isEmpty()) item { Muted("لا يوجد زملاء") }; items(list, { it.str("id") }) { s -> Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { pick(s) }.heightIn(min = 56.dp).padding(4.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Face(s.str("name")); Text(s.str("name")) } } } }

/** type: نوع سجل أو task */
@Composable fun CommentsScreen(model: AppModel, d: Data, u: User, type: String, id: String, title: String, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; val kept = unsent(model, "cm:$type:$id"); var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(ends(kept)) }; var edit by rememberSaveable { mutableStateOf("") }; var before by rememberSaveable { mutableStateOf("") }; Unsent(model, "cm:$type:$id", text.text, edit.isEmpty()); val names = remember { mutableStateMapOf<String, String>() }; var staff by remember { mutableStateOf<List<Doc>>(emptyList()) }; var tasks by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var people by remember { mutableStateOf(false) }; var jobs by remember { mutableStateOf(false) }; var del by remember { mutableStateOf("") }; val f = rememberFeed(model, 6000) { model.api.comments(type, id) }; val canTask = type != "task" && u.can("tk", "tkm")
    // تعديل تعليق قديم لا يضيع تعليقاً جديداً بدأه قبله
    fun leaveEdit() { edit = ""; text = ends(before); before = "" }
    val load = loading(model, Unit) { staff = model.api.staff(); staff.forEach { if ("@${it.str("name")}" in kept) names[it.str("id")] = it.str("name") }; if (canTask) tasks = model.api.tasksOn(type, id) }
    Page("تعليقات ${if (Record.of(type) == null || type == "customer") own(title) else ltr(title)}", { nav.popBackStack() }, busy = busy.value, loading = load, actions = { if (canTask) IconButton({ jobs = true }) { val open = tasks.count { it.str("st") != "done" }; BadgedBox({ if (open > 0) Badge { Text("$open") } }) { Icon(Icons.Outlined.TaskAlt, "مهام هذا السجل") } } }, bottom = {
        Composer(text, { text = it }, busy.value, "اكتب تعليقاً", if (edit.isEmpty()) "إرسال" else "حفظ التعديل", { if (edit.isNotEmpty()) Attached("تعديل تعليقك") { leaveEdit() } }, { if (edit.isEmpty()) IconButton({ people = true }) { Icon(Icons.Outlined.AlternateEmail, "أشِر إلى زميل", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }) {
            val b = text.text.trim(); model.act(busy) { if (edit.isEmpty()) { model.api.addComment(type, id, b, names.toMap()); text = TextFieldValue(); names.clear() } else { model.api.editComment(edit, b); leaveEdit() }; f.again() } }
    }) { p -> val pinned = f.list.orEmpty().filter { it.bool("pin") }
        Bubbles(f, u.id, "اكتب ملاحظة يراها الفريق على هذا السجل", p, if (pinned.isEmpty()) null else ({ Panel(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), pad = 12) { pinned.forEach { m -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Icon(Icons.Outlined.PushPin, "مثبّت", Modifier.size(18.dp), MaterialTheme.colorScheme.primary); Text(said(m.str("body")), Modifier.weight(1f).padding(vertical = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) } } } })) { m -> val cid = m.str("id")
            listOfNotNull(if (mayChange(m, u)) Triple("تعديل", false) { if (edit.isEmpty()) before = text.text; edit = cid; text = ends(m.str("body")) } else null, if (u.can("tkm")) Triple(if (m.bool("pin")) "إلغاء التثبيت" else "تثبيت", false) { model.act(busy) { model.api.pinComment(cid, !m.bool("pin")); f.again() } } else null, if (mayChange(m, u)) Triple("حذف", true) { del = cid } else null) }
    }
    if (people) People("أشِر إلى زميل", staff.filter { it.str("id") != u.id }, { people = false }) { s -> people = false; names[s.str("id")] = s.str("name"); text = ends(text.text.trimEnd().let { if (it.isEmpty()) "" else "$it " } + "@${s.str("name")} ") }
    if (jobs) JobsSheet(d, u, tasks, { jobs = false }, nav) { jobs = false; nav.go("task", "new:$type:$id") }
    del.let { c -> if (c.isNotEmpty()) Confirm("حذف التعليق؟", "يختفي عند كل الفريق.", "حذف", true, { del = "" }) { model.act(busy) { model.api.deleteComment(c); f.again() } } }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun JobsSheet(d: Data, u: User, tasks: List<Doc>, close: () -> Unit, nav: NavController, add: () -> Unit) = ModalBottomSheet(close) { Column(Modifier.padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding()) {
    Head("مهام هذا السجل", action = "مهمة جديدة", onAction = add); if (tasks.isEmpty()) Muted("لا مهام على هذا السجل بعد")
    tasks.forEach { x -> val g = dueOf(x, today()); Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { close(); nav.go("task", key(x)) }.heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (g == Due.DONE) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, tint = if (g == Due.DONE) LocalSignals.current.done else MaterialTheme.colorScheme.onSurfaceVariant); Column(Modifier.weight(1f)) { Text(x.str("title")); Muted(listOf(x.str("wn"), if (x.str("due").isEmpty()) "" else "حتى ${ltr(x.str("due"))}").filter { it.isNotEmpty() }.joinToString("، ")) }; if (g == Due.LATE) Tag("متأخرة", Tone.BAD) } }
} }

// ---------- الدردشة ----------
@Composable fun ChatScreen(model: AppModel, d: Data, u: User, id: String, title: String, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; val kept = unsent(model, "chat:$id"); var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(ends(kept)) }; Unsent(model, "chat:$id", text.text); var rt by rememberSaveable { mutableStateOf("") }; var rid by rememberSaveable { mutableStateOf("") }; var pick by remember { mutableStateOf(false) }; var del by remember { mutableStateOf("") }; var who by remember { mutableStateOf("") }
    val f = rememberFeed(model, 4000) { model.api.messages(id) }; val ref = Record.of(rt)?.let { it to rid }
    LaunchedEffect(Unit) { model.act { val j = model.api.chats(); j.docs("items").firstOrNull { it.str("id") == id }?.let { c -> who = when (c.str("kind")) { "gen" -> "يراها كل الموظفين"; "gp" -> { val m = c.strs("mem").toSet(); j.docs("staff").filter { it.str("id") in m }.joinToString("، ") { own(it.str("name")) } }; else -> "" } } } }
    Page(title, { nav.popBackStack() }, sub = who, busy = busy.value, bottom = {
        Composer(text, { text = it }, busy.value, "اكتب رسالة", above = { ref?.let { (r, i) -> Attached("${r.label} ${d.nameOf(r, i)}") { rt = ""; rid = "" } } }, tools = { IconButton({ pick = true }) { Icon(Icons.Outlined.AddLink, "إرفاق سجل", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }) { val b = text.text.trim(); model.act(busy) { model.api.send(id, b, ref); text = TextFieldValue(); rt = ""; rid = ""; f.again() } }
    }) { p -> Bubbles(f, u.id, "ابدأ المحادثة برسالة", p, foot = { m -> m.str("ref").split("|", limit = 2).let { x -> Record.of(x[0])?.let { r -> x.getOrNull(1)?.let { RecordLink(d, r, it, nav) } } } }) { m -> if (m.str("uid") == u.id || u.admin) listOf(Triple("حذف الرسالة", true) { del = m.str("id") }) else emptyList() } }
    if (pick) RecordPicker(d, u, { pick = false }) { r, i -> pick = false; rt = r.key; rid = i }
    del.let { m -> if (m.isNotEmpty()) Confirm("حذف الرسالة؟", "تختفي عند كل من في المحادثة.", "حذف", true, { del = "" }) { model.act(busy) { model.api.deleteMessage(id, m); f.again() } } }
}

/** اختيار سجل بالبحث: رقم الشحنة أو البوليصة، أو اسم العميل… */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun RecordPicker(d: Data, u: User, close: () -> Unit, pick: (Record, String) -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
    val kinds = Record.entries.filter { it.seenBy(u) }; var r by rememberSaveable { mutableStateOf(kinds.firstOrNull() ?: Record.SHIPMENT) }; var q by rememberSaveable { mutableStateOf("") }; val list = remember(r, norm(q), d) { d.shelf().find(r, q, 40) }
    Column(Modifier.fillMaxHeight(.85f).padding(horizontal = 16.dp).imePadding(), Arrangement.spacedBy(10.dp)) {
        Text("إرفاق سجل", style = MaterialTheme.typography.titleLarge); Chips(kinds.map { Triple(it, it.label, null as Int?) }, r) { r = it }; SearchBox(q, { q = it }, "الرقم أو العميل")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) { items(list, { "${r.key}${it.id}" }) { (_, id, name, sub) -> Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { pick(r, id) }.padding(8.dp, 10.dp)) { Text(name, style = MaterialTheme.typography.titleSmall); if (sub.isNotEmpty()) Muted(sub) } }; if (list.isEmpty()) item { Empty("لا نتائج مطابقة", "جرّب رقماً أو اسماً آخر") } }
    }
}

@Composable fun ChatsScreen(model: AppModel, u: User, nav: NavController) {
    var j by remember { mutableStateOf(EMPTY) }; val busy = remember { mutableStateOf(false) }; var new by rememberSaveable { mutableStateOf(false) }
    val load = loading(model, Unit) { j = model.api.chats() }
    Page("الدردشة", { nav.popBackStack() }, busy = busy.value, loading = load, fab = { Fab("محادثة جديدة") { new = true } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(j.docs("items"), { it.str("id") }) { c -> val l = c.obj("last"); val n = chatName(c); val kind = c.str("kind")
        Panel(onClick = { nav.go("chat", c.str("id"), n) }) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (kind) { "gen" -> Mark(Icons.Outlined.Forum, "محادثة عامة", MaterialTheme.colorScheme.primary); "gp" -> Mark(Icons.Outlined.Groups, "مجموعة", MaterialTheme.colorScheme.primary); else -> Face(n) }
            Column(Modifier.weight(1f)) { Text(n, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (l.isEmpty()) "لا رسائل بعد" else own(if (kind == "dm") l.str("b") else "${l.str("by")}: ${l.str("b")}"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Column(horizontalAlignment = Alignment.End) { if (l.isNotEmpty()) Muted(clock(l.long("ts"))); if (c.long("un") > 0) Badge(Modifier.padding(top = 2.dp), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) { Text(c.str("un")) } } } }
    } } }
    if (new) NewChat(j.docs("staff").filter { it.str("id") != u.id }, { new = false }) { name, who -> new = false; model.act(busy) { val id = if (name == null) model.api.openDm(who.first().str("id")) else model.api.newGroup(name, who.map { it.str("id") }); nav.go("chat", id, name?.trim() ?: who.first().str("name")) } }
}
/** name فارغ (null) لمحادثة مع زميل واحد */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NewChat(staff: List<Doc>, close: () -> Unit, start: (String?, List<Doc>) -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
    var group by rememberSaveable { mutableStateOf(false) }; var name by rememberSaveable { mutableStateOf("") }; var on by rememberSaveable { mutableStateOf(emptyList<String>()) }
    Column(Modifier.padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding().imePadding(), Arrangement.spacedBy(10.dp)) {
        Text("محادثة جديدة", style = MaterialTheme.typography.titleLarge); Chips(listOf(Triple(false, "مع زميل", null as Int?), Triple(true, "مجموعة", null)), group) { group = it }
        if (group) Field("اسم المجموعة", name, { name = it.take(60) }); if (staff.isEmpty()) Muted("لا يوجد زملاء لهم صلاحية الدردشة")
        LazyColumn(Modifier.weight(1f, false)) { items(staff, { it.str("id") }) { s -> val id = s.str("id"); val m = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            Row((if (group) m.toggleable(id in on, role = Role.Checkbox) { on = if (it) on + id else on - id } else m.clickable { start(null, listOf(s)) }).heightIn(min = 56.dp).padding(4.dp, 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (group) Checkbox(id in on, null); Face(s.str("name")); Text(s.str("name")) } } }
        if (group) Button({ start(name, staff.filter { it.str("id") in on }) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = name.isNotBlank() && on.isNotEmpty(), shape = MaterialTheme.shapes.medium) { Text("إنشاء المجموعة") }
    }
}
/** زر التعليقات في صفحة أي سجل */
@Composable fun CommentsButton(u: User, r: Record, id: String, title: String, nav: NavController) { if (u.can("cm") && r.seenBy(u)) IconButton({ nav.go("comments", r.key, id, title) }) { Icon(Icons.AutoMirrored.Outlined.Comment, "التعليقات") } }
