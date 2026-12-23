package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

/** أرقام الشحنة، مع وصولات فواتير العملات الأخرى إن وُجدت (فرق الصرف المقبوض) */
@Composable fun rememberFin(model: AppModel, d: Data, sh: Doc, u: User): Fin {
    var rc by remember { mutableStateOf<List<Doc>>(emptyList()) }
    val foreign = remember(sh, d.invoices) { d.ledger.links(sh).values.map { it.invoice }.filter { d.ledger.live(it) && it.num("pd") > 0 && it.str("cur").ifEmpty { "$" } != sh.str("cur").ifEmpty { "$" } }.map { it.str("code") } }
    LaunchedEffect(foreign, d.invoices) { if (foreign.isNotEmpty() && u.can("cost")) model.act { rc = model.api.receiptsFor(foreign) } }
    return remember(sh, d.invoices, d.customers, d.policy, rc) { finance(sh, d.ledger, d.policy, rc) }
}
@Composable private fun signed(v: Double): Color = if (v < 0) MaterialTheme.colorScheme.error else if (v > 0) LocalSignals.current.done else Color.Unspecified
private fun policyHint(d: Data) = if (d.policy == "inv") "الإيراد يُحسب عند إصدار الفاتورة" else "الإيراد يُحسب عند قبض المبلغ"

/** ملخص مالي داخل صفحة الشحنة */
@Composable fun ShipMoney(model: AppModel, d: Data, u: User, sh: Doc, nav: NavController) {
    val code = sh.str("code"); val done = rawStage(sh) == "dn"
    if (u.can("cost")) { val t = rememberFin(model, d, sh, u).total; val cur = sh.str("cur").ifEmpty { "$" }; Panel(onClick = { nav.go("shipfin", code) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Muted("صافي الربح"); Text(money(t.net, cur), style = MaterialTheme.typography.titleLarge, color = signed(t.net)) }; Column(horizontalAlignment = Alignment.End) { Text("التكاليف", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall); Muted(money(t.cost, cur)) } } } }
    if (done && u.can("post", "cost", "bal") && !posted(sh)) { if (u.can("cost")) Spacer(Modifier.height(10.dp)); Panel(onClick = { nav.go("settle", code) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("تخليص الذمم والترحيل", style = MaterialTheme.typography.titleMedium); Muted("سُلّمت بالكامل. راجع القيم ثم ثبّتها") }; Tag("بانتظار الترحيل", Tone.WAIT) } } }
    if (posted(sh)) { if (u.can("cost")) Spacer(Modifier.height(10.dp)); Panel(onClick = { nav.go("settle", code) }) { Text(if (closed(sh)) "مُرحَّلة وقيمها المالية مثبتة" else "مُرحَّلة دون تخليص ذممها", style = MaterialTheme.typography.titleSmall); Muted("بتاريخ ${ltr(sh.str("postedAt"))}${sh.str("postedBy").let { if (it.isEmpty()) "" else "، رحّلها $it" }}") } }
}

