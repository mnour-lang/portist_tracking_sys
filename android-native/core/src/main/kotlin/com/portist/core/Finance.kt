package com.portist.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/* التكاليف والربحية وتخليص الذمم كما في الموقع (src/js/60-costs-currency.js و b0-costs-center.js و e1-settle.js) */

val COST_TYPES = listOf("أجرة الشحن الدولي", "تخليص جمركي", "رسوم ميناء وأرضيات", "نقل داخلي", "تخزين", "عمولة وكيل", "رسوم وضرائب", "أخرى")
val ALLOC = listOf("cbm" to "حسب الحجم", "pk" to "حسب عدد الطرود", "eq" to "بالتساوي", "rev" to "حسب الإيراد")
val POLICIES = listOf("cash" to "عند قبض المبلغ", "inv" to "عند إصدار الفاتورة")

// ---------- العملات ----------
private fun cur(o: Int, tok: String, iso: String, ar: String, en: String, tr: String, rate: String = "0") = tok to doc("id" to tok, "tok" to tok, "iso" to iso, "ar" to ar, "en" to en, "tr" to tr, "rate" to rate, "on" to 1, "o" to o)
val DEFAULT_CURRENCIES: Map<String, Doc> = linkedMapOf(
    cur(0, "$", "USD", "دولار أمريكي", "US Dollar", "ABD Doları", "1"), cur(1, "€", "EUR", "يورو", "Euro", "Euro"), cur(2, "₺", "TRY", "ليرة تركية", "Turkish Lira", "Türk Lirası"), cur(3, "£", "GBP", "جنيه إسترليني", "Pound Sterling", "İngiliz Sterlini"), cur(4, "د.إ", "AED", "درهم إماراتي", "UAE Dirham", "BAE Dirhemi"),
    cur(5, "ر.س", "SAR", "ريال سعودي", "Saudi Riyal", "Suudi Riyali"), cur(6, "ل.س", "SYP", "ليرة سورية", "Syrian Pound", "Suriye Lirası"), cur(7, "ج.م", "EGP", "جنيه مصري", "Egyptian Pound", "Mısır Lirası"), cur(8, "د.أ", "JOD", "دينار أردني", "Jordanian Dinar", "Ürdün Dinarı"), cur(9, "¥", "CNY", "يوان صيني", "Chinese Yuan", "Çin Yuanı"))

class Currencies(saved: Map<String, Doc>) {
    /** جدول الموقع فارغ حتى أول تعديل عليه، فتُستخدم القائمة القياسية */
    val stored = saved.isNotEmpty()
    val all: Map<String, Doc> = if (stored) saved else DEFAULT_CURRENCIES
    val list: List<Doc> = all.values.sortedBy { it.num("o") }
    val active: List<String> = list.filter { it.str("on") != "0" }.map { it.str("tok") }.ifEmpty { listOf("$") }
    /** قيمة وحدة من a بعملة b، أو صفر إن لم يُعرف السعر */
    fun rate(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val x = all[a]?.num("rate") ?: 0.0; val y = all[b]?.num("rate") ?: 0.0
        return if (x > 0 && y > 0) BigDecimal(x / y).round(MathContext(10, RoundingMode.HALF_UP)).toDouble() else 0.0
    }
}

