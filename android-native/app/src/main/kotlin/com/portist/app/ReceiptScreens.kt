package com.portist.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val METHODS = listOf("cash" to "نقداً", "transfer" to "حوالة بنكية", "cheque" to "شيك", "card" to "بطاقة", "sham" to "شام كاش")
private val KINDS = listOf("money" to "استلام مبلغ", "goods" to "استلام بضاعة", "both" to "بضاعة ومبلغ")
private fun edit(v: Double) = if (v == 0.0) "" else plain(v)
private fun Map<String, Share>.toDoc() = doc(*map { (k, s) -> k to doc("a" to s.amt, "r" to s.rate, "e" to s.eq) }.toTypedArray())
private fun Doc.toShares() = keys.associateWith { obj(it).let { x -> Share(x.str("a"), x.str("r"), x.str("e")) } }

/**
 * وصل استلام كامل بحقول الموقع كلها: مبلغ أو بضاعة أو كلاهما، ويوزَّع المبلغ على فواتير العميل بأي عملة، وتحته الوصل كما سيُطبع.
 * k: «new»، أو «cust:رقم العميل»، أو «inv:رقم الفاتورة»، أو «cargo:شحنة:حمولة»، أو «edit:رقم الوصل»، أو «copy:رقم الوصل»
 */