@Composable fun ShipFinScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    val sh = d.ships[code]; val busy = remember { mutableStateOf(false) }; var rate by remember { mutableStateOf<FxInvoice?>(null) }; val lock = sh != null && closed(sh)
    Page("تكاليف ${ltr(code)}", { nav.popBackStack() }, busy = busy.value, fab = { if (sh != null && !lock && u.can("cost")) ExtendedFloatingActionButton({ Text("إضافة تكلفة") }, { Icon(Icons.Outlined.Add, "إضافة تكلفة") }, { nav.go("cost", code, "new") }) }) { p ->
        if (sh == null || !u.can("cost")) { Box(Modifier.padding(p)) { Empty("الشحنة غير موجودة", "ربما حُذفت من جهاز آخر") }; return@Page }
        val f = rememberFin(model, d, sh, u); val t = f.total; val cur = f.cur; val lines = costsOf(sh)
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Panel { Muted("صافي الربح"); Text(money(t.net, cur), style = MaterialTheme.typography.headlineMedium, color = signed(t.net)); Muted(policyHint(d)); Spacer(Modifier.height(8.dp))
                Line("المفوتر", money(t.inv, cur)); Line("المحصَّل", money(t.col, cur)); if (t.fx != 0.0) Line("فرق صرف مقبوض", money(t.fx, cur)); Line("التكاليف", money(t.cost, cur)); if (t.unpaidManual > .004) Line("غير مدفوع للموردين", money(t.unpaidManual, cur)); t.margin?.let { Line("هامش الربح", ltr("${plain(it)}%")) } } }
            if (lock) item { Muted("الشحنة مُرحَّلة: القيم مثبتة، ويبقى سداد الموردين متاحاً.") }
            item { Notice("", listOfNotNull(if (f.other.isNotEmpty()) "مبالغ بعملة ${f.other.joinToString("، ")} بلا سعر صرف، وهي غير محتسبة في الربح" else null, if (f.unbilled.isNotEmpty()) "حمولات لم تُفوتَر، تكلفتها محسوبة وإيرادها صفر: ${f.unbilled.joinToString("، ")}" else null, if (f.autoFreight) "أجرة الشحن الدولي ${money(sh.num("freight"), cur)} محسوبة من حقل أجرة الشحنة. سجّل بنداً من النوع نفسه لتعديلها" else null)) }
            if (f.fxInvoices.isNotEmpty()) { item { Head("فواتير بعملة أخرى") }; items(f.fxInvoices, { "x" + it.code }) { x -> Panel(onClick = if (lock) null else { { rate = x } }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(x.code), style = MaterialTheme.typography.titleSmall); Muted("${x.cust}  ${money(x.total, x.cur)}") }; if (x.rate > 0) Text(ltr("1 ${x.cur} = ${plain(Math.round(x.rate * 1e6) / 1e6)} $cur")) else Tag("أدخل السعر", Tone.BAD) } } } }
            item { Head("بنود التكاليف (${lines.size})") }
            items(lines, { it.str("id") }) { CostCard(model, d, CostRef(code, cur, it), lock, busy, nav) }
            if (lines.isEmpty()) item { Muted("لم تُسجَّل تكاليف بعد.") }
            if (f.per.size > 1) { item { Head("الربح لكل حمولة") }; item { Pick("توزيع التكاليف المشتركة", f.alloc, ALLOC, { v -> if (!lock && v != f.alloc) model.act(busy) { model.putShip(model.api.saveAllocation(code, v)); model.say("أُعيد توزيع التكاليف ${ALLOC.first { it.first == v }.second}") } }, Modifier.fillMaxWidth()) } }
            items(f.per, { "p" + it.cargo.str("id") }) { c -> Panel { Row { Text(c.cargo.str("cust").ifEmpty { "بلا اسم" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(money(c.net, cur), color = signed(c.net), style = MaterialTheme.typography.titleSmall) }; Line("الإيراد", money(c.rev, cur)); Line("التكلفة", money(c.cost, cur)) } }
        }
    }
    rate?.let { x -> val cur = sh!!.str("cur").ifEmpty { "$" }; val sug = d.currency.rate(x.cur, cur); var v by remember { mutableStateOf(if (x.rate > 0) plain(x.rate) else if (sug > 0) plain(sug) else "") }
        Sheet("سعر صرف ${ltr(x.code)}", { rate = null }, "حفظ السعر", parseNum(v) > 0, { rate = null; model.act(busy) { model.putShip(model.api.saveInvoiceRate(code, x.code, parseNum(v))); model.say("حُفظ سعر الصرف") } }) {
            Field("قيمة 1 ${x.cur} بعملة $cur", v, { v = it }, rate = true); if (parseNum(v) > 0) Muted("قيمة الفاتورة ${money(r2(x.total * parseNum(v)), cur)}"); if (sug > 0) Muted("المقترح من جدول العملات ${ltr(plain(sug))}")
        } }
}