// ---------- بنود التكاليف ----------
fun costPaid(x: Doc): Double { val a = x.num("amt"); val p = x.docs("pays"); return if (p.isNotEmpty()) minOf(a, r2(p.sumOf { it.num("amt") })) else if (x.bool("pd")) a else 0.0 }
fun costLeft(x: Doc): Double = maxOf(0.0, r2(x.num("amt") - costPaid(x)))
fun costSync(x: Doc): Doc {
    val done = x.num("amt") > 0 && costLeft(x) <= .004; val last = x.docs("pays").sortedBy { it.str("date") }.lastOrNull()
    return x.with("pd" to done, "pdDate" to if (!done) "" else last?.str("date") ?: x.str("pdDate"))
}
fun costSettle(x: Doc, date: String): Doc = if (costLeft(x) <= .004) costSync(x) else costPay(x, costLeft(x), date, "")
fun costUnsettle(x: Doc): Doc = costSync(x.with("pd" to false, "pays" to emptyList<Doc>()))
fun costPay(x: Doc, amount: Double, date: String, note: String): Doc = costSync(x.with("pays" to x.docs("pays") + doc("id" to newId("k"), "date" to date, "amt" to plain(r2(amount))).let { if (note.isBlank()) it else it.with("note" to note.trim()) }))
/** قيمة البند بعملة الشحنة، أو null إن كان بعملة أخرى بلا سعر */
fun costIn(x: Doc, base: String): Double? {
    val a = x.num("amt"); val cu = x.str("cur").ifEmpty { base }; if (cu == base) return a
    val ev = x.num("eq"); return if (ev > 0) ev else if (x.num("fx") > 0) r2(a * x.num("fx")) else null
}
/** البنود القديمة بلا معرّف تأخذ معرّفاً ثابتاً من ترتيبها */
fun costsOf(sh: Doc): List<Doc> = sh.docs("costs").mapIndexed { i, x -> if (x.str("id").isEmpty()) x.with("id" to "${sh.str("code")}~$i") else x }

fun freightShares(sh: Doc): List<Double> { val c = cargoOf(sh); val all = c.sumOf { it.num("cbm") }; val fr = sh.num("freight"); return c.map { if (it.str("sm").isNotBlank()) it.num("sm") else if (all != 0.0) fr * it.num("cbm") / all else 0.0 } }

/** توزيع مبلغ على أوزان دون فقد قرش: الباقي لأكبر الكسور */
fun distribute(total: Double, w: List<Double>): List<Double> {
    val ws = if (w.sum() > 0) w else w.map { 1.0 }; val t = ws.sum(); val c = Math.round(total * 100)
    val raw = ws.map { c * it / t }; val fl = raw.map { Math.floor(it).toLong() }.toMutableList(); var left = c - fl.sum()
    for (i in raw.indices.sortedWith(compareByDescending<Int> { raw[it] - fl[it] }.thenBy { it })) if (left > 0) { fl[i]++; left-- }
    return fl.map { it / 100.0 }
}

data class FinSetup(val alloc: String, val rates: Doc, val equals: Doc)
fun finSetup(sh: Doc): FinSetup {
    val f = sh.obj("fin")
    fun o(k: String) = f[k] as? Doc ?: sh.obj(k)
    return FinSetup(f.str("alloc").ifEmpty { sh.str("alloc").ifEmpty { "cbm" } }, o("fxi"), o("fxe"))
}

// ---------- ربحية الشحنة ----------
class CargoFin(val cargo: Doc, val billed: Boolean, val inv: Double, val col: Double, val rev: Double, val fx: Double) {
    var direct = 0.0; var shared = 0.0; var pt = 0.0; var cost = 0.0; var net = 0.0; var ptR = 0.0; var svc = 0.0; var margin: Double? = null
}
/** x: البند كما سُجّل؛ orig وrate لبند بعملة أخرى حُوّل إلى عملة الشحنة */
data class CostLine(val type: String, val amt: Double, val cur: String, val cid: String, val rba: Double, val paidShare: Double, val missing: Boolean, val auto: Boolean, val x: Doc = EMPTY, val orig: Double = 0.0, val rate: Double = 0.0) { var load = Load.OUT; var to = "" }
/** على من يُحمَّل البند: حمولة بعينها، أو كل الحمولات، أو خارج الحساب */
enum class Load { DIRECT, SHARED, OUT }
data class FxInvoice(val code: String, val cust: String, val cur: String, val total: Double, val rate: Double, val byAmount: Boolean)
data class FinTotals(val rev: Double, val inv: Double, val col: Double, val direct: Double, val shared: Double, val pt: Double, val ptR: Double, val svc: Double, val fx: Double, val cost: Double, val net: Double, val margin: Double?, val paid: Double, val unpaid: Double, val unpaidManual: Double, val out: Double, val expected: Double, val cashNow: Double)
/** revBy وcostBy: ما بقي بعملة أخرى دون سعر صرف؛ guess: فرق الصرف مقدَّر من جدول العملات */
class Fin(val cur: String, val alloc: String, val cash: Boolean, val per: List<CargoFin>, val total: FinTotals, val lines: List<CostLine>, val other: List<String>, val fxInvoices: List<FxInvoice>, val autoFreight: Boolean, val revBy: Map<String, Double>, val costBy: Map<String, Double>, val guess: Boolean) { val unbilled get() = per.filter { !it.billed }.map { it.cargo.str("cust").ifEmpty { "—" } } }

