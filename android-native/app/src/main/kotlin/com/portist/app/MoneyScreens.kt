package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

private fun line(x: Doc) = "${ltr(x.str("code"))} · ${ltr(x.str("date"))}"
@Composable fun InvoiceCard(i: Doc, l: Ledger, onClick: () -> Unit) { val st = l.status(i); val rem = l.remaining(i)
    RecordCard(i.str("rcv").ifEmpty { "بلا اسم" }, money(i.num("t"), i.str("cur")), line(i), onClick, note = if (rem > 0 && rem < i.num("t")) "المتبقي ${money(rem, i.str("cur"))}" else "") {
        if (rem > 0 && i.str("due").let { it.isNotEmpty() && it < today() }) Tag("متأخرة", Tone.BAD); Tag(when (i.str("note")) { "cr" -> "إشعار دائن"; "db" -> "إشعار مدين"; else -> st.label }, tone(st)) }
}
@Composable private fun ReceiptCard(r: Doc, onClick: () -> Unit) = RecordCard(r.str("rcv").ifEmpty { "بلا اسم" }, money(r.num("t"), r.str("cur")), line(r), onClick) { if (r.str("st") == "void") Tag("ملغى", Tone.BAD) }

private fun financeTabs(u: User) = listOfNotNull(if (u.can("inv", "rc", "cust", "bal", "cost", "audit")) "inv" to "الفواتير" else null, if (u.can("rc", "cust", "audit")) "rc" to "الوصولات" else null, if (u.can("qt")) "qt" to "العروض" else null, if (u.can("cost")) "cost" to "التكاليف" else null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun MoneyScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val tabs = financeTabs(u); var tab by rememberSaveable { mutableStateOf(tabs.firstOrNull()?.first ?: "inv") }; var f by rememberSaveable { mutableStateOf("open") }; var q by rememberSaveable { mutableStateOf("") }; val k = norm(q); val l = d.ledger; val busy = remember { mutableStateOf(false) }
    var qs by rememberSaveable { mutableStateOf("") }; var v by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(COST_VIEW) }
    fun hit(x: Doc) = k.isEmpty() || norm(listOf("code", "rcv", "cref", "ship", "offno").joinToString(" ") { x.str(it) }).contains(k)
    val foreign = remember(d.ships, d.invoices) { if (u.can("cost")) d.foreignPaid(d.ships.values) else emptyList() }
    var rcs by remember { mutableStateOf<List<Doc>>(emptyList()) }; LaunchedEffect(tab, foreign) { if (tab == "cost" && foreign.isNotEmpty()) model.act { rcs = model.api.receiptsFor(foreign) } }
    val fins = remember(tab == "cost", d.ships, d.invoices, d.customers, d.policy, rcs) { if (tab != "cost") emptyList() else d.ships.values.map { it to finance(it, l, d.policy, rcs) } }
    val add: Pair<String, () -> Unit>? = when { tab == "inv" && u.can("inv") -> "فاتورة جديدة" to { nav.go("invoiceedit", "new") }; tab == "rc" && u.can("rc") -> "وصل جديد" to { nav.go("receiptedit", "new") }; tab == "qt" -> "عرض جديد" to { nav.go("quoteedit", "new") }; tab == "cost" -> "إضافة تكلفة" to { nav.go("cost", "any", "new") }; else -> null }
    val owed = remember(d.invoices, d.customers) { d.invoices.values.filter { l.remaining(it) > .004 } }
    Page("المالية", sub = if (!tabs.any { it.first == "inv" }) "" else if (owed.isEmpty()) "كل الفواتير مسددة" else counted(owed.size, "فاتورة واحدة غير مسددة", "فاتورتان غير مسددتين", "فواتير غير مسددة", "فاتورة غير مسددة"), busy = busy.value, fab = { add?.let { (t, go) -> Fab(t, onClick = go) } },
        below = if (tabs.size < 2) null else ({ BoxWithConstraints { val fit = fitted(tabs.map { tr(it.second) }, MaterialTheme.typography.titleSmall, share(tabs.size, 10.dp)); SecondaryTabRow(tabs.indexOfFirst { it.first == tab }.coerceAtLeast(0), containerColor = MaterialTheme.colorScheme.surfaceContainer, divider = {}) { tabs.forEach { (id, n) -> Tab(id == tab, { tab = id; q = "" }, Modifier.height(48.dp), unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant) { Text(n, style = fit, maxLines = 1) } } } } })) { p -> Column(Modifier.fillMaxSize().padding(p)) {
        Refresh(model, d) { LazyColumn(Modifier.fillMaxSize(), key(tab) { androidx.compose.foundation.lazy.rememberLazyListState() }, contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }
            when (tab) {
                "qt" -> quotesTab(d, q, { q = it }, qs, { qs = it }, nav)
                "cost" -> costCenter(model, d, u, v, { v = it }, busy, nav, fins)
                "rc" -> { val wait = d.cod.values.count { cashOpen(it, d.receipts) }; if (d.cod.isNotEmpty()) item { Entry(Icons.Outlined.Payments, "تحصيلات التسليم", if (wait == 0) "لا شيء للمتابعة" else counted(wait, "تحصيل واحد للمتابعة", "تحصيلان للمتابعة", "تحصيلات للمتابعة", "تحصيلاً للمتابعة"), wait.toLong()) { nav.go("cod") } }; item { SearchBox(q, { q = it }, "رقم الوصل أو العميل") }; val list = d.receipts.values.filter(::hit).sortedByDescending { it.str("code") }; items(list, { it.str("code") }) { ReceiptCard(it) { nav.go("receipt", it.str("code")) } }; if (list.isEmpty()) item { Empty(if (k.isEmpty()) "لا وصولات بعد" else "لا نتائج مطابقة", if (k.isEmpty()) if (u.can("rc")) "أنشئ وصلاً من الزر أدناه" else "تظهر الوصولات هنا فور تسجيلها" else "جرّب رقماً أو اسماً آخر") } }
                else -> {
                    val open = owed; val drafts = d.invoices.values.filter { l.status(it) == InvStatus.DRAFT }; val t = today()
                    item { val due = l.due(open); val late = l.due(open.filter { i -> i.str("due").let { it.isNotEmpty() && it < t } }); DeepSum("المتبقي للتحصيل", if (due.isEmpty()) "لا شيء" else dueText(due), bad = if (late.isEmpty()) "" else "متأخر ${dueText(late)}") }
                    linksEntry(d, u, nav)
                    item { SearchBox(q, { q = it }, "رقم الفاتورة أو العميل") }
                    item { Chips(listOf(Triple("open", "غير مسددة", open.size as Int?), Triple("draft", "مسودات", drafts.size), Triple("all", "الكل", d.invoices.size)), f) { f = it } }
                    val list = (when (f) { "open" -> open; "draft" -> drafts; else -> d.invoices.values }).filter(::hit).sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") }); items(list, { it.str("code") }) { InvoiceCard(it, l) { nav.go("invoice", it.str("code")) } }
                    if (list.isEmpty() && !d.refreshing) item { Empty(if (k.isNotEmpty()) "لا نتائج مطابقة" else if (f == "open") "كل الفواتير مسددة" else if (f == "draft") "لا مسودات" else "لا فواتير بعد", if (k.isNotEmpty()) "جرّب رقماً أو اسماً آخر" else "أنشئ فاتورة من الزر أدناه") }
                }
            }
        } }
    } }
}