@Composable fun CostCard(model: AppModel, d: Data, c: CostRef, lock: Boolean, busy: MutableState<Boolean>, nav: NavController, showTarget: Boolean = false) {
    val x = c.x; val id = x.str("id"); val cur = x.str("cur").ifEmpty { c.base }; val left = costLeft(x); val paid = costPaid(x); var ask by remember { mutableStateOf("") }; val conv = costIn(x, c.base)
    fun run(done: String, b: suspend () -> Doc?) = model.act(busy) { try { b()?.let(model::putShip) } catch (e: NetworkException) { model.sync(); throw e }; if (c.invoice) model.sync(); model.say(done) }
    val to = if (x.str("cid").isEmpty()) null else d.ships[c.target]?.let { s -> cargoOf(s).firstOrNull { it.str("id") == x.str("cid") }?.str("cust") }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(x.str("type"), style = MaterialTheme.typography.titleSmall); listOf(if (showTarget) ltr(c.code) else "", x.str("desc"), x.str("sup"), to?.let { "على $it" }.orEmpty()).filter { it.isNotEmpty() }.joinToString("، ").let { if (it.isNotEmpty()) Muted(it) } }
            Text(money(x.num("amt"), cur), style = MaterialTheme.typography.titleSmall)
            MenuButton("خيارات التكلفة", listOfNotNull(if (left > .004) Triple("تسجيل دفعة", false) { ask = "pay" } else null, if (paid > 0) Triple("إلغاء التسديد", false) { ask = "unpay" } else null, if (!lock) Triple("تعديل", false) { nav.go("cost", c.target, id) } else null, if (!lock) Triple("حذف", true) { ask = "del" } else null))
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f)) { if (x.num("amt") > 0) Tag(if (left <= .004) "مدفوعة" else if (paid > 0) "المتبقي ${money(left, cur)}" else "غير مدفوعة", if (left <= .004) Tone.DONE else Tone.WAIT) }; if (cur != c.base) Muted(if (conv == null) "بلا سعر صرف" else "تعادل ${money(conv, c.base)}") else Muted(ltr(x.str("date"))) }
        x.docs("pays").forEach { Muted("دفعة ${ltr(it.str("date"))}: ${money(it.num("amt"), cur)}${it.str("note").let { n -> if (n.isEmpty()) "" else "، $n" }}", Modifier.padding(top = 4.dp)) }
    }
    if (ask == "del") Confirm("حذف التكلفة؟", "${x.str("type")} بمبلغ ${money(x.num("amt"), cur)}." + if (paid > 0) " وتُحذف معها دفعاتها المسجلة." else "", "حذف", true, { ask = "" }) { run("حُذفت التكلفة") { model.api.deleteCost(c.target, id) } }
    if (ask == "unpay") Confirm("إلغاء التسديد؟", "تُحذف كل الدفعات المسجلة على هذا البند ويعود غير مدفوع.", "إلغاء التسديد", true, { ask = "" }) { run("أُلغي التسديد") { model.api.unpayCost(c.target, id) } }
    if (ask == "pay") {
        var amt by rememberSaveable { mutableStateOf(plain(left)) }; var date by rememberSaveable { mutableStateOf(today()) }; var note by rememberSaveable { mutableStateOf("") }; val v = parseNum(amt)
        Sheet("دفعة ${if (x.str("sup").isEmpty()) "للمورد" else "إلى ${x.str("sup")}"}", { ask = "" }, "حفظ الدفعة", v > 0 && v <= left + .004, { ask = ""; run("سُجّلت الدفعة") { model.api.payCost(c.target, id, v, date.ifEmpty { today() }, note) } }) {
            Muted("المتبقي ${money(left, cur)}")
            Field("المبلغ", amt, { amt = it }, number = true, suffix = cur, error = if (v > left + .004) "أكبر من المتبقي" else null); DateField("التاريخ", date, { date = it }); Field("ملاحظة", note, { note = it })
        }
    }
}