private fun margin(net: Double, svc: Double) = if (svc > 0) Math.round(net / svc * 1000) / 10.0 else null

/** receipts: الوصولات الكاملة لفواتير العملات الأخرى فقط، لحساب فرق الصرف المقبوض */
fun finance(sh: Doc, ledger: Ledger, policy: String, receipts: Collection<Doc> = emptyList()): Fin {
    val cash = policy != "inv"; val cur = sh.str("cur").ifEmpty { "$" }; val cons = cargoOf(sh); val setup = finSetup(sh)
    data class V(val cu: String, val t: Double, val pd: Double, val rate: Double, val foreign: Boolean)
    val fxInv = ArrayList<FxInvoice>()
    fun convert(code: String, d: Doc): V {
        val cu = d.str("cur").ifEmpty { "$" }; val note = d.str("note") == "cr" || d.str("note") == "db"
        val t = if (note) d.num("t") else maxOf(d.num("t"), 0.0); val pd = if (note) 0.0 else minOf(maxOf(d.num("pd"), 0.0), t)
        if (cu == cur) return V(cu, t, pd, 1.0, false)
        val ev = setup.equals.num(code); val r = if (ev > 0 && t > 0) ev / t else setup.rates.num(code)
        fxInv += FxInvoice(code, d.str("rcv"), cu, t, r, ev > 0)
        return if (r > 0) V(cur, if (ev > 0) r2(ev) else r2(t * r), r2(pd * r), r, true) else V(cu, t, pd, 0.0, true)
    }
    val own = List(cons.size) { ArrayList<Pair<String, Double>>() }; val vals = LinkedHashMap<String, V>()
    for ((code, l) in ledger.links(sh)) if (ledger.live(l.invoice)) { vals[code] = convert(code, l.invoice); l.to.forEach { (i, w) -> own[i] += code to w } }
    val settled = HashMap<String, Pair<Double, Double>>(); val guessed = HashSet<String>()
    for (r in receipts) if (!r.bool("void") && r.str("st") != "void") for (e in r.docs("alApplied")) if (e.str("sv").isNotEmpty() && e.str("scu") == cur) {
        val o = settled[e.str("inv")] ?: (0.0 to 0.0); settled[e.str("inv")] = r2(o.first + e.num("sv")) to r2(o.second + if (e.str("cv").isNotEmpty()) e.num("cv") else e.num("amt")); if (e.bool("est")) guessed += e.str("inv")
    }
    fun gain(code: String): Double { val v = vals.getValue(code); val s = settled[code]; return if (v.foreign && v.cu == cur && s != null) r2(s.first - s.second * v.rate) else 0.0 }
    val other = LinkedHashSet<String>()
    val per = cons.mapIndexed { i, c ->
        var inv = 0.0; var col = 0.0; var fx = 0.0
        for ((code, w) in own[i]) { val v = vals.getValue(code); if (v.cu != cur) { other += v.cu; continue }; inv += v.t * w; col += v.pd * w; fx += gain(code) * w }
        CargoFin(c, own[i].isNotEmpty(), r2(inv), r2(col), if (cash) r2(col) else r2(inv), r2(fx))
    }
    val lines = ArrayList<CostLine>()
    for (x in sh.docs("costs")) {
        val a = x.num("amt"); if (a == 0.0) continue
        val cu = x.str("cur").ifEmpty { cur }; val rb = if (!x.bool("rb")) 0.0 else if (x.str("rba").isEmpty()) a else x.num("rba"); val share = minOf(1.0, costPaid(x) / a)
        val v = costIn(x, cur)?.let { if (cu == cur) it else r2(it) }
        lines += if (v == null) CostLine(x.str("type"), a, cu, x.str("cid"), 0.0, share, true, false, x) else if (cu == cur) CostLine(x.str("type"), v, cur, x.str("cid"), rb, share, false, false, x)
            else CostLine(x.str("type"), v, cur, x.str("cid"), r2(rb * v / a), share, false, false, x, a, Math.round((if (x.num("eq") > 0) x.num("eq") / a else x.num("fx")) * 1e6) / 1e6)
    }
    val auto = lines.none { it.type == COST_TYPES[0] } && sh.num("freight") != 0.0
    if (auto) lines += CostLine(COST_TYPES[0], sh.num("freight"), cur, "", 0.0, 0.0, false, true)
    val wt = per.map { when (setup.alloc) { "pk" -> it.cargo.num("pk"); "eq" -> 1.0; "rev" -> it.rev; else -> it.cargo.num("cbm") } }; val ws = if (wt.sum() != 0.0) wt else wt.map { 1.0 }
    for (x in lines) {
        if (x.cur != cur || cons.isEmpty()) continue
        if (x.auto) { x.load = Load.DIRECT; freightShares(sh).forEachIndexed { i, v -> per[i].direct += v }; continue }
        val to = if (x.cid.isEmpty()) -1 else per.indexOfFirst { it.cargo.str("id") == x.cid }
        if (to >= 0) { x.load = Load.DIRECT; x.to = per[to].cargo.str("cust"); per[to].direct += x.amt; per[to].pt += x.rba }
        else { x.load = Load.SHARED; val p = distribute(x.amt, ws); val r = if (x.rba != 0.0) distribute(x.rba, ws) else null; per.forEachIndexed { i, c -> c.shared += p[i]; if (r != null) c.pt += r[i] } }
    }
    for (p in per) {
        p.direct = r2(p.direct); p.shared = r2(p.shared); p.cost = r2(p.direct + p.shared); p.pt = r2(p.pt); p.net = r2(p.rev + p.fx - p.cost)
        p.ptR = r2(if (cash) (if (p.inv > 0) minOf(p.pt * minOf(1.0, p.col / p.inv), p.rev) else 0.0) else minOf(p.pt, p.rev)); p.svc = r2(p.rev - p.ptR); p.margin = margin(p.net, p.svc)
    }
    fun sum(f: (CargoFin) -> Double) = r2(per.sumOf(f))
    val rev = sum { it.rev }; val inv = sum { it.inv }; val col = sum { it.col }; val direct = sum { it.direct }; val shared = sum { it.shared }; val fx = sum { it.fx }; val svc = sum { it.svc }; val cost = r2(direct + shared); val net = r2(rev + fx - cost)
    val mine = lines.filter { it.cur == cur }; fun paid(x: CostLine) = r2(x.amt * x.paidShare)
    lines.filter { it.cur != cur }.forEach { other += it.cur }
    val revBy = LinkedHashMap<String, Double>(); vals.values.forEach { v -> revBy.merge(v.cu, if (cash) v.pd else v.t) { a, b -> r2(a + b) } }
    val costBy = LinkedHashMap<String, Double>(); lines.forEach { x -> costBy.merge(x.cur, x.amt) { a, b -> r2(a + b) } }
    val guess = vals.keys.any { it in guessed && gain(it) != 0.0 }
    return Fin(cur, setup.alloc, cash, per, FinTotals(rev, inv, col, direct, shared, sum { it.pt }, sum { it.ptR }, svc, fx, cost, net, margin(net, svc), r2(mine.sumOf(::paid)), r2(mine.sumOf { it.amt - paid(it) }), r2(mine.filter { !it.auto }.sumOf { it.amt - paid(it) }), r2(inv - col), sum { r2(it.inv - it.cost) }, r2(col + fx - r2(mine.sumOf(::paid)))), lines, other.toList(), fxInv, auto, revBy, costBy, guess)
}

