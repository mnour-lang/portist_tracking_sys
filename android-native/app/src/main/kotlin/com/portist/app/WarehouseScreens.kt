package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

@Composable fun WarehouseScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; var f by rememberSaveable { mutableStateOf("in") }; val k = norm(q); val all = d.loads.values; val inn = all.filter { loadedIn(it, d.ships) == null }
    val list = remember(d.loads, d.ships, k, f) { (when (f) { "in" -> inn; "ld" -> all.filter { loadedIn(it, d.ships) != null }; else -> all }).filter { k.isEmpty() || norm(listOf("code", "cu", "cc", "rcN", "rcP", "rcC", "goods").joinToString(" ") { x -> it.str(x) }).contains(k) }.sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") }) }
    var info by remember { mutableStateOf<CargoInfo?>(null) }; info?.let { CargoShare(model, it) { info = null } }
    // المستندات المطلوبة التي لم تُضف، لما في المستودع. وما حُمّل ينتقل نقصه إلى شحنته
    val lack = d.missing.filter { it.ship == "WH" }.associate { m -> val soon = d.ops.filter { it.kind == FieldOp.Kind.PAPER && it.waiting && it.args.str("cid") == m.cid }.map { AttachKind.of(it.args.str("k")) }.toSet(); m.cid to m.kinds - soon }.filter { it.value.isNotEmpty() }
    Page("المستودع", sub = if (inn.isEmpty()) "المستودع فارغ" else counted(inn.size, "حمولة واحدة", "حمولتان", "حمولات", "حمولة"), fab = { Fab("استلام حمولة") { nav.go("load", "new") } }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }; if (d.ops.isNotEmpty()) item { Waiting(d, nav) }
            items(d.ops.filter { it.kind == FieldOp.Kind.LOAD }, { it.id }) { o -> val r = o.args.obj("load"); Panel(foot = listOf(Link("الصور") { nav.go("photos", "WH", o.id, r.str("cu")) }, Link("المستندات") { nav.go("attach", "WH", o.id) })) { Text("${r.str("cu")} ← ${r.str("rcN")}", style = MaterialTheme.typography.titleMedium); Muted("${piecesText(loadTotals(r.docs("lines")).pk)}، ${ltr(r.str("date"))}"); Pending(if (o.waiting) "يُولَّد كودها عند الإرسال" else "لم يقبلها الخادم") } }
            if (all.isNotEmpty()) item { DeepSum("الموجود الآن", piecesText(inn.sumOf { it.num("pk") }), "${qty(r3(inn.sumOf { it.num("cbm") }))} م³، ${qty(r2(inn.sumOf { it.num("kg") }))} كغ") }
            item { SearchBox(q, { q = it }, "كود أو عميل أو مستلم") }; item { Chips(listOf(Triple("in", "في المستودع", inn.size as Int?), Triple("ld", "محمّلة", all.size - inn.size), Triple("all", "الكل", all.size)), f) { f = it } }
            items(list, { it.str("id") }) { r -> val s = loadedIn(r, d.ships)
                Panel(onClick = { nav.go("load", r.str("id")) }) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(Icons.Outlined.Inventory2); Column(Modifier.weight(1f)) { Text(r.str("cu"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(ltr(r.str("code"))) }; Tag(if (s == null) "في المستودع" else ltr(s), if (s == null) Tone.PLAIN else Tone.DONE) }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            if (r.str("rcN").isNotEmpty()) Text("المستلم: ${own(r.str("rcN"))}${r.str("rcC").let { if (it.isEmpty()) "" else "، ${own(it)}" }}", style = MaterialTheme.typography.bodyMedium)
                            Muted("${piecesText(r.num("pk"))}، ${qty(r.num("cbm"))} م³، ${qty(r.num("kg"))} كغ"); Muted("تاريخ الاستلام ${ltr(r.str("date"))}"); LoadPay(r, Modifier.padding(top = 6.dp))
                            lack[r.str("id")]?.let { Text("ينقص: ${kindsText(it)}", Modifier.padding(top = 4.dp), color = LocalSignals.current.wait, style = MaterialTheme.typography.bodySmall) }
                        }
                        IconButton({ info = loadInfo(d, r) }) { Icon(Icons.Outlined.Share, "مشاركة الحمولة ${r.str("code")}", tint = MaterialTheme.colorScheme.primary) }
                    }
                } }
            if (list.isEmpty() && !d.refreshing) item { Empty(if (all.isEmpty()) "المستودع فارغ" else "لا نتائج مطابقة", if (all.isEmpty()) "سجّل أول حمولة عند استلامها" else "جرّب كلمة أخرى أو التبويب الآخر") }
        }
    } }
}