@Composable fun ReceiptEditScreen(model: AppModel, d: Data, u: User, k: String, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; val no = if (k.startsWith("edit:")) k.substring(5) else ""; val like = if (k.startsWith("copy:")) k.substring(5) else ""
    var old by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(EMPTY) }
    // دفعة من عميل حمولة: تُسدَّد فواتير الحمولة قبل غيرها
    val ship = if (k.startsWith("cargo:")) d.ships[k.split(':')[1]] else null; val cargo = ship?.let { h -> cargoOf(h).firstOrNull { it.str("id") == k.split(':')[2] } }
    val prior = remember(ship, cargo, d.invoices) { if (ship == null || cargo == null) emptyList() else d.ledger.ofCargo(ship, cargo).filter(d.ledger::live) }
    fun phoneOf(name: String) = d.customers.find(name)?.str("phone").orEmpty()
    // في وصل جديد «no» ما كتبه المستخدم وحده، وnext الرقم التالي الذي يظهر ما لم يكتب غيره
    var next by rememberSaveable { mutableStateOf("") }; var r by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(if (no.isNotEmpty() || like.isNotEmpty()) EMPTY else {
        val src = if (k.startsWith("inv:")) d.invoices[k.substring(4)] else null; val c = d.customers.all[k.removePrefix("cust:")]
        when { src != null -> blankReceipt(curOf(src)).with("from" to src.str("rcv"), "for" to Tongue.write("دفعة على الفاتورة ${src.str("code")}"), "amt" to edit(d.ledger.remaining(src)), "inv" to src.str("code"), "bl" to d.ships[src.str("ship")]?.str("bl").orEmpty())
            ship != null && cargo != null -> blankReceipt(prior.firstOrNull()?.let(::curOf) ?: curOf(ship)).with("from" to cargo.str("cust"), "for" to Tongue.write("دفعة عن الشحنة ${ship.str("code")}"), "bl" to ship.str("bl"))
            c != null -> blankReceipt(d.ledger.due(d.ledger.ofCustomer(c)).maxByOrNull { it.value }?.key ?: d.currencies.first()).with("from" to c.str("name"))
            else -> blankReceipt(d.currencies.first()) }.let { it.with("phone" to phoneOf(it.str("from")), "emp" to u.name) }
    }) }
    // الهاتف الذي مُلئ من دليل العملاء يتبع الاسم، وما كتبه المستخدم يبقى
    var ring by rememberSaveable { mutableStateOf(r.str("phone")) }
    fun named(x: Doc, name: String): Doc { val y = x.with("from" to name); if (x.str("phone").isNotBlank() && x.str("phone") != ring) return y; ring = phoneOf(name); return y.with("phone" to ring) }
    /** يبدأ من مسودة أو من نسخة وصل سابق */
    fun start(x: Doc) { r = x; ring = phoneOf(x.str("from")).takeIf { it == x.str("phone") }.orEmpty() }
    // التوزيع التلقائي يتبع المبلغ والعميل والعملة ما لم يكتب المستخدم توزيعه بنفسه
    var kept by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(EMPTY) }; var own by rememberSaveable { mutableStateOf(no.isNotEmpty()) }
    LaunchedEffect(like) { if (like.isNotEmpty() && r.isEmpty()) model.act(busy) { start(copyReceipt(model.api.receipt(like)).with("emp" to u.name)) } }
    LaunchedEffect(no) { if (no.isNotEmpty() && old.isEmpty()) model.act(busy) {
        val x = model.api.receipt(no).with("no" to no, "code" to no); val a = allocated(x); val e = x.docs("alApplied").associateBy { it.str("inv") }
        kept = a.mapValues { (i, v) -> Share(edit(v), e[i]?.str("rate").orEmpty(), e[i]?.str("eq").orEmpty()) }.toDoc(); old = x; r = x.with("amt" to x.str("amt").ifEmpty { edit(x.num("t")) })
    } else if (no.isEmpty() && next.isEmpty()) next = try { model.api.nextReceipt() } catch (_: ApiException) { "" } }
    if (r.isEmpty()) { Page(if (no.isEmpty()) "وصل استلام" else "تعديل الوصل ${ltr(no)}", { nav.popBackStack() }, busy = busy.value) {}; return }

    val cur = curOf(r); val type = r.str("type"); val money = type != "goods"; val void = r.bool("void"); val amt = r2(r.num("amt")); val lead = leadInvoice(r.str("inv"))
    val rows = remember(d.invoices, d.customers, r.str("from"), old, lead, prior) { if (r.str("from").isBlank()) emptyList() else d.ledger.owed(r.str("from"), old.takeIf { it.isNotEmpty() }, d.customers, lead, prior.map { it.str("code") }) }
    val shares = if (!money || void) emptyMap() else if (!own) spread(amt, cur, rows).mapValues { Share(edit(it.value)) } else kept.toShares()
    fun rate(x: Owed) = shares[x.code]?.rate?.ifEmpty { null } ?: d.currency.rate(cur, x.cur).let { if (it > 0) plain(it) else "" }
    fun full() = shares.mapValues { (c, s) -> rows.firstOrNull { it.code == c }?.let { x -> if (x.cur != cur && s.eq.isBlank()) s.copy(rate = rate(x)) else s } ?: s }
    fun share(c: String, f: (Share) -> Share) { kept = (shares + (c to f(shares[c] ?: Share()))).toDoc(); own = true }
    fun auto() { kept = EMPTY; own = false }
    fun set(f: String): (String) -> Unit = { v -> val other = f == "from" && d.customers.key(v) != d.customers.key(r.str("from")); r = if (f == "from") named(r, v) else r.with(f to v)
        if (own && (other || f == "cur" && v != cur)) { auto(); if (other) r = r.with("inv" to "") } }
    val sum = r2(shares.values.sumOf { r2(parseNum(it.amt)) }); val free = r2(amt - sum); val issue = if (!money) null else runCatching { allocation(amt, cur, full(), rows) }.exceptionOrNull()?.message
    val items = r.docs("items").ifEmpty { listOf(EMPTY) }; fun item(i: Int, x: Doc?) { r = r.with("items" to items.mapIndexedNotNull { j, o -> if (i == j) x else o }.ifEmpty { listOf(EMPTY) }) }
    // «الفاتورة المرتبطة» في الوصل: ما وُزِّع عليه المبلغ، وإلا ما كُتب فيها
    val codes = rows.map { it.code }.filter { r2(parseNum(shares[it]?.amt.orEmpty())) > .004 }.joinToString(", ").ifEmpty { r.str("inv").trim() }
    val out = r.with("no" to no.ifEmpty { r.str("no").trim().ifEmpty { next } }, "inv" to codes)
    val ready = r.str("from").isNotBlank() && r.str("date").isNotEmpty() && (!money || amt > 0 && issue == null) && (type == "money" || items.any { it.str("d").isNotBlank() })

    val draft = rememberDraft(model, if (no.isEmpty()) "الوصل لم يُحفظ بعد" else "تعديل الوصل لم يُحفظ بعد", doc("r" to if (r.str("no") == next) r.with("no" to "") else r, "kept" to kept, "own" to own), if (no.isEmpty()) "receipt" else "", r.str("from")) { start(it.obj("r")); kept = it.obj("kept"); own = it.bool("own") }; val chain = rememberChain(); val view = rememberPreview(model, out)
    FormPage(if (no.isEmpty()) "وصل استلام" else "تعديل الوصل ${ltr(no)}", { nav.popBackStack() }, "حفظ الوصل", busy.value, { model.act(busy) {
        try { val s = model.api.saveReceipt(out, if (money && !void) full().filterValues { parseNum(it.amt) > 0 } else emptyMap(), old.takeIf { it.isNotEmpty() }); draft.done()
            nav.popBackStack(); if (no.isEmpty()) { model.after = paidBy(s.no, r.str("from").trim(), if (money) money(amt, cur) else "", s.note); nav.go("receipt", s.no) } else model.say(s.note ?: "حُفظ الوصل ${ltr(s.no)}")
        } finally { model.sync() }
    } }, ready, summary = if (money && amt > 0 && !void) ({ Column { Sum("الموزَّع", money(sum, cur)); if (issue != null) Text(issue, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) else if (free > .004) Muted("${money(free, cur)} غير موزَّع، يُسجَّل رصيداً دائناً للعميل") } }) else null, draft = draft, chain = chain,
        actions = { IconButton({ view.open = 0 }, enabled = view.art != null) { Icon(Icons.Outlined.Visibility, "معاينة الوصل") } }) {
        Pick("نوع الوصل", type, KINDS, set("type"), Modifier.fillMaxWidth())
        Pair2 { if (no.isEmpty()) NextNo(r.str("no"), next, set("no"), Modifier.weight(1f)) else Field("رقم الوصل", no, {}, Modifier.weight(1f), enabled = false); DateField("التاريخ", r.str("date"), set("date"), Modifier.weight(1f)) }
        CustomerField("استلمنا من", r.str("from"), set("from"), d.customers); Field("الهاتف", r.str("phone"), set("phone"), phone = true, pass = true)
        if (money) {
            Pair2 { Field("المبلغ", r.str("amt"), set("amt"), Modifier.weight(1.4f), number = true); Pick("العملة", cur, (d.currencies + cur).distinct().map { it to it }, set("cur"), Modifier.weight(1f)) }
            Pick("طريقة الدفع", r.str("method"), METHODS, set("method"), Modifier.fillMaxWidth()); Field("رقم الشيك / الحوالة / البنك", r.str("ref"), set("ref"), pass = r.str("method") == "cash")
        }
        Field("وذلك عن", r.str("for"), set("for"))
        LinkedInvoice(d, r, codes, rows, set("inv")) { i, left -> val c = i.str("code"); auto()
            r = named(r.with("inv" to c, "amt" to edit(left), "cur" to curOf(i), "for" to r.str("for").ifBlank { Tongue.write("دفعة عن الفاتورة $c") }), r.str("from").ifBlank { i.str("rcv") }) }
        Field("رقم البوليصة أو التتبع", r.str("bl"), set("bl"))
        if (money && !void && r.str("from").isNotBlank()) {
            Head("توزيع المبلغ على الفواتير")
            if (rows.isEmpty()) Muted("لا فواتير غير مسددة لهذا العميل. يُسجَّل المبلغ كله رصيداً دائناً له.")
            else Pair2 { val b = Modifier.weight(1f).heightIn(min = 48.dp); val m = MaterialTheme.shapes.medium; OutlinedButton({ auto() }, b, own, m) { Text("توزيع تلقائي") }; OutlinedButton({ kept = EMPTY; own = true }, b, sum > 0, m) { Text("مسح التوزيع") } }
            rows.forEach { x -> key(x.code) { val s = shares[x.code]; val far = x.cur != cur; Panel {
                Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(x.code), style = MaterialTheme.typography.titleSmall); Muted("${ltr(x.date)}  الإجمالي ${money(x.total, x.cur)}"); Muted("المتبقي ${money(x.left, x.cur)}") }
                    if (!far && r2(parseNum(s?.amt.orEmpty())) < minOf(x.left, r2(free + parseNum(s?.amt.orEmpty())))) TextButton({ share(x.code) { o -> o.copy(amt = edit(minOf(x.left, r2(free + parseNum(o.amt))))) } }) { Text("كامل المتبقي") } }
                Spacer(Modifier.height(8.dp)); Field(if (far) "المبلغ من الوصل" else "المبلغ الموزَّع", s?.amt.orEmpty(), { v -> share(x.code) { it.copy(amt = v) } }, number = true, suffix = cur)
                if (far && parseNum(s?.amt.orEmpty()) > 0) {
                    Spacer(Modifier.height(10.dp)); Pair2 { Field("قيمة 1 ${own(cur)}", if (s!!.eq.isBlank()) rate(x) else "", { v -> share(x.code) { it.copy(rate = v, eq = "") } }, Modifier.weight(1f), rate = true, suffix = x.cur); Field("أو المعادل", s.eq, { v -> share(x.code) { it.copy(eq = v) } }, Modifier.weight(1f), number = true, suffix = x.cur) }
                    s!!.copy(rate = rate(x)).worth(false)?.let { v -> Muted("يُسدَّد من الفاتورة ${money(v, x.cur)}", Modifier.padding(top = 6.dp)) }
                }
            } } }
        }
        if (type != "money") {
            Head("الأصناف المستلمة", action = "إضافة صنف") { r = r.with("items" to items + EMPTY); chain.wanted = "item${items.size}" }
            items.forEachIndexed { i, x -> Panel {
                Row(verticalAlignment = Alignment.CenterVertically) { Field("الصنف", x.str("d"), { item(i, x.with("d" to it)) }, Modifier.weight(1f), name = "item$i"); if (items.size > 1) IconButton({ item(i, null) }) { Icon(Icons.Outlined.Delete, "حذف الصنف ${i + 1}") } }
                Spacer(Modifier.height(10.dp)); Pair2 { Field("العدد", x.str("q"), { item(i, x.with("q" to it)) }, Modifier.weight(1f), number = true); Field("الوزن", x.str("w"), { item(i, x.with("w" to it)) }, Modifier.weight(1f), number = true, suffix = "كغ") }
                Spacer(Modifier.height(10.dp)); Pair2 { Pick("الحالة", if (x.str("c") == "n") "n" else "", STATES, { item(i, x.with("c" to it)) }, Modifier.weight(1.2f)); Field("ملاحظة الحالة", x.str("nt"), { item(i, x.with("nt" to it)) }, Modifier.weight(1f)) }
            } }
        }
        Field("المستلم من الشركة", r.str("emp"), set("emp"), pass = true); Field("ملاحظات", r.str("notes"), set("notes"), lines = 2)
        if (u.can("rc_void")) { Toggle("وصل ملغى", void, { r = r.with("void" to it) }, "يبقى مسجلاً بختم «ملغى»، ولا يُوزَّع مبلغه على الفواتير"); if (void) Field("سبب الإلغاء", r.str("why"), set("why")) }
        SheetSize(); view.art?.let { a -> Head("معاينة الوصل"); (0 until a.count).forEach { i -> PageView(a, i) { view.open = i } } }
    }
    view.open?.let { i -> view.art?.let { a -> if (i < a.count) Zoom(a, i) { view.open = null } } }
}
private val STATES = listOf("" to "سليمة", "n" to "بها ملاحظة")

