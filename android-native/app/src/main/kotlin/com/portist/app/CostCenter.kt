package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/* مركز التكاليف: أرباح الشحنات، وسجل البنود، والموردون.
   خيارات الصفحة في وثيقة واحدة: تُحفظ معها، وتُمرَّر كما هي إلى التقرير المطبوع فيطابق ما على الشاشة */
val COST_VIEW = doc("view" to "net", "paid" to "0")
private const val NO_SHIP = "فواتير بدون شحنة"
private inline fun <reified T : Enum<T>> Doc.oneOf(k: String, other: T) = enumValues<T>().firstOrNull { it.name == str(k) } ?: other
fun Doc.costFilter() = CostFilter(str("target"), str("type"), str("supplier"), when (str("paid")) { "1" -> true; "0" -> false; else -> null }, oneOf("span", Span.ALL))
fun Doc.netSpan() = oneOf("days", Span.ALL)
fun Doc.netCur(curs: List<String>) = curs.firstOrNull { it == str("cur") } ?: curs.firstOrNull() ?: "$"
/** الشحنات التي تطابق العملة والفترة والبحث، بترتيبها */
fun Doc.nets(d: Data, fins: List<Pair<Doc, Fin>>): List<Pair<Doc, Fin>> { val cur = netCur(profitCurrencies(d.ships.values, d.costs)); return fins.filter { it.second.cur == cur }.picked(netSpan(), str("q"), oneOf("order", ProfitOrder.NEW), LocalDate.now()) }

/** أزرار أعلى الصفحة: طباعة المعروض، وملف CSV للسجل */
@Composable fun CostActions(model: AppModel, d: Data, v: Doc, busy: MutableState<Boolean>, nav: NavController) {
    val ctx = LocalContext.current; val save = rememberSaver(model); val log = v.str("view") == "ledger"
    fun file(then: suspend (List<File>) -> Unit) = model.act(busy) { val s = withContext(Dispatchers.Default) { csv(ledgerRows(d.costs.filtered(v.costFilter(), LocalDate.now()))) }; then(draftFiles(ctx, listOf("costs-${today()}.csv" to s))) }
    if (v.str("view") != "sup") IconButton({ nav.go("paper", if (log) "ledger" else "profits", "-", v.toString()) }) { Icon(Icons.Outlined.Print, if (log) "طباعة سجل التكاليف" else "طباعة ملخص الأرباح") }
    if (log) MenuButton("خيارات السجل", listOf(Triple("مشاركة ملف CSV", false) { file { f -> if (!send(ctx, f.map(ctx::out), "text/csv", "", "")) model.say("لا يوجد تطبيق للمشاركة") } }, Triple("حفظ ملف CSV", false) { file { save(it, "text/csv") } }))
}

fun LazyListScope.costCenter(model: AppModel, d: Data, u: User, v: Doc, set: (Doc) -> Unit, busy: MutableState<Boolean>, nav: NavController, fins: List<Pair<Doc, Fin>>) {
    item { Chips(listOf(Triple("net", "الأرباح", null as Int?), Triple("ledger", "سجل التكاليف", null), Triple("sup", "الموردون", null)), v.str("view")) { set(v.with("view" to it, "sup" to "")) } }
    when (v.str("view")) { "net" -> profits(d, u, v, set, nav, fins); "ledger" -> ledger(model, d, v, set, busy, nav); else -> suppliers(model, d, v, set, busy, nav) }
}