/** بند فاتورة بأعمدته الظاهرة وحدها */
@Composable fun InvoiceRow(all: List<Doc>, r: Doc, cur: String) = Panel {
    Text(r.str("name").ifEmpty { "بند" }, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleSmall)
    all.filter { (it["v"] == null || shown(it)) && it.str("id") != "name" }.forEach { c -> if (c.str("t") == "calc") cell(all, r, c.str("id")).let { if (it != 0.0) Line(c.str("l"), money(it, cur)) } else r.str(c.str("id")).takeIf { it.isNotBlank() }?.let { v -> Line(c.str("l"), ltr(v + if (c.str("t") == "pct") "%" else "")) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun InvoiceScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    val i = d.invoices[code]; var full by remember { mutableStateOf<Doc?>(null) }; val busy = remember { mutableStateOf(false) }; var pay by rememberSaveable { mutableStateOf(false) }; var adjust by rememberSaveable { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    LaunchedEffect(code, i?.long("ts")) { if (i != null) model.act { full = model.api.invoice(code) } }
    val rem = i?.let(d.ledger::remaining) ?: 0.0; val cur = i?.str("cur").orEmpty()
    val st = i?.let(d.ledger::status); val note = i?.str("note").orEmpty().isNotEmpty(); val credit = i?.str("note") == "cr"; val lock = d.ships.values.any { closed(it) && (it.str("code") == i?.str("ship") || code in it.obj("fc").strs("invs")) }; val edit = i != null && !note && !lock && st != InvStatus.VOID && if (st == InvStatus.DRAFT) u.can("inv") else u.can("inv") && u.can("inv_unlock")
    Page(ltr(code), { nav.popBackStack() }, busy = busy.value, actions = {
        if (i != null) IconButton({ nav.go("paper", "invoice", code, "-") }) { Icon(Icons.Outlined.Print, "طباعة ومشاركة") }
        if (i != null) CommentsButton(u, Record.INVOICE, code, code, nav)
        if (edit) IconButton({ if (st == InvStatus.DRAFT) nav.go("invoiceedit", "edit:$code") else ask = "unlock" }) { Icon(Icons.Outlined.Edit, "تعديل الفاتورة") }
        if (i != null) MenuButton("خيارات الفاتورة", listOfNotNull(if (u.can("inv") && !note && !lock && st != InvStatus.DRAFT && st != InvStatus.VOID) Triple("إشعار دائن أو مدين", false) { adjust = true } else null, if (u.can("inv") && !note) Triple("نسخ إلى فاتورة جديدة", false) { nav.go("invoiceedit", "copy:$code") } else null, if (u.can("inv") && !note && !lock && st != InvStatus.VOID) Triple(if (i.str("ship").isEmpty()) "ربط بشحنة" else "تغيير الشحنة المرتبطة", false) { ask = "link" } else null, if (!note) copyLink(model, "invoice", code) else null,
            if (u.can("inv_cancel") && !lock && st == InvStatus.DRAFT) Triple("حذف المسودة", true) { ask = "del" } else null, if (u.can("inv_cancel") && !lock && st != InvStatus.DRAFT && st != InvStatus.VOID) Triple(if (note) "إلغاء الإشعار" else "إلغاء الفاتورة", true) { ask = "void" } else null))
    }, bottom = { if (st == InvStatus.DRAFT && u.can("inv")) Dock { Button({ ask = "issue" }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value && i!!.num("t") > 0, shape = MaterialTheme.shapes.medium) { Text("إصدار الفاتورة") } }
        else if (u.can("rc") && rem > .004) Dock { Button({ pay = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تسجيل دفعة") } } }) { p ->
        if (i == null) { Box(Modifier.padding(p)) { Empty("الفاتورة غير موجودة", "ربما حُذفت من جهاز آخر") }; return@Page }
        val f = full ?: i; val all = f.docs("cols")
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { val back = d.ledger.creditOf(code); val paid = i.num("pd"); val t = i.num("t")
                DeepSum(if (rem > 0) "المتبقي" else "الإجمالي", money(if (rem > 0) rem else t, cur), name = i.str("rcv").ifEmpty { "بلا اسم" }, part = if (rem > 0 && t > 0) 1 - rem / t else null, bad = if (rem > 0 && i.str("due").let { it.isNotEmpty() && it < today() }) "متأخرة ${counted(lateDays(i.str("due"), today()).toInt(), "يوماً", "يومين", "أيام", "يوماً")}" else "",
                    facts = listOf("الإجمالي" to if (rem > 0) money(t, cur) else "", "المدفوع" to if (credit || st == InvStatus.DRAFT) "" else money(paid, cur), "إشعارات دائنة" to if (back > 0) money(back, cur) else ""), tag = { if (note) DeepTag(if (credit) "إشعار دائن" else "إشعار مدين"); if (!credit || st == InvStatus.VOID) DeepTag(d.ledger.status(i).label, st == InvStatus.VOID) }) }
            item { Panel(foot = listOfNotNull(if (note && i.str("ref").isNotEmpty()) Link("الفاتورة الأصلية ${ltr(i.str("ref"))}") { nav.go("invoice", i.str("ref")) } else null, if (i.str("ship").isNotEmpty()) Link("فتح الشحنة ${ltr(i.str("ship"))}") { nav.go("ship", i.str("ship")) } else null)) {
                Facts("التاريخ" to ltr(i.str("date")), "الاستحقاق" to ltr(i.str("due")), "المرجع" to i.str("cref"), "رقم الفاتورة الرسمية" to f.str("offno"), "الهاتف" to ltr(f.str("rphone")), "السبب" to i.str("reason"), "ملاحظات" to f.str("notes")) } }
            if (full != null && f.docs("rows").isNotEmpty()) { item { Head("البنود") }; items(f.docs("rows")) { r -> InvoiceRow(all, r, cur) } }
            val ns = d.ledger.notesOf(code); if (ns.isNotEmpty()) { item { Head("الإشعارات") }; items(ns, { "n" + it.str("code") }) { InvoiceCard(it, d.ledger) { nav.go("invoice", it.str("code")) } } }
            val rs = f.strs("rcs"); if (rs.isNotEmpty() && u.can("rc", "cust", "audit")) { item { Head("الوصولات") }; items(rs) { n -> d.receipts[n]?.let { ReceiptCard(it) { nav.go("receipt", n) } } } }
        }
    }
    fun run(done: String, back: Boolean = false, b: suspend () -> Unit) = model.act(busy) { b(); if (back) nav.popBackStack(); model.sync(); model.say(done) }
    when (ask) {
        "issue" -> Confirm("إصدار الفاتورة؟", "تدخل في رصيد العميل وتُقفل، ويحتاج تعديلها بعد ذلك إلى صلاحية فك القفل.", "إصدار", false, { ask = "" }) { run("صدرت الفاتورة ${ltr(code)}") { model.api.issueInvoice(code) } }
        "unlock" -> Confirm("فك قفل الفاتورة؟", "الفاتورة صادرة. يُسجَّل فك القفل باسمك وتاريخه.", "فك القفل والتعديل", false, { ask = "" }) { nav.go("invoiceedit", "unlock:$code") }
        "del" -> Confirm("حذف المسودة؟", "تُحذف الفاتورة ${ltr(code)} نهائياً.", "حذف", true, { ask = "" }) { run("حُذفت المسودة", true) { model.api.deleteDraft(code) } }
        "void" -> Confirm(if (note) "إلغاء الإشعار؟" else "إلغاء الفاتورة؟", "تبقى مسجلة بحالة «ملغاة» ولا تدخل في رصيد العميل. لا يمكن التراجع عن الإلغاء.", if (note) "إلغاء الإشعار" else "إلغاء الفاتورة", true, { ask = "" }) { run(if (note) "أُلغي الإشعار" else "أُلغيت الفاتورة") { model.api.voidInvoice(code) } }
    }
    if (ask == "link" && i != null) LinkSheet(d, i, { ask = "" }) { ship, cargo -> ask = ""; run("حُفظ ربط الفاتورة") { model.api.linkInvoice(code, ship, cargo) } }
    if (adjust && i != null) {
        var kind by rememberSaveable { mutableStateOf("cr") }; var amt by rememberSaveable { mutableStateOf("") }; var why by rememberSaveable { mutableStateOf("") }; var day by rememberSaveable { mutableStateOf(today()) }; val v = parseNum(amt); val room = d.ledger.creditRoom(i); val over = kind == "cr" && v > room + .004
        Sheet("إشعار على ${ltr(code)}", { adjust = false }, "إصدار الإشعار", v > 0 && !over && why.isNotBlank() && !busy.value, { adjust = false; model.act(busy) { try { val (n, w) = model.api.issueNote(code, kind == "cr", v, why, day); model.say(w ?: "صدر الإشعار ${ltr(n)}"); model.sync(); nav.go("invoice", n) } catch (e: ApiException) { model.sync(); throw e } } }) {
            Chips(listOf(Triple("cr", "دائن: تخفيض", null), Triple("db", "مدين: إضافة", null)), kind) { kind = it }
            Muted(if (kind == "cr") "يخفض ما على العميل، والحد الأقصى ${money(room, cur)}" else "يضيف مبلغاً جديداً على العميل، ويُحصَّل بوصل استلام كأي فاتورة")
            Pair2 { Field("المبلغ", amt, { amt = it }, Modifier.weight(1f), number = true, suffix = cur, error = if (over) "أكبر من ${money(room, cur)}" else null); DateField("التاريخ", day, { day = it }, Modifier.weight(1f)) }
            Field("سبب الإشعار", why, { why = it })
        }
    }
    if (pay && i != null) ModalBottomSheet({ pay = false }, sheetState = rememberModalBottomSheetState(true)) {
        var amt by rememberSaveable { mutableStateOf(java.math.BigDecimal.valueOf(rem).stripTrailingZeros().toPlainString()) }; var m by rememberSaveable { mutableStateOf("cash") }; var n by rememberSaveable { mutableStateOf("") }; val v = parseNum(amt)
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            Text("دفعة من ${own(i.str("rcv"))}", style = MaterialTheme.typography.titleLarge); Muted("المتبقي ${money(rem, cur)}. يُنشأ وصل استلام ويُحدَّث المدفوع في الفاتورة."); Field("المبلغ", amt, { amt = it }, number = true, suffix = cur, error = if (v > rem + .004) "أكبر من المتبقي" else null); Pick("طريقة الدفع", m, METHODS, { m = it }, Modifier.fillMaxWidth()); Field("ملاحظات", n, { n = it })
            Button({ pay = false; model.act(busy) { try { val no = model.api.payInvoice(i, v, m, n, d.customers.find(i.str("rcv"))?.str("phone").orEmpty()); model.say(no.note ?: "حُفظ الوصل ${ltr(no.no)}") } finally { model.sync() } } }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = v > 0 && v <= rem + .004, shape = MaterialTheme.shapes.medium) { Text("حفظ الوصل") }
            TextButton({ pay = false; nav.go("receiptedit", "inv:$code") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("عملة أخرى أو توزيع على عدة فواتير") }
        }
    }
}