/** رقم وصل جديد: الرقم التالي ظاهر فيه، ويُعدَّل عليه أو يُكتب غيره. من يمسحه يعود إليه الرقم التالي */
@Composable private fun NextNo(value: String, next: String, set: (String) -> Unit, modifier: Modifier) { var on by remember { mutableStateOf(false) }
    Field("رقم الوصل", if (on) value else value.ifBlank { next }, set, modifier.onFocusChanged { f -> if (f.isFocused != on) { on = f.isFocused; if (on) { if (value.isBlank()) set(next) } else if (value.isBlank() || value == next) set("") } }, pass = true)
}
/** الفاتورة المرتبطة: تُسدَّد قبل غيرها، ومنها يُملأ المبلغ بالمتبقي فيها. codes: ما وُزِّع عليه المبلغ */
@Composable private fun LinkedInvoice(d: Data, r: Doc, codes: String, rows: List<Owed>, set: (String) -> Unit, fill: (Doc, Double) -> Unit) { var on by remember { mutableStateOf(false) }; val typed = r.str("inv")
    val options = remember(d.invoices, rows) { rows.map { it.code to "المتبقي ${money(it.left, it.cur)}" } + rows.map { it.code }.toSet().let { mine -> d.invoices.values.filter { d.ledger.live(it) && it.str("code") !in mine }.sortedByDescending { it.str("code") }.map { it.str("code") to own(it.str("rcv")) } } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SuggestField("الفاتورة المرتبطة", if (on) typed else codes, set, options, Modifier.onFocusChanged { f -> if (f.hasFocus != on) { on = f.hasFocus; if (on && codes != typed) set(codes) } }, eager = rows.isNotEmpty())
        val c = (if (on) typed else codes).trim(); val i = d.invoices[c]
        if (i != null) { val left = rows.firstOrNull { it.code == c }?.left ?: maxOf(0.0, d.ledger.remaining(i)); val cur = curOf(i)
            Muted("${own(i.str("rcv"))}، الإجمالي ${money(i.num("t"), cur)}، المتبقي ${money(left, cur)}")
            if (r.str("type") != "goods" && left > .004 && (r2(r.num("amt")) != r2(left) || curOf(r) != cur)) TextButton({ fill(i, left) }) { Text("تعبئة المبلغ بالمتبقي") }
        } else if (!on && c.isNotEmpty() && c.none { it in ",،+" }) Muted("الفاتورة ${ltr(c)} غير موجودة في الفواتير المحفوظة")
    }
}
/** الوصل كما سيُطبع، يتبع ما يُكتب. open: صفحة مكبَّرة على الشاشة كلها */
private class Preview { var art by mutableStateOf<Drawn?>(null); var open by mutableStateOf<Int?>(null) }
@Composable private fun rememberPreview(model: AppModel, r: Doc): Preview { val x = remember { Preview() }; val ctx = LocalContext.current; var look by remember { mutableStateOf<Look?>(null) }
    LaunchedEffect(Unit) { look = try { model.look() } catch (_: ApiException) { Look() } }
    LaunchedEffect(r, look, Ui.fullSheet) { val l = look ?: return@LaunchedEffect; if (x.art != null) delay(300); x.art = withContext(Dispatchers.Default) { drawn(ctx, receiptPaper(r, Lang(r.str("lang").ifEmpty { Ui.lang })), l) } }
    return x
}