// ---------- تخليص الذمم ----------
fun closed(sh: Doc) = posted(sh) && sh["fc"] is Doc
class Settlement(val fin: Fin, val block: List<String>, val warn: List<String>)
/** ما بقي أمانة عند من قبض المبلغ ولم يورّده */
fun codHeld(r: Doc) = r2(r.num("amt") - r.docs("rems").sumOf { it.num("net") + it.num("fee") })

fun settlement(sh: Doc, ledger: Ledger, fin: Fin, u: User, cod: Collection<Doc>): Settlement {
    val block = ArrayList<String>(); val warn = ArrayList<String>(); val links = ledger.links(sh); val cur = fin.cur
    fun sums(m: Map<String, Double>) = m.entries.joinToString("، ") { money(it.value, it.key) }
    links.values.filter { ledger.status(it.invoice) == InvStatus.DRAFT }.let { l -> if (l.isNotEmpty()) block += "فواتير مسودة. أصدرها أو احذفها: " + l.joinToString("، ") { ltr(it.invoice.str("code")) } }
    if (fin.lines.any { it.missing }) block += "تكلفة بعملة أخرى بلا سعر صرف. عدّلها وأدخل السعر"
    fin.fxInvoices.filter { it.rate <= 0 }.let { l -> if (l.isNotEmpty()) block += "فاتورة بعملة أخرى بلا سعر صرف: " + l.joinToString("، ") { ltr(it.code) } }
    if (u.can("bal")) ledger.due(links.values.map { it.invoice }).let { if (it.isNotEmpty()) warn += "ذمم غير محصلة ${sums(it)}" }
    cargoOf(sh).filterIndexed { i, c -> c.str("cust").isNotBlank() && links.values.none { l -> l.to.any { it.first == i } } }.map { it.str("cust") }.let { if (it.isNotEmpty()) warn += "حمولات بلا فاتورة: ${it.joinToString("، ") { n -> own(n) }}" }
    if (u.can("cost")) {
        val owed = LinkedHashMap<String, Double>(); for (x in sh.docs("costs")) if (costLeft(x) > .004) owed.merge(x.str("cur").ifEmpty { cur }, costLeft(x)) { a, b -> r2(a + b) }
        if (owed.isNotEmpty()) warn += "تكاليف غير مدفوعة للموردين ${sums(owed)}"
        if (sh.docs("costs").isEmpty()) warn += "لا توجد تكاليف مسجلة لهذه الشحنة"
    }
    cod.filter { it.str("ship") == sh.str("code") && codHeld(it) > .004 }.let { l -> if (l.isNotEmpty()) warn += "تحصيلات لم تُورَّد: " + l.joinToString("، ") { "${it.str("car").ifEmpty { it.str("by") }.let { n -> if (n.isEmpty()) "الموظف" else own(n) }} ${money(codHeld(it), it.str("cur"))}" } }
    return Settlement(fin, block, warn)
}
/** بصمة القيم المثبتة عند الترحيل، بالحقول نفسها التي يحفظها الموقع */
fun postedShipment(sh: Doc, s: Settlement, ledger: Ledger, u: User): Doc {
    val at = LocalDate.now().toString(); val t = s.fin.total
    var fc = doc("at" to at, "by" to u.name, "cur" to s.fin.cur, "freight" to sh.num("freight"), "inv" to t.inv, "col" to t.col, "invs" to ledger.links(sh).keys.toList())
    if (u.can("cost")) fc = fc.with("cost" to t.cost, "net" to t.net)
    return sh.with("posted" to true, "postedAt" to at, "postedBy" to u.name, "fc" to fc, "hist" to sh.docs("hist").filter { it.str("st") != "fs" } + doc("st" to "fs", "date" to at))
}
/** المسلّمة لا يعيد فتحها إلا المدير، ويُسجَّل من فتحها */
fun reopenedShipment(sh: Doc, u: User): Doc {
    val d = sh.with("posted" to false).without("postedAt", "postedBy", "fc")
    return if (rawStage(sh) == "dn") d.with("reopen" to sh.docs("reopen") + doc("at" to LocalDate.now().toString(), "by" to u.name)) else d
}