private fun LazyListScope.profits(d: Data, u: User, v: Doc, set: (Doc) -> Unit, nav: NavController, fins: List<Pair<Doc, Fin>>) {
    val curs = profitCurrencies(d.ships.values, d.costs); val cur = v.netCur(curs); val list = v.nets(d, fins); val cash = d.policy != "inv"
    val lone = invoiceNets(d.costs, d.invoices, cur, cash, v.netSpan(), v.str("q"), LocalDate.now())
    linksEntry(d, u, nav)
    item { SearchBox(v.str("q"), { set(v.with("q" to it)) }, "رقم الشحنة أو العميل أو البوليصة") }
    if (curs.size > 1) item { Chips(curs.map { Triple(it, it, null as Int?) }, cur) { set(v.with("cur" to it)) } }
    item { Pair2 { Pick("الفترة", v.netSpan().name, Span.entries.map { it.name to it.label }, { set(v.with("days" to it)) }, Modifier.weight(1f)); Pick("الترتيب", v.str("order").ifEmpty { ProfitOrder.NEW.name }, ProfitOrder.entries.map { it.name to it.label }, { set(v.with("order" to it)) }, Modifier.weight(1f)) } }
    if (list.isNotEmpty()) item { NetPanel(list.map { it.second.total }, cur, cash, d) }
    items(list, { "n" + it.first.str("code") }) { (sh, f) -> val t = f.total
        Panel(onClick = { nav.go("shipfin", sh.str("code")) }) { Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(ltr(sh.str("code")), style = MaterialTheme.typography.titleMedium); Muted(cargoOf(sh).map { it.str("cust") }.filter { it.isNotBlank() }.distinct().let { l -> if (l.isEmpty()) "لا حمولات بعد" else l[0] + if (l.size > 1) " +${l.size - 1}" else "" }); Muted("${if (f.cash) "المحصَّل" else "الإيراد"} ${money(t.rev, f.cur)}، التكاليف ${money(t.cost, f.cur)}") }
            Column(horizontalAlignment = Alignment.End) { Text(if (t.rev == 0.0 && t.cost == 0.0) "—" else money(t.net, f.cur), color = signed(t.net), style = MaterialTheme.typography.titleSmall); t.margin?.let { Muted(ltr("${plain(it)}%")) }; if (f.other.isNotEmpty()) Tag("ناقص سعر صرف", Tone.WAIT) }
        } } }
    if (lone.isNotEmpty()) {
        item { Head(NO_SHIP) }
        items(lone, { "i" + it.code }) { x -> Panel(onClick = { nav.go("invoice", x.code) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(x.code), style = MaterialTheme.typography.titleMedium); Muted(x.invoice.str("rcv")); Muted("${if (cash) "المحصَّل" else "الإيراد"} ${money(x.rev, cur)}، التكاليف ${money(x.cost, cur)}") }; Column(horizontalAlignment = Alignment.End) { Text(money(x.net, cur), color = signed(x.net), style = MaterialTheme.typography.titleSmall); if (x.missing) Tag("ناقص سعر صرف", Tone.WAIT) } } } }
    }
    if (list.isEmpty() && lone.isEmpty()) item { if (d.ships.isEmpty()) Empty("لا شحنات بعد", "تظهر الأرباح هنا بعد تسجيل الشحنات وتكاليفها") else Empty("لا شحنات مطابقة", "غيّر الفترة أو العملة أو كلمة البحث") }
}
@Composable private fun NetPanel(l: List<FinTotals>, cur: String, cash: Boolean, d: Data) = Panel {
    fun sum(f: (FinTotals) -> Double) = r2(l.sumOf(f))
    val net = sum { it.net }; val svc = sum { it.svc }; val left = sum { it.unpaidManual }
    Muted("${if (cash) "الربح المُحقَّق" else "صافي الربح"} من ${counted(l.size, "شحنة واحدة", "شحنتين", "شحنات", "شحنة")}"); Text(money(net, cur), style = MaterialTheme.typography.headlineSmall, color = signed(net)); Spacer(Modifier.height(6.dp))
    Line("المفوتر", money(sum { it.inv }, cur)); Line("المحصَّل من العملاء", money(sum { it.col }, cur)); Line("التكاليف", money(sum { it.cost }, cur)); if (left > .004) Line("غير مدفوع للموردين", money(left, cur))
    if (svc > 0) Line("الهامش على إيراد الخدمات", ltr("${plain(Math.round(net / svc * 1000) / 10.0)}%")); if (cash) Line("الربح المتوقع بعد تحصيل المتبقي", money(sum { it.expected }, cur)); Muted(policyHint(d))
}