/** target فارغ ("any"): يختار المستخدم الشحنة أو الفاتورة داخل النموذج */
@Composable fun CostEditScreen(model: AppModel, d: Data, target0: String, id: String, back: () -> Unit) {
    val old = rememberSaveable(saver = DocSaver) { d.costs.firstOrNull { it.target == target0 && it.x.str("id") == id }?.x ?: EMPTY }; val busy = remember { mutableStateOf(false) }
    val links = remember(d.ships, d.invoices) { d.ships.values.flatMap { d.ledger.links(it).keys }.toSet() }
    val targets = remember(d.ships, d.invoices) { d.ships.values.filter { !closed(it) }.sortedByDescending { it.str("code") }.map { it.str("code") to cargoOf(it).map { c -> c.str("cust") }.distinct().joinToString("، ") } + d.invoices.values.filter { d.ledger.live(it) && it.str("note").isEmpty() && it.str("code") !in links }.sortedByDescending { it.str("code") }.map { it.str("code") to it.str("rcv") } }
    var pick by rememberSaveable { mutableStateOf("") }; val code = pick.trim().uppercase(); val target = if (target0 != "any") target0 else if (code in d.ships) code else if (targets.any { it.first == code }) "inv:$code" else ""
    val sh = d.ships[target]; val base = (sh ?: d.invoices[target.removePrefix("inv:")])?.str("cur").orEmpty().ifEmpty { "$" }
    var x by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(if (old.isEmpty()) doc("nid" to newId("k"), "type" to "", "amt" to "", "cur" to "", "date" to today(), "cid" to "") else old) }; val was = old.bool("pd"); var paid by rememberSaveable { mutableStateOf(was) }; var payDate by rememberSaveable { mutableStateOf(old.str("pdDate").ifEmpty { today() }) }
    val cur = x.str("cur").ifEmpty { base }; val foreign = cur != base; val sug = if (foreign) d.currency.rate(cur, base) else 0.0
    fun set(k: String): (String) -> Unit = { x = x.with(k to it) }
    val v = x.with("cur" to cur); val conv = costIn(v, base)
    FormPage(if (old.isEmpty()) "تكلفة جديدة" else "تعديل التكلفة", back, "حفظ التكلفة", busy.value, {
        model.act(busy) { model.api.saveCost(target, v, base, if (paid) true else if (was) false else null, payDate.ifEmpty { today() })?.let(model::putShip); if (target.startsWith("inv:")) model.sync(); model.say("حُفظت التكلفة"); back() }
    }, target.isNotEmpty() && x.num("amt") > 0 && conv != null && x.str("type").isNotEmpty()) {
        if (target0 == "any") SuggestField("الشحنة أو الفاتورة", pick, { pick = it }, targets, error = if (pick.isNotBlank() && target.isEmpty()) "اختر من الاقتراحات. الفاتورة المرتبطة بشحنة تُسجَّل تكلفتها على شحنتها" else null)
        Pick("النوع", x.str("type"), (COST_TYPES + x.str("type")).filter { it.isNotEmpty() }.distinct().map { it to it }, set("type"), Modifier.fillMaxWidth())
        if (sh != null && x.str("type") == COST_TYPES[0] && sh.num("freight") > 0 && costsOf(sh).none { it.str("type") == COST_TYPES[0] }) Notice("", listOf("هذا البند يحل محل أجرة الشحنة ${money(sh.num("freight"), base)} المحسوبة تلقائياً في التكاليف. اكتب الأجرة كاملة"))
        Pair2 { Field("المبلغ", x.str("amt"), set("amt"), Modifier.weight(1.4f), number = true); Pick("العملة", cur, (d.currencies + base + cur).distinct().map { it to it }, { c -> x = x.with("cur" to c, "eq" to "", "fx" to d.currency.rate(c, base).let { if (c != base && it > 0) plain(it) else "" }) }, Modifier.weight(1f)) }
        if (foreign) { Pair2 { Field("قيمة 1 $cur بعملة $base", x.str("fx"), { x = x.with("fx" to it, "eq" to "") }, Modifier.weight(1f), rate = true); Field("أو المعادل", x.str("eq"), { x = x.with("eq" to it) }, Modifier.weight(1f), number = true, suffix = base) }; Muted(if (conv != null && x.num("amt") > 0) "يعادل ${money(conv, base)}" else if (sug > 0) "المقترح ${ltr(plain(sug))}" else "اكتب السعر أو المبلغ المعادل") }
        SuggestField("المورد", x.str("sup"), set("sup"), d.suppliers.map { it to "" }); Field("الوصف", x.str("desc"), set("desc")); DateField("التاريخ", x.str("date"), set("date"))
        if (sh != null) { Pick("على من", x.str("cid"), listOf("" to "مشتركة بين كل الحمولات") + cargoOf(sh).map { it.str("id") to "${it.str("cust")}  ${it.str("goods")}" }, set("cid"), Modifier.fillMaxWidth()) }
        Panel {
            Toggle("مدفوعة بالكامل", paid, { paid = it }); if (paid && !was) DateField("تاريخ الدفع", payDate, { payDate = it }); if (!paid && !was && costPaid(old) > 0) Muted("مدفوع منها ${money(costPaid(old), cur)}، ويبقى كما هو")
            if (sh != null) { Toggle("مدفوعة نيابة عن العميل", x.bool("rb"), { x = x.with("rb" to it) }, "يُفصل إيرادها عن إيراد الخدمات عند حساب الهامش"); if (x.bool("rb")) Field("المبلغ المفوتر للعميل", x.str("rba"), set("rba"), number = true, suffix = cur) }
        }
    }
}

