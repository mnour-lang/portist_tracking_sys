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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

@Composable fun InvoiceCard(i: Doc, l: Ledger, onClick: () -> Unit) = Panel(onClick = onClick) {
    val st = l.status(i); val rem = l.remaining(i)
    Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(i.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (rem > 0 && i.str("due").let { it.isNotEmpty() && it < today() }) { Tag("متأخرة", Tone.BAD); Spacer(Modifier.width(6.dp)) }; Tag(when (i.str("note")) { "cr" -> "إشعار دائن"; "db" -> "إشعار مدين"; else -> st.label }, tone(st)) }
    Text(i.str("rcv").ifEmpty { "بلا اسم" }); Row { Muted(ltr(i.str("date")), Modifier.weight(1f)); Text(money(i.num("t"), i.str("cur")), style = MaterialTheme.typography.titleSmall) }
    if (rem > 0 && rem < i.num("t")) Text("المتبقي ${money(rem, i.str("cur"))}", color = LocalSignals.current.wait, style = MaterialTheme.typography.bodySmall)
}
@Composable private fun ReceiptCard(r: Doc, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(r.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (r.str("st") == "void") Tag("ملغى", Tone.BAD) }; Text(r.str("rcv")); Row { Muted(ltr(r.str("date")), Modifier.weight(1f)); Text(money(r.num("t"), r.str("cur")), style = MaterialTheme.typography.titleSmall) }
}