private fun LazyListScope.ledger(model: AppModel, d: Data, v: Doc, set: (Doc) -> Unit, busy: MutableState<Boolean>, nav: NavController) {
    val f = v.costFilter(); val every = d.costs.filtered(f.copy(paid = null), LocalDate.now()); val l = every.filter { f.paid == null || (costLeft(it.x) <= .004) == f.paid }; val open = every.count { costLeft(it.x) > .004 }
    item { FilterBar(d, v, f, set, listOf(Triple("0", "غير مدفوعة", open), Triple("1", "مدفوعة", every.size - open), Triple("", "الكل", every.size))) }
    if (l.isNotEmpty() && f.paid == false) item { Panel { Muted("غير مدفوع"); Text(dueText(l.totals().associate { it.cur to it.left }), style = MaterialTheme.typography.titleLarge, color = LocalSignals.current.wait) } }
    else if (l.isNotEmpty()) item { Panel { l.totals().forEachIndexed { i, t -> if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp)); Line("إجمالي التكاليف", money(t.all, t.cur)); Sum("غير مدفوع", if (t.left > .004) money(t.left, t.cur) else "لا شيء", if (t.left > .004) LocalSignals.current.wait else androidx.compose.ui.graphics.Color.Unspecified) } } }
    items(l, { it.target + it.x.str("id") }) { CostCard(model, d, it, d.ships[it.target]?.let(::closed) == true, busy, nav, true) }
    if (l.isEmpty()) item { if (d.costs.isEmpty()) Empty("لا تكاليف مسجلة بعد", "أضف أول تكلفة من الزر أدناه") else Empty("لا تكاليف مطابقة", if (f.copy(paid = null).on) "غيّر التصفية أو أزلها" else "كل البنود في التبويب الآخر") }
}
/** حالة الدفع ظاهرة دائماً، وبقية التصفية في نموذج يُفتح من الزر */
@Composable private fun FilterBar(d: Data, v: Doc, f: CostFilter, set: (Doc) -> Unit, paid: List<Triple<String, String, Int?>>) {
    var open by remember { mutableStateOf(false) }; val on = f.copy(paid = null).on
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Chips(paid, v.str("paid")) { set(v.with("paid" to it)) } }; FilledTonalIconButton({ open = true }, shape = MaterialTheme.shapes.medium) { BadgedBox({ if (on) Badge() }) { Icon(Icons.Outlined.FilterList, "تصفية السجل") } } }
        if (on) Row(verticalAlignment = Alignment.CenterVertically) { Muted(listOf(if (f.target == "inv:") NO_SHIP else ltr(f.target), f.type, own(f.supplier), if (f.span == Span.ALL) "" else f.span.label).filter { it.isNotEmpty() }.joinToString("، "), Modifier.weight(1f)); TextButton({ set(v.without("target", "type", "supplier", "span")) }) { Text("إزالة التصفية") } }
    }
    if (open) {
        var x by remember { mutableStateOf(v) }; var ship by remember { mutableStateOf(if (f.target == "inv:") tr(NO_SHIP) else f.target) }; val code = ship.trim().uppercase(); val to = when { code.isEmpty() -> ""; ship.trim() == tr(NO_SHIP) -> "inv:"; code in d.ships -> code; else -> null }
        Sheet("تصفية السجل", { open = false }, "عرض النتائج", to != null, { open = false; set(x.with("target" to to)) }) {
            SuggestField("الشحنة", ship, { ship = it }, listOf(tr(NO_SHIP) to "") + d.ships.values.sortedByDescending { it.str("code") }.map { it.str("code") to route(it) }, error = if (to == null) "اختر من الاقتراحات" else null)
            Pick("البند", x.str("type"), listOf("" to "كل البنود") + COST_TYPES.map { it to it }, { x = x.with("type" to it) }, Modifier.fillMaxWidth())
            SuggestField("المورد", x.str("supplier"), { x = x.with("supplier" to it) }, d.suppliers.map { it to "" })
            Pick("الفترة", x.costFilter().span.name, Span.entries.map { it.name to it.label }, { x = x.with("span" to it) }, Modifier.fillMaxWidth())
        }
    }
}

private fun LazyListScope.suppliers(model: AppModel, d: Data, v: Doc, set: (Doc) -> Unit, busy: MutableState<Boolean>, nav: NavController) {
    val all = suppliersOf(d.costs); val name = v.str("sup").removePrefix("s:"); val one = if (v.str("sup").isEmpty()) null else all.firstOrNull { norm(it.name) == norm(name) }
    fun left(s: Supplier) = s.sums.filter { it.left > .004 }.associate { it.cur to it.left }
    fun title(s: Supplier) = s.name.ifEmpty { "بدون مورد" }
    if (one == null) items(all, { "s" + norm(it.name) }) { s -> val owe = left(s)
        Panel(onClick = { set(v.with("sup" to "s:${s.name}")) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(title(s), style = MaterialTheme.typography.titleSmall); Muted("${counted(s.lines.size, "بند واحد", "بندان", "بنود", "بنداً")}، الإجمالي ${dueText(s.sums.associate { it.cur to it.all })}") }; if (owe.isEmpty()) Tag("مسدّد", Tone.DONE) else Text(dueText(owe), color = LocalSignals.current.wait, style = MaterialTheme.typography.titleSmall) } } }
    else {
        item { Head(title(one), action = "كل الموردين") { set(v.with("sup" to "")) } }
        item { SupplierPanel(model, one, title(one), left(one), busy) }
        items(one.lines.sortedByDescending { it.x.str("date") }, { it.target + it.x.str("id") }) { CostCard(model, d, it, d.ships[it.target]?.let(::closed) == true, busy, nav, true) }
    }
    if (all.isEmpty()) item { Empty("لا موردون بعد", "يظهر المورد هنا عند كتابة اسمه في التكلفة") }
}
@Composable private fun SupplierPanel(model: AppModel, s: Supplier, title: String, owe: Map<String, Double>, busy: MutableState<Boolean>) {
    var ask by remember { mutableStateOf(false) }
    Panel { s.sums.forEach { Line("إجمالي التكاليف", money(it.all, it.cur)) }; Sum("غير مدفوع", if (owe.isEmpty()) "لا شيء" else dueText(owe), if (owe.isEmpty()) androidx.compose.ui.graphics.Color.Unspecified else LocalSignals.current.wait)
        if (owe.isNotEmpty()) Button({ ask = true }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تسديد الكل") } }
    if (ask) Confirm("تسديد كل المتبقي؟", "${dueText(owe)} على ${counted(s.open, "بند واحد", "بندين", "بنود", "بنداً")}، ${own(title)}. تُسجَّل دفعة بتاريخ اليوم على كل بند.", "تسديد", false, { ask = false }) {
        model.act(busy) { try { val n = model.api.settleSupplier(s.name, s.lines); model.say(if (n == 0) "كل البنود مسددة من قبل" else "سُدّد ${counted(n, "بند واحد", "بندان", "بنود", "بنداً")}") } finally { model.sync() } }
    }
}