/** حمولات في المستودع تُضاف إلى الشحنة دفعة واحدة. زر الإضافة ثابت تحت القائمة مهما طالت */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun StockPick(list: List<Doc>, close: () -> Unit, add: (List<String>) -> Unit) {
    var on by rememberSaveable { mutableStateOf(emptyList<String>()) }; var q by rememberSaveable { mutableStateOf("") }; val k = norm(q); val sel = list.map { it.str("id") }.filter { it in on }
    val found = list.filter { r -> k.isEmpty() || norm(listOf("code", "cu", "cc", "rcN", "rcP", "rcC", "goods").joinToString(" ") { r.str(it) }).contains(k) }; val c = MaterialTheme.colorScheme
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) { Column(Modifier.imePadding().navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 16.dp), Arrangement.spacedBy(12.dp)) {
        Text("حمولات المستودع", style = MaterialTheme.typography.titleLarge); if (list.size > 5) SearchBox(q, { q = it }, "كود أو عميل أو مستلم")
        LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(found, { it.str("id") }) { r -> val id = r.str("id")
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (id in on) c.primaryContainer else c.surfaceContainer).border(1.dp, if (id in on) c.primary else LocalSignals.current.line, MaterialTheme.shapes.medium).toggleable(id in on, role = Role.Checkbox) { on = if (it) on + id else on - id }.padding(4.dp, 10.dp, 14.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(id in on, null, Modifier.padding(10.dp)); Column(Modifier.weight(1f)) {
                        Row { Text(r.str("cu"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(ltr(r.str("code"))) }; if (r.str("rcN").isNotEmpty()) Muted("المستلم: ${own(r.str("rcN"))}${r.str("rcC").let { if (it.isEmpty()) "" else "، ${own(it)}" }}")
                        Muted("${piecesText(r.num("pk"))}، ${qty(r.num("cbm"))} م³، ${qty(r.num("kg"))} كغ")
                    } } }
            if (found.isEmpty()) item { Empty("لا نتائج مطابقة", "جرّب كلمة أخرى") }
        }
        Button({ add(sel) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = sel.isNotEmpty(), shape = MaterialTheme.shapes.medium) { Text(if (sel.isEmpty()) "إضافة المحدد" else "إضافة المحدد (${sel.size})") }
    } }
}

/** حالة المستحق على الحمولة وما بقي منه */
@Composable private fun LoadPay(r: Doc, modifier: Modifier = Modifier) {
    val rest = r2(r.num("pr") - r.num("pd")); val cur = r.str("pcu").ifEmpty { "$" }; if (r.num("pr") <= 0) return
    Row(modifier) { if (rest <= .004) Tag("مدفوعة بالكامل", Tone.DONE) else Tag(if (r.num("pd") > 0) "المتبقي ${money(rest, cur)}" else "غير مدفوعة: ${money(rest, cur)}", Tone.WAIT) }
}