@Composable fun SettleScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    val sh = d.ships[code]; val busy = remember { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    if (sh == null) { Page("تخليص الذمم", { nav.popBackStack() }) { p -> Box(Modifier.padding(p)) { Empty("الشحنة غير موجودة", "ربما حُذفت من جهاز آخر") } }; return }
    val f = rememberFin(model, d, sh, u); val s = remember(f, sh, d.cod) { settlement(sh, d.ledger, f, u, d.cod.values) }; val t = f.total; val cur = f.cur; val done = rawStage(sh) == "dn"; val on = posted(sh)
    val canPost = done && !on && u.can("post"); val canOpen = on && if (done) u.admin else u.can("post")
    Page("تخليص ${ltr(code)}", { nav.popBackStack() }, busy = busy.value, bottom = { if (canPost || canOpen) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp)) {
        if (canPost) Button({ ask = "post" }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy.value && s.block.isEmpty(), shape = MaterialTheme.shapes.medium) { Text("تثبيت القيم وترحيل الشحنة") }
        else OutlinedButton({ ask = "open" }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text(if (done) "إعادة فتح الشحنة" else "إلغاء الترحيل") } } } }) { p ->
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Panel {
                if (on) { Text(if (closed(sh)) "القيم المالية مثبتة" else "مُرحَّلة دون تخليص ذممها", style = MaterialTheme.typography.titleMedium); Muted("بتاريخ ${ltr(sh.str("postedAt"))}، ${sh.str("postedBy")}"); Spacer(Modifier.height(6.dp)) }
                Line("أجرة الشحن", money(sh.num("freight"), cur)); if (u.can("bal")) { Line("المفوتر", money(t.inv, cur)); Line("المحصَّل", money(t.col, cur)); Line("المتبقي على العملاء", money(t.out, cur)) }
                if (u.can("cost")) { Line("التكاليف", money(t.cost, cur)); Line("غير مدفوع للموردين", money(t.unpaidManual, cur)); Sum("صافي الربح", money(t.net, cur), signed(t.net)) }
            } }
            if (!on) item { Notice("يجب معالجته قبل الترحيل", s.block, true) }
            item { Notice(if (on) "ما بقي للتحصيل أو السداد" else "للمراجعة، ولا يمنع الترحيل", s.warn) }
            if (!on && done && s.block.isEmpty() && s.warn.isEmpty()) item { Panel { Text("لا معلّقات. القيم جاهزة للتثبيت", color = LocalSignals.current.done) } }
            val inv = d.ledger.links(sh).values.map { it.invoice }; if (inv.isNotEmpty() && u.can("bal", "inv")) { item { Head("الفواتير") }; items(inv, { it.str("code") }) { InvoiceCard(it, d.ledger) { nav.go("invoice", it.str("code")) } } }
            if (!done) item { Muted("تُرحَّل الشحنة بعد تسليمها بالكامل.") } else if (!on && !u.can("post")) item { Muted("الترحيل يحتاج صلاحية الترحيل.") }
        }
    }
    if (ask == "post") Confirm("ترحيل ${ltr(code)}؟", "تُثبَّت الفواتير والتكاليف وأجرة الشحن فلا تُعدَّل بعدها. يبقى تحصيل الدفعات وسداد الموردين متاحاً، ولا يعيد فتحها إلا المدير.", "ترحيل", false, { ask = "" }) { model.act(busy) { model.putShip(model.api.postShipment(code)); model.say("رُحّلت الشحنة ${ltr(code)}"); model.sync() } }
    if (ask == "open") Confirm(if (done) "إعادة فتح الشحنة؟" else "إلغاء الترحيل؟", "تعود الفواتير والتكاليف قابلة للتعديل، ويُسجَّل أنك من فتحها.", if (done) "إعادة فتح" else "إلغاء الترحيل", true, { ask = "" }) { model.act(busy) { model.putShip(model.api.reopenShipment(code)); model.say("أصبحت الشحنة قابلة للتعديل"); model.sync() } }
}