@Composable fun ReceiptScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    var r by remember { mutableStateOf<Doc?>(null) }; val busy = remember { mutableStateOf(false) }; var why by rememberSaveable { mutableStateOf<String?>(null) }
    val load = loading(model, code, d.receipts[code]?.long("ts")) { r = model.api.receipt(code) }
    val void = r?.let { !validReceipt(it) } ?: false; val stuck = void && r?.let { allocated(it).isNotEmpty() } == true
    fun cancel(reason: String) = model.act(busy) { try { val s = model.api.voidReceipt(code, reason); model.say(s.note ?: "أُلغي الوصل ${ltr(code)}"); r = model.api.receipt(code) } finally { model.sync() } }
    Page(ltr(code), { nav.popBackStack() }, busy = busy.value, loading = load, actions = {
        if (r != null) IconButton({ nav.go("paper", "receipt", code, "-") }) { Icon(Icons.Outlined.Print, "طباعة ومشاركة") }
        if (r != null) CommentsButton(u, Record.RECEIPT, code, code, nav)
        if (r != null && u.can("rc") && (!void || u.can("rc_void"))) IconButton({ nav.go("receiptedit", "edit:$code") }) { Icon(Icons.Outlined.Edit, "تعديل الوصل") }
        if (r != null) MenuButton("خيارات الوصل", listOfNotNull(if (u.can("rc")) Triple("نسخ إلى وصل جديد", false) { nav.go("receiptedit", "copy:$code") } else null, copyLink(model, "receipt", code), if (!void && u.can("rc") && u.can("rc_void")) Triple("إلغاء الوصل", true) { why = "" } else null))
    }) { p -> r?.let { x -> val cur = curOf(x); Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        if (stuck) { Notice("الإلغاء لم يكتمل", listOf("ما زال أثر هذا الوصل على بعض الفواتير."), true); if (u.can("rc_void")) Button({ cancel(x.str("why")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("إكمال الإلغاء") } }
        DeepSum(if (moneyReceipt(x)) "المبلغ" else "نوع الوصل", if (moneyReceipt(x)) money(x.num("amt"), cur) else "استلام بضاعة", name = x.str("from"), facts = listOf("التاريخ" to ltr(x.str("date")), "الطريقة" to if (moneyReceipt(x)) METHODS.firstOrNull { it.first == x.str("method") }?.second ?: x.str("method") else ""), tag = if (void) ({ DeepTag("ملغى", true) }) else null)
        if (listOf("phone", "ref", "for", "bl", "emp", "notes", "why").any { x.str(it).isNotBlank() }) Panel { Facts("الهاتف" to ltr(x.str("phone")), "المرجع" to ltr(x.str("ref")), "البوليصة" to ltr(x.str("bl")), "المستلم من الشركة" to x.str("emp"), "عن" to x.str("for"), "ملاحظات" to x.str("notes"), "سبب الإلغاء" to x.str("why")) }
        val goods = x.docs("items").filter { it.str("d").isNotBlank() }
        if (x.str("type") != "money" && goods.isNotEmpty()) Panel { Title("الأصناف المستلمة", Modifier.padding(bottom = 6.dp)); goods.forEach { Line(it.str("d"), listOfNotNull(it.str("q").ifEmpty { null }, it.str("w").ifEmpty { null }?.let { w -> "$w كغ" }, it.str("nt").ifEmpty { if (it.str("c") == "n") "بها ملاحظة" else null }).joinToString("، ").ifEmpty { "سليمة" }) } }
        val al = x.docs("alApplied"); val free = unallocated(x)
        if (al.isNotEmpty() || free > .004) Panel(pad = 0) { Title("موزّع على الفواتير", Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp))
            al.forEach { e -> Row(Modifier.fillMaxWidth().clickable { nav.go("invoice", e.str("inv")) }.heightIn(min = 52.dp).padding(16.dp, 6.dp, 12.dp, 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Text(ltr(e.str("inv")), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Column(horizontalAlignment = Alignment.End) { Text(money(e.num("amt"), cur), style = MaterialTheme.typography.titleSmall); if (e.str("icu").isNotEmpty()) Muted("سُدّد بها ${money(e.num("cv"), e.str("icu"))}") }; Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline) } }
            if (free > .004) Column(Modifier.padding(16.dp, 0.dp)) { Line("رصيد دائن للعميل", money(free, cur)) }; Spacer(Modifier.height(8.dp)) }
    } } }
    why?.let { w -> Sheet("إلغاء الوصل ${ltr(code)}", { why = null }, "إلغاء الوصل", !busy.value, { why = null; cancel(w) }) { Muted("يُطرح مبلغه من الفواتير الموزَّع عليها ويبقى مسجلاً بختم «ملغى». لإعادته افتح «تعديل الوصل» ووزّع مبلغه من جديد."); Field("سبب الإلغاء", w, { why = it }) } }
}