/** المبلغان والعملة كما تظهر في الاستلام وبعد التحميل */
@Composable private fun Amounts(model: AppModel, d: Data, r: Doc, set: (Doc) -> Unit) {
    Head("المبالغ", action = "مدفوع بالكامل") { if (r.num("pr") <= 0) model.say("اكتب سعر البيع أولاً") else set(r.with("pd" to r.str("pr"))) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field("سعر البيع", r.str("pr"), { set(r.with("pr" to it)) }, Modifier.weight(1f), number = true); Field("المستلم منه", r.str("pd"), { set(r.with("pd" to it)) }, Modifier.weight(1f), number = true) }
    Pick("العملة", r.str("pcu"), (d.currencies + r.str("pcu")).filter { it.isNotEmpty() }.distinct().map { it to it }, { set(r.with("pcu" to it)) }, Modifier.fillMaxWidth())
    LoadPay(r); Muted("تظهر في رسالة المشاركة حالة المستحق فقط، دون المبالغ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LoadScreen(model: AppModel, d: Data, u: User, id: String, nav: NavController) {
    val isNew = id == "new"; val blank = doc("n" to "", "u" to UNITS[0], "l" to "", "w" to "", "h" to "", "kg" to ""); val saved = d.loads[id]
    var r by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(saved?.let { if (it.docs("lines").isEmpty()) it.with("lines" to listOf(blank)) else it } ?: doc("date" to today(), "pcu" to d.currencies.first(), "lines" to listOf(blank))) }
    val busy = remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }; var newCustomer by remember { mutableStateOf<Doc?>(null) }; var info by remember { mutableStateOf<CargoInfo?>(null) }; info?.let { CargoShare(model, it) { info = null } }; var talk by remember { mutableStateOf<Talk?>(null) }; talk?.let { ToChat(model, d, u, it) { talk = null } }
    val ship = saved?.let { loadedIn(it, d.ships) }; val edit = u.can("wh"); val cust = d.customers.find(r.str("cu")) ?: d.customers.byCode(r.str("cu")); var last by rememberSaveable { mutableStateOf(cust?.str("id").orEmpty()) }
    val draft = rememberDraft(model, "الحمولة لم تُحفظ بعد", r, if (isNew) "load" else "", r.str("cu")) { r = it; last = d.customers.find(it.str("cu"))?.str("id").orEmpty() }; val chain = rememberChain()
    fun set(k: String): (String) -> Unit = { r = r.with(k to it) }
    fun choose(v: String, n: Doc?) { r = senderFrom(r.with("cu" to v), d.customers.all[last], n, true); if (n != null) last = n.str("id") }
    val lines = r.docs("lines"); val t = loadTotals(lines)
    fun setLine(i: Int, k: String): (String) -> Unit = { v -> r = r.with("lines" to lines.mapIndexed { j, l -> if (i == j) l.with(k to v) else l }) }
    suspend fun fresh() = model.api.kv("pst_wh")["pst_wh"]!!.also { if (!isNew && it[id]?.long("ts") != saved?.long("ts")) { model.refresh(true); throw ApiException("عُدّلت الحمولة من جهاز آخر. ارجع وافتحها من جديد ثم أعد التعديل") } }
    /** more: بعد الحفظ يبدأ استلام حمولة أخرى للعميل نفسه، والكتابة في عدد قطعها مباشرة */
    fun save(more: Boolean = false) = model.act(busy) {
        val clean = r.with("pr" to latinDigits(r.str("pr")), "pd" to latinDigits(r.str("pd")), "lines" to lines.map { l -> listOf("n", "l", "w", "h", "kg").fold(l) { a, k -> a.with(k to latinDigits(a.str(k)).trim()) } })
        if (isNew) {
            model.api.checkLoad(clean, d.customers); val op = FieldOp.load(u, clean); val s = model.outbox.submit(op)?.load; draft.done()
            if (more) { model.say(if (s == null) LATER else "حُفظت الحمولة ${ltr(s.str("code"))}"); r = doc("cu" to r.str("cu"), "snP" to r.str("snP"), "snA" to r.str("snA"), "date" to r.str("date"), "pcu" to r.str("pcu"), "lines" to listOf(blank)); draft.again(r); chain.wanted = "n0"; if (s != null) model.refresh(); return@act }
            nav.popBackStack()
            model.shoot = s?.str("id") ?: op.id
            if (s == null) { model.say(LATER); nav.go("photos", "WH", op.id, r.str("cu").trim()) } else { model.say("حُفظت الحمولة ${ltr(s.str("code"))}"); nav.go("photos", "WH", s.str("id"), s.str("code")); model.refresh() }
            return@act
        }
        val all = fresh()
        if (ship != null) { model.api.saveLoadAmounts(id, r.str("pr"), r.str("pd"), r.str("pcu")); draft.done(); model.say("حُفظت المبالغ"); nav.popBackStack(); model.refresh(); return@act }
        val s = model.api.saveLoad(clean, d.customers, all); draft.done()
        model.api.rememberReceiver(s.str("cu"), Receiver(s.str("rcN"), s.str("rcP"), s.str("rcC"), s.str("rcA")))
        model.say("حُفظت الحمولة ${ltr(s.str("code"))}"); nav.popBackStack(); model.refresh()
    }
    /** المستلم مطلوب: تنتقل الكتابة إليه بدل البحث عنه. وعميل غير مسجل أو بلا كود يُسجَّل أولاً */
    fun known(then: () -> Unit) { if (ship == null && r.str("rcN").isBlank()) { chain.wanted = "rcN"; model.say("اكتب اسم المستلم") } else if (ship == null && (cust == null || cust.str("code").isBlank())) newCustomer = cust ?: newCustomer(d, r.str("cu").trim()).with("phone" to r.str("snP"), "addr" to r.str("snA")) else then() }
    FormPage(if (isNew) "استلام حمولة" else ltr(r.str("code")), { nav.popBackStack() }, if (isNew) "حفظ وتصوير البضاعة" else if (ship != null) "حفظ المبالغ" else "حفظ", busy.value, { known { save() } },
        edit && r.str("cu").isNotBlank() && t.pk > 0, if (isNew) "حفظ واستلام أخرى" else null, { known { save(true) } }, draft = draft, chain = chain, actions = { if (!isNew) { CommentsButton(u, Record.LOAD, id, r.str("code"), nav); if (edit && ship == null) MenuButton("خيارات الحمولة", listOf(Triple("حذف الحمولة", true) { del = true })) } }) {
        if (ship != null) Panel(foot = listOf(Link("فتح الشحنة") { nav.go("ship", ship) })) { Title("محمّلة في الشحنة ${ltr(ship)}"); Muted("تُعدَّل بياناتها من الشحنة، وتبقى مبالغها هنا") }
        // تُشارك النسخة المحفوظة، فلا مشاركة ما دام في النموذج تعديل لم يُحفظ
        saved?.let { x -> val same = (r.keys + x.keys - setOf("lines", "ts", "ver")).all { k -> r.str(k) == x.str(k) } && (x.docs("lines").isEmpty() || r.docs("lines") == x.docs("lines"))
            Actions(Triple(Icons.Outlined.PhotoCamera, "الصور") { if (ship != null) nav.go("photos", ship, x.str("cons"), r.str("code")) else nav.go("photos", "WH", id, r.str("code")) },
                if (ship == null && u.can("ship")) Triple(Icons.Outlined.DirectionsBoat, "تحميل في شحنة") { pick = true } else null,
                Triple(Icons.Outlined.Share, "مشاركة") { if (!same) model.say("احفظ التعديلات أولاً لتتمكن من مشاركتها") else if (!busy.value) info = loadInfo(d, x) },
                talkTo(d, x.str("cu"), x.str("snP"), "")?.let { t -> Triple(PhoneChat, "واتساب") { if (!same) model.say("احفظ التعديلات أولاً لتتمكن من مشاركتها") else talk = Talk(t.name, t.phone, loadInfo(d, x).text, t.cid) } })
            if (u.seesAttachments(true)) { val at = ship ?: "WH"; val c = if (ship == null) id else x.str("cons"); LaunchedEffect(at, c, d.files, model.fresh) { model.loadAttached(at, c) }
            holders(d, at, c).firstOrNull()?.let { h -> Panel(pad = 0) { AttachLine(model.attached(d, h), Modifier.padding(horizontal = 14.dp)) { nav.go("attach", at, c) } } } } }
        if (ship != null) {
            fun code(k: String) = r.str(k).let { if (it.isEmpty()) "" else ltr(it) }
            Panel { Facts("العميل المرسل" to r.str("cu"), "هاتف المرسل" to code("snP"), "المستلم" to listOf(r.str("rcN"), r.str("rcC")).filter { it.isNotEmpty() }.joinToString("، ") { own(it) }, "هاتف المستلم" to code("rcP"), "البضاعة" to r.str("goods"), "القطع" to "${piecesText(t.pk)}، ${qty(t.cbm)} م³، ${qty(t.kg)} كغ", "تاريخ الاستلام" to code("date"), "ملاحظات" to r.str("nt")) }
            Amounts(model, d, r) { r = it }; return@FormPage
        }
        CustomerField("العميل المرسل", r.str("cu"), { v -> choose(v, d.customers.find(v)) }, d.customers)
        if (edit && r.str("cu").isNotBlank() && (cust == null || cust.str("code").isBlank())) TextButton({ newCustomer = cust ?: newCustomer(d, r.str("cu").trim()).with("phone" to r.str("snP"), "addr" to r.str("snA")) }) { Text(if (cust == null) "إضافته إلى العملاء" else "تعيين كود للعميل") }
        Field("هاتف المرسل", r.str("snP"), set("snP"), phone = true); Field("عنوان المرسل", r.str("snA"), set("snA")); DateField("تاريخ الاستلام", r.str("date"), set("date"))
        if (isNew || u.admin) { Field("كود الحمولة", r.str("code"), set("code"), pass = isNew); if (isNew) Muted("اتركه فارغاً ليُولَّد من كود العميل" + cust?.str("code").orEmpty().let { if (it.isBlank()) "" else "، مثل ${ltr("$it-001")}" }) }
        Head("القطع"); Muted("الأبعاد بالسنتيمتر، والوزن هو وزن السطر كله")
        lines.forEachIndexed { i, l -> var unit by remember { mutableStateOf(false) }; Panel(pad = 12) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("سطر ${i + 1}: ${qty(loadTotals(listOf(l)).cbm)} م³", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (lines.size > 1) IconButton({ r = r.with("lines" to lines.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, "حذف السطر") } }
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) { Field("العدد", l.str("n"), setLine(i, "n"), Modifier.weight(1f), number = true, name = "n$i"); Field("النوع", shown(l.str("u"), UNITS), { setLine(i, "u")(stored(it, UNITS)) }, Modifier.weight(1f).onFocusChanged { unit = it.hasFocus }, pass = l.str("u").isNotEmpty()); Field("كغ", l.str("kg"), setLine(i, "kg"), Modifier.weight(1f), number = true) }
            if (unit) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { UNITS.filter { it != l.str("u") }.forEach { x -> Hint(x) { setLine(i, "u")(x) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field("طول", l.str("l"), setLine(i, "l"), Modifier.weight(1f), number = true); Field("عرض", l.str("w"), setLine(i, "w"), Modifier.weight(1f), number = true); Field("ارتفاع", l.str("h"), setLine(i, "h"), Modifier.weight(1f), number = true) }
        } }
        Row(Modifier.fillMaxWidth().foot(), Arrangement.spacedBy(10.dp)) { fun add(l: Doc) { r = r.with("lines" to lines + l); chain.wanted = "n${lines.size}" }
            Button({ add(lines.last()) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("نسخ السطر") }
            OutlinedButton({ add(blank) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("سطر جديد") }
        }
        Text("الإجمالي ${piecesText(t.pk)}، ${qty(t.cbm)} م³، ${qty(t.kg)} كغ", style = MaterialTheme.typography.titleMedium)
        Field("وصف البضاعة", r.str("goods"), set("goods")); Head("المستلم"); ReceiverFields(r, cust, d) { r = it }
        Amounts(model, d, r) { r = it }; Field("ملاحظات", r.str("nt"), set("nt"), lines = 2)
    }
    newCustomer?.let { c -> QuickCustomer(model, d, c, busy, { newCustomer = null }) { s -> newCustomer = null; choose(s.str("name"), s) } }
    if (del && saved != null) Confirm("حذف الحمولة ${ltr(saved.str("code"))}؟", "تُحذف من المستودع نهائياً مع صورها ومستنداتها.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteLoad(id); nav.popBackStack(); model.refresh(); model.say("حُذفت الحمولة") } }
    if (pick) ModalBottomSheet({ pick = false }) { val open = d.ships.values.filter { rawStage(it) == "ld" && !posted(it) }.sortedByDescending { it.str("code") }
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Head("اختر الشحنة") }; if (open.isEmpty()) item { Empty("لا شحنة في مرحلة التحميل", "أنشئ شحنة جديدة أولاً") }
            items(open) { s -> ShipCard(s) { pick = false; model.act(busy) { model.putShip(model.api.loadIntoShipment(d.loads[id]!!, s)); model.say("حُمّلت في ${ltr(s.str("code"))}"); nav.popBackStack(); model.refresh(true) } } }
        } }
}