private data class ShipNet(val sh: Doc, val f: Fin)
/** مركز التكاليف: أرباح الشحنات، والبنود غير المدفوعة، والموردون */
fun LazyListScope.costsTab(model: AppModel, d: Data, view: String, setView: (String) -> Unit, sup: String, setSup: (String) -> Unit, busy: MutableState<Boolean>, nav: NavController, fins: List<Pair<Doc, Fin>>) {
    val open = d.costs.filter { costLeft(it.x) > .004 }
    fun sums(l: List<CostRef>, f: (Doc) -> Double): Map<String, Double> { val m = LinkedHashMap<String, Double>(); l.forEach { c -> val v = f(c.x); if (v > .004) m.merge(c.x.str("cur").ifEmpty { c.base }, v) { a, b -> r2(a + b) } }; return m }
    item { Chips(listOf(Triple("net", "الأرباح", null as Int?), Triple("open", "غير مدفوعة", open.size), Triple("sup", "الموردون", d.suppliers.size)), view, setView) }
    when (view) {
        "net" -> {
            fins.groupBy { it.second.cur }.forEach { (cur, l) -> item { Panel { Muted("صافي ربح ${counted(l.size, "شحنة واحدة", "شحنتين", "شحنات", "شحنة")} بعملة $cur"); r2(l.sumOf { it.second.total.net }).let { Text(money(it, cur), style = MaterialTheme.typography.headlineSmall, color = signed(it)) }; Line("الإيراد", money(l.sumOf { it.second.total.rev }, cur)); Line("التكاليف", money(l.sumOf { it.second.total.cost }, cur)); Muted(policyHint(d)) } } }
            items(fins, { "n" + it.first.str("code") }) { (sh, f) -> val t = f.total; Panel(onClick = { nav.go("shipfin", sh.str("code")) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(sh.str("code")), style = MaterialTheme.typography.titleMedium); Muted("الإيراد ${money(t.rev, f.cur)}، التكلفة ${money(t.cost, f.cur)}") }; Column(horizontalAlignment = Alignment.End) { Text(money(t.net, f.cur), color = signed(t.net), style = MaterialTheme.typography.titleSmall); if (f.other.isNotEmpty()) Tag("ناقص سعر صرف", Tone.WAIT) } } } }
            d.costs.filter { it.invoice }.groupBy { it.code }.forEach { (code, l) -> item(key = "i$code") { val i = d.invoices[code] ?: EMPTY; val cur = l[0].base; val cost = l.sumOf { costIn(it.x, cur) ?: 0.0 }; val rev = if (d.policy == "inv") maxOf(0.0, i.num("t")) else minOf(maxOf(0.0, i.num("pd")), maxOf(0.0, i.num("t"))); val net = r2(rev - cost)
                Panel(onClick = { nav.go("invoice", code) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(code), style = MaterialTheme.typography.titleMedium); Muted("فاتورة بلا شحنة، ${i.str("rcv")}") }; Text(money(net, cur), color = signed(net), style = MaterialTheme.typography.titleSmall) } } } }
            if (fins.isEmpty() && d.costs.isEmpty()) item { Empty("لا إيرادات ولا تكاليف بعد", "أضف تكلفة لتظهر أرباح الشحنات هنا") }
        }
        "open" -> { item { Panel { Muted("المستحق للموردين"); Text(sums(open, ::costLeft).let { if (it.isEmpty()) "لا شيء" else dueText(it) }, style = MaterialTheme.typography.headlineSmall) } }; items(open.sortedBy { it.x.str("date") }, { it.target + it.x.str("id") }) { CostCard(model, d, it, d.ships[it.target]?.let(::closed) == true, busy, nav, true) } }
        else -> {
            if (sup.isEmpty()) items(d.suppliers.sorted(), { "s$it" }) { n -> val l = d.costs.filter { norm(it.x.str("sup")) == norm(n) }; val owe = sums(l, ::costLeft); Panel(onClick = { setSup(n) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(n, style = MaterialTheme.typography.titleSmall); Muted("${counted(l.size, "بند واحد", "بندان", "بنود", "بنداً")}، الإجمالي ${dueText(sums(l) { it.num("amt") })}") }; if (owe.isEmpty()) Tag("مسدّد", Tone.DONE) else Text(dueText(owe), color = LocalSignals.current.wait, style = MaterialTheme.typography.titleSmall) } } }
            else { item { Head(sup, action = "كل الموردين") { setSup("") } }; items(d.costs.filter { norm(it.x.str("sup")) == norm(sup) }.sortedByDescending { it.x.str("date") }, { it.target + it.x.str("id") }) { CostCard(model, d, it, d.ships[it.target]?.let(::closed) == true, busy, nav, true) } }
            if (d.suppliers.isEmpty()) item { Empty("لا موردون بعد", "يظهر المورد هنا عند كتابة اسمه في التكلفة") }
        }
    }
}