private fun financeTabs(u: User) = listOfNotNull(if (u.can("inv", "rc", "cust", "bal", "cost", "audit")) "inv" to "الفواتير" else null, if (u.can("rc", "cust", "audit")) "rc" to "الوصولات" else null, if (u.can("qt")) "qt" to "العروض" else null, if (u.can("cost")) "cost" to "التكاليف" else null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun MoneyScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val tabs = financeTabs(u); var tab by rememberSaveable { mutableStateOf(tabs.firstOrNull()?.first ?: "inv") }; var f by rememberSaveable { mutableStateOf("open") }; var q by rememberSaveable { mutableStateOf("") }; val k = norm(q); val l = d.ledger; val busy = remember { mutableStateOf(false) }
    var qs by rememberSaveable { mutableStateOf("") }; var view by rememberSaveable { mutableStateOf("net") }; var sup by rememberSaveable { mutableStateOf("") }
    fun hit(x: Doc) = k.isEmpty() || norm(listOf("code", "rcv", "cref", "ship", "offno").joinToString(" ") { x.str(it) }).contains(k)
    val foreign = remember(d.ships, d.invoices) { if (!u.can("cost")) emptyList() else d.ships.values.flatMap { sh -> l.links(sh).values.map { it.invoice }.filter { l.live(it) && it.num("pd") > 0 && it.str("cur").ifEmpty { "$" } != sh.str("cur").ifEmpty { "$" } } }.map { it.str("code") }.distinct() }
    var rcs by remember { mutableStateOf<List<Doc>>(emptyList()) }; LaunchedEffect(tab, foreign) { if (tab == "cost" && foreign.isNotEmpty()) model.act { rcs = model.api.receiptsFor(foreign) } }
    val fins = remember(tab == "cost", d.ships, d.invoices, d.customers, d.policy, rcs) { if (tab != "cost") emptyList() else d.ships.values.sortedByDescending { it.str("code") }.map { it to finance(it, l, d.policy, rcs) }.filter { it.second.total.let { t -> t.rev != 0.0 || t.cost != 0.0 || t.inv != 0.0 } } }
    val add: Pair<String, () -> Unit>? = when { tab == "inv" && u.can("inv") -> "فاتورة جديدة" to { nav.go("invoiceedit", "new") }; tab == "rc" && u.can("rc") -> "وصل جديد" to { nav.go("receiptedit", "new") }; tab == "qt" -> "عرض جديد" to { nav.go("quoteedit", "new") }; tab == "cost" -> "إضافة تكلفة" to { nav.go("cost", "any", "new") }; else -> null }
    Page("المالية", busy = busy.value, fab = { add?.let { (t, go) -> ExtendedFloatingActionButton({ Text(t) }, { Icon(Icons.Outlined.Add, t) }, go) } }) { p -> Column(Modifier.fillMaxSize().padding(p)) {
        if (tabs.size > 1) SecondaryTabRow(tabs.indexOfFirst { it.first == tab }.coerceAtLeast(0), containerColor = MaterialTheme.colorScheme.background) { tabs.forEach { (id, n) -> Tab(id == tab, { tab = id; q = "" }, Modifier.height(48.dp)) { Text(n, style = MaterialTheme.typography.titleSmall) } } }
        Refresh(model, d) { LazyColumn(Modifier.fillMaxSize(), key(tab) { androidx.compose.foundation.lazy.rememberLazyListState() }, contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(d) }
            when (tab) {
                "qt" -> quotesTab(d, q, { q = it }, qs, { qs = it }, nav)
                "cost" -> costsTab(model, d, view, { view = it }, sup, { sup = it }, busy, nav, fins)
                "rc" -> { val wait = d.cod.values.count { cashOpen(it, d.receipts) }; if (d.cod.isNotEmpty()) item { Entry(Icons.Outlined.Payments, "تحصيلات التسليم", if (wait == 0) "لا شيء للمتابعة" else counted(wait, "تحصيل واحد للمتابعة", "تحصيلان للمتابعة", "تحصيلات للمتابعة", "تحصيلاً للمتابعة"), wait.toLong()) { nav.go("cod") } }; item { SearchBox(q, { q = it }, "رقم الوصل أو العميل") }; val list = d.receipts.values.filter(::hit).sortedByDescending { it.str("code") }; items(list, { it.str("code") }) { ReceiptCard(it) { nav.go("receipt", it.str("code")) } }; if (list.isEmpty()) item { Empty(if (k.isEmpty()) "لا وصولات بعد" else "لا نتائج مطابقة", if (k.isEmpty()) if (u.can("rc")) "أنشئ وصلاً من الزر أدناه" else "تظهر الوصولات هنا فور تسجيلها" else "جرّب رقماً أو اسماً آخر") } }
                else -> {
                    val open = d.invoices.values.filter { l.remaining(it) > .004 }; val drafts = d.invoices.values.filter { l.status(it) == InvStatus.DRAFT }
                    item { val due = l.due(open); Panel { Muted("المتبقي للتحصيل"); Text(if (due.isEmpty()) "لا شيء" else dueText(due), style = MaterialTheme.typography.headlineSmall) } }
                    item { SearchBox(q, { q = it }, "رقم الفاتورة أو العميل") }
                    item { Chips(listOf(Triple("open", "غير مسددة", open.size as Int?), Triple("draft", "مسودات", drafts.size), Triple("all", "الكل", d.invoices.size)), f) { f = it } }
                    val list = (when (f) { "open" -> open; "draft" -> drafts; else -> d.invoices.values }).filter(::hit).sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") }); items(list, { it.str("code") }) { InvoiceCard(it, l) { nav.go("invoice", it.str("code")) } }
                    if (list.isEmpty() && !d.refreshing) item { Empty(if (k.isNotEmpty()) "لا نتائج مطابقة" else if (f == "open") "كل الفواتير مسددة" else if (f == "draft") "لا مسودات" else "لا فواتير بعد", if (k.isNotEmpty()) "جرّب رقماً أو اسماً آخر" else "أنشئ فاتورة من الزر أدناه") }
                }
            }
        } }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun InvoiceScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    val i = d.invoices[code]; var full by remember { mutableStateOf<Doc?>(null) }; val busy = remember { mutableStateOf(false) }; var pay by rememberSaveable { mutableStateOf(false) }; var adjust by rememberSaveable { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    LaunchedEffect(code, i?.long("ts")) { if (i != null) model.act { full = model.api.invoice(code) } }
    val rem = i?.let(d.ledger::remaining) ?: 0.0; val cur = i?.str("cur").orEmpty()
    val st = i?.let(d.ledger::status); val note = i?.str("note").orEmpty().isNotEmpty(); val credit = i?.str("note") == "cr"; val lock = d.ships.values.any { closed(it) && (it.str("code") == i?.str("ship") || code in it.obj("fc").strs("invs")) }; val edit = i != null && !note && !lock && st != InvStatus.VOID && if (st == InvStatus.DRAFT) u.can("inv") else u.can("inv") && u.can("inv_unlock")
    Page(ltr(code), { nav.popBackStack() }, busy = busy.value, actions = {
        if (edit) IconButton({ if (st == InvStatus.DRAFT) nav.go("invoiceedit", "edit:$code") else ask = "unlock" }) { Icon(Icons.Outlined.Edit, "تعديل الفاتورة") }
        if (i != null) CommentsButton(u, Record.INVOICE, code, code, nav)
        if (i != null) IconButton({ nav.go("paper", "invoice", code, "-") }) { Icon(Icons.Outlined.Print, "طباعة ومشاركة") }
        if (i != null) MenuButton("خيارات الفاتورة", listOfNotNull(if (u.can("inv") && !note && !lock && st != InvStatus.DRAFT && st != InvStatus.VOID) Triple("إشعار دائن أو مدين", false) { adjust = true } else null, if (u.can("inv") && !note) Triple("نسخ إلى فاتورة جديدة", false) { nav.go("invoiceedit", "copy:$code") } else null,
            if (u.can("inv_cancel") && !lock && st == InvStatus.DRAFT) Triple("حذف المسودة", true) { ask = "del" } else null, if (u.can("inv_cancel") && !lock && st != InvStatus.DRAFT && st != InvStatus.VOID) Triple(if (note) "إلغاء الإشعار" else "إلغاء الفاتورة", true) { ask = "void" } else null))
    }, bottom = { if (st == InvStatus.DRAFT && u.can("inv")) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Button({ ask = "issue" }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp).height(52.dp), enabled = !busy.value && i!!.num("t") > 0, shape = MaterialTheme.shapes.medium) { Text("إصدار الفاتورة") } }
        else if (u.can("rc") && rem > .004) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Button({ pay = true }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp).height(52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تسجيل دفعة") } } }) { p ->
        if (i == null) { Box(Modifier.padding(p)) { Empty("الفاتورة غير موجودة", "ربما حُذفت من جهاز آخر") }; return@Page }
        val f = full ?: i; val all = f.docs("cols"); val cols = all.filter { (it["v"] == null || shown(it)) && it.str("id") != "name" }
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Panel { Row { Text(i.str("rcv"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); if (note) { Tag(if (credit) "إشعار دائن" else "إشعار مدين"); Spacer(Modifier.width(6.dp)) }; if (!credit || st == InvStatus.VOID) Tag(d.ledger.status(i).label, tone(d.ledger.status(i))) }; Spacer(Modifier.height(8.dp)); Line("الإجمالي", money(i.num("t"), cur)); if (!credit) Line("المدفوع", money(i.num("pd"), cur)); if (d.ledger.creditOf(code) > 0) Line("إشعارات دائنة", money(d.ledger.creditOf(code), cur)); if (rem > 0) Row(Modifier.padding(top = 6.dp)) { Text("المتبقي", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(money(rem, cur), color = LocalSignals.current.wait, style = MaterialTheme.typography.titleMedium) } } }
            item { Panel { Line("التاريخ", ltr(i.str("date"))); Line("الاستحقاق", i.str("due")); Line("المرجع", i.str("cref")); Line("رقم الفاتورة الرسمية", f.str("offno")); Line("الهاتف", ltr(f.str("rphone"))); Line("السبب", i.str("reason")); if (note && i.str("ref").isNotEmpty()) TextButton({ nav.go("invoice", i.str("ref")) }, contentPadding = PaddingValues(0.dp)) { Text("الفاتورة الأصلية ${ltr(i.str("ref"))}") }; Line("ملاحظات", f.str("notes")); if (i.str("ship").isNotEmpty()) TextButton({ nav.go("ship", i.str("ship")) }) { Text("فتح الشحنة ${ltr(i.str("ship"))}") } } }
            if (full != null && f.docs("rows").isNotEmpty()) { item { Head("البنود") }; items(f.docs("rows")) { r -> Panel { Text(r.str("name").ifEmpty { "بند" }, style = MaterialTheme.typography.titleSmall); cols.forEach { c -> if (c.str("t") == "calc") cell(all, r, c.str("id")).let { if (it != 0.0) Line(c.str("l"), money(it, cur)) } else r.str(c.str("id")).takeIf { it.isNotBlank() }?.let { v -> Line(c.str("l"), ltr(v + if (c.str("t") == "pct") "%" else "")) } } } } }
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
            Text("دفعة من ${i.str("rcv")}", style = MaterialTheme.typography.titleLarge); Muted("المتبقي ${money(rem, cur)}. يُنشأ وصل استلام ويُحدَّث المدفوع في الفاتورة."); Field("المبلغ", amt, { amt = it }, number = true, suffix = cur, error = if (v > rem + .004) "أكبر من المتبقي" else null); Pick("طريقة الدفع", m, METHODS, { m = it }, Modifier.fillMaxWidth()); Field("ملاحظات", n, { n = it })
            Button({ pay = false; model.act(busy) { try { val no = model.api.payInvoice(i, v, m, n, d.customers.find(i.str("rcv"))?.str("phone").orEmpty()); model.say(no.note ?: "حُفظ الوصل ${ltr(no.no)}") } finally { model.sync() } } }, Modifier.fillMaxWidth().height(52.dp), enabled = v > 0 && v <= rem + .004, shape = MaterialTheme.shapes.medium) { Text("حفظ الوصل") }
            TextButton({ pay = false; nav.go("receiptedit", "inv:$code") }, Modifier.fillMaxWidth().height(48.dp)) { Text("عملة أخرى أو توزيع على عدة فواتير") }
        }
    }
}

@Composable fun CustomersScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; val k = norm(q); val list = remember(d.customers, k) { d.customers.all.values.filter { k.isEmpty() || norm(listOf(it.str("name"), it.str("code"), it.str("phone")).plus(it.strs("aliases")).joinToString(" ")).contains(k) }.sortedBy { norm(it.str("name")) } }
    Page("العملاء", { nav.popBackStack() }, fab = { if (u.can("cust")) ExtendedFloatingActionButton({ Text("عميل جديد") }, { Icon(Icons.Outlined.Add, "عميل جديد") }, { nav.go("customeredit", "new") }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SearchBox(q, { q = it }, "الاسم أو الكود أو الهاتف") }; items(list, { it.str("id") }) { c -> Panel(onClick = { nav.go("customer", c.str("id")) }) { Row(verticalAlignment = Alignment.CenterVertically) { Text(c.str("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(ltr(c.str("code"))) }; if (c.str("phone").isNotEmpty()) Muted(ltr(c.str("phone"))) } }
        if (list.isEmpty()) item { Empty(if (d.customers.all.isEmpty()) "الدليل فارغ" else "لا نتائج مطابقة", "أضف العميل أو جرّب اسماً آخر") }
    } }
}

@Composable fun CustomerScreen(model: AppModel, d: Data, u: User, id: String, nav: NavController) {
    val c = d.customers.all[id]; val ctx = LocalContext.current; val inv = remember(d.invoices, c) { c?.let(d.ledger::ofCustomer).orEmpty().sortedByDescending { it.str("date") } }; val due = d.ledger.due(inv)
    Page(c?.str("name") ?: "عميل", { nav.popBackStack() }, actions = { if (c != null) CommentsButton(u, Record.CUSTOMER, id, c.str("name"), nav); if (u.can("cust") && c != null) IconButton({ nav.go("customeredit", id) }) { Icon(Icons.Outlined.Edit, "تعديل العميل") } }) { p -> if (c != null) LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Panel { if (u.can("bal", "cust", "rc")) { Muted("الرصيد المستحق"); Text(if (due.isEmpty()) "لا شيء" else dueText(due), style = MaterialTheme.typography.headlineSmall, color = if (due.isEmpty()) MaterialTheme.colorScheme.onSurface else LocalSignals.current.wait) }; Line("الكود", ltr(c.str("code"))); Line("الهاتف", c.str("phone").let { if (it.isEmpty()) "" else ltr(it) }); Line("العنوان", c.str("addr")); Line("البريد", c.str("email")); Line("الرقم الضريبي", c.str("tax")); Line("ملاحظات", c.str("notes")); Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            if (u.can("rc", "cust", "audit")) Button({ nav.go("paper", "statement", id, "-") }, Modifier.weight(1f).height(48.dp), shape = MaterialTheme.shapes.medium) { Text("كشف حساب") }
            if (c.str("phone").isNotEmpty()) OutlinedButton({ dial(ctx, c.str("phone")) }, Modifier.weight(1f).height(48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Call, null); Spacer(Modifier.width(8.dp)); Text("اتصال") } }
            if (u.can("rc")) OutlinedButton({ nav.go("receiptedit", "cust:$id") }, Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp), shape = MaterialTheme.shapes.medium) { Text("وصل استلام") } } }
        val sh = d.ships.values.filter { s -> cargoOf(s).any { d.customers.key(it.str("cust")) == id } }.sortedByDescending { it.str("code") }.take(10)
        if (sh.isNotEmpty()) { item { Head("آخر الشحنات") }; items(sh, { "s" + it.str("code") }) { ShipCard(it, d, u) { nav.go("ship", it.str("code")) } } }; if (inv.isNotEmpty()) { item { Head("الفواتير") }; items(inv, { "i" + it.str("code") }) { InvoiceCard(it, d.ledger) { nav.go("invoice", it.str("code")) } } }
    } }
}

@Composable fun CustomerEditScreen(model: AppModel, d: Data, id: String, back: () -> Unit) {
    var c by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(d.customers.all[id] ?: doc("name" to "", "aliases" to emptyList<String>(), "phone" to "", "code" to d.customers.nextCode(), "addr" to "", "email" to "", "tax" to "", "notes" to "")) }; val busy = remember { mutableStateOf(false) }; fun set(k: String): (String) -> Unit = { c = c.with(k to it) }
    FormPage(if (id == "new") "عميل جديد" else "تعديل العميل", back, "حفظ العميل", busy.value, { model.act(busy) { model.api.saveCustomer(c, Customers(model.api.kv("pst_cust")["pst_cust"]!!)); model.say("حُفظ العميل"); back(); model.refresh() } }, c.str("name").isNotBlank()) {
        Field("الاسم التجاري", c.str("name"), set("name")); Field("الكود", c.str("code"), set("code")); Field("الهاتف", c.str("phone"), set("phone"), phone = true); Field("العنوان", c.str("addr"), set("addr")); Field("البريد الإلكتروني", c.str("email"), set("email")); Field("الرقم الضريبي", c.str("tax"), set("tax")); Field("ملاحظات", c.str("notes"), set("notes"), lines = 3)
    }
}