// ---------- تحصيلات التسليم ----------
@Composable fun CollectionsScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var f by rememberSaveable { mutableStateOf("open") }; val busy = remember { mutableStateOf(false) }; var take by rememberSaveable { mutableStateOf("") }
    val all = remember(d.cod) { d.cod.map { (id, r) -> r.with("id" to id) }.sortedByDescending { it.long("ts") } }; val open = all.filter { cashOpen(it, d.receipts) }; val list = if (f == "open") open else all
    val held = all.filter { codHeld(it) > .004 }.groupBy(::cashHolder).mapValues { (_, l) -> l.groupBy(::curOf).mapValues { r2(it.value.sumOf(::codHeld)) } }
    fun run(done: String, b: suspend () -> String?) = model.act(busy) { try { model.say(b() ?: done) } finally { model.sync() } }
    Page("تحصيلات التسليم", { nav.popBackStack() }, busy = busy.value) { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (held.isNotEmpty()) item { DeepPanel { val s = LocalSignals.current; Text("مبالغ لم تُورَّد بعد", color = s.deepSub, style = MaterialTheme.typography.bodySmall); held.forEach { (n, m) -> Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text("في ذمة ${term(n)}", Modifier.weight(1f)); Text(dueText(m), style = MaterialTheme.typography.titleLarge) } } } }
        item { Chips(listOf(Triple("open", "للمتابعة", open.size as Int?), Triple("all", "الكل", all.size)), f) { f = it } }
        items(list, { it.str("id") }) { r -> val cur = curOf(r); val left = codHeld(r); val lost = receiptVoided(r, d.receipts); val none = lacksReceipt(r, d.receipts); Panel(foot = listOfNotNull(if (d.ships.containsKey(r.str("ship"))) Link("الشحنة ${ltr(r.str("ship"))}") { nav.go("ship", r.str("ship")) } else null, if (!none && u.can("rc", "cust", "audit")) Link("الوصل ${ltr(r.str("rc"))}") { nav.go("receipt", r.str("rc")) } else null)) {
            Row { Text(r.str("cust"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(money(r.num("amt"), cur), style = MaterialTheme.typography.titleMedium) }
            Row(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Muted("${ltr(r.str("dl"))}  ${ltr(r.str("date"))}", Modifier.weight(1f)); Tag(if (left <= .004) "وُرِّد" else if (left < r.num("amt") - .004) "بقي ${money(left, cur)}" else "لم يُورَّد", if (left > .004) Tone.WAIT else Tone.DONE) }
            Line("قبضه", cashHolder(r))
            r.docs("rems").forEach { x -> Line("توريد ${ltr(x.str("date"))}", money(x.num("net"), cur) + if (x.num("fee") > 0) "، وأجرة الناقل ${money(x.num("fee"), cur)}" + (if (x.bool("costed")) "" else " لم تُسجَّل تكلفة") else "") }
            if (none) Text(if (lost) "وصل الاستلام ملغى" else "بلا وصل استلام", Modifier.padding(vertical = 4.dp), color = LocalSignals.current.wait, style = MaterialTheme.typography.bodySmall)
            if (left > .004 && u.can("rc")) Button({ take = r.str("id") }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("استلمت المبلغ") }
            if (none && u.can("rc")) OutlinedButton({ run("أُنشئ وصل الاستلام") { model.api.receiptForCash(r.str("id")).let { it.note ?: "أُنشئ الوصل ${ltr(it.no)}" } } }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("إنشاء وصل استلام") }
            if (feeWaiting(r) && u.can("cost")) OutlinedButton({ run("سُجّلت الأجرة تكلفة على الشحنة") { model.api.chargeFees(r.str("id")); null } }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تسجيل الأجرة تكلفة") }
        } }
        if (list.isEmpty() && !d.refreshing) item { if (all.isEmpty()) Empty("لا تحصيلات بعد", "يظهر هنا كل مبلغ يُقبض عند تسليم حمولة") else Empty("لا شيء للمتابعة", "كل المبالغ وُرِّدت ولها وصولات") }
    } } }
    all.firstOrNull { it.str("id") == take }?.let { r -> val cur = curOf(r); val left = codHeld(r); val car = r.str("holder") == "car"; val rid = rememberSaveable(take) { newId("") }
        var fee by rememberSaveable(take) { mutableStateOf("") }; var net by rememberSaveable(take) { mutableStateOf(edit(left)) }; var m by rememberSaveable(take) { mutableStateOf("cash") }; var day by rememberSaveable(take) { mutableStateOf(today()) }
        val rest = r2(left - parseNum(net) - parseNum(fee)); val sum = parseNum(net) + parseNum(fee)
        Sheet("استلام من ${term(cashHolder(r))}", { take = "" }, "حفظ التوريد", sum > 0 && rest >= -.004 && !busy.value, { take = ""; run("حُفظ التوريد") { model.api.remitCash(r.str("id"), rid, parseNum(net), parseNum(fee), m, day) } }) {
            Muted("بذمته ${money(left, cur)} من ${own(r.str("cust"))}، ${ltr(r.str("dl"))}")
            if (car) Field("أجرة الناقل المخصومة", fee, { fee = it; net = edit(maxOf(0.0, r2(left - parseNum(it)))) }, number = true, suffix = cur)
            Field("المبلغ المستلم فعلياً", net, { net = it }, number = true, suffix = cur, error = if (rest < -.004) "المجموع أكبر من ${money(left, cur)}" else null)
            Pair2 { Pick("طريقة الاستلام", m, METHODS, { m = it }, Modifier.weight(1f)); DateField("التاريخ", day, { day = it }, Modifier.weight(1f)) }
            Muted(if (rest > .004) "يبقى بذمته ${money(rest, cur)}" else "يُغلق التحصيل بالكامل" + if (parseNum(fee) > 0 && u.can("cost")) "، وتُسجَّل الأجرة تكلفة على الشحنة" else "")
        }
    }
}
