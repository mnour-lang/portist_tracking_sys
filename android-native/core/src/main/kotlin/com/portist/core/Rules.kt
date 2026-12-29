package com.portist.core

/* قواعد العمل نفسها المطبَّقة في الموقع (src/js/40-shipments.js و c2-warehouse.js و 30-payments-customers.js) */

enum class Stage(val key: String, val label: String) {
    LOADED("ld", "محمّلة"), TRANSIT("tr", "في الطريق"), ARRIVED("ar", "وصلت"),
    CUSTOMS("cu", "تخليص جمركي"), DELIVERED("dn", "سُلّمت"), SETTLING("fs", "تخليص الذمم");
    companion object {
        /** المراحل التي ينقلها المستخدم يدوياً؛ «سُلّمت» تنتج عن التسليم نفسه */
        val manual = listOf(LOADED, TRANSIT, ARRIVED, CUSTOMS)
        fun of(k: String) = entries.firstOrNull { it.key == k } ?: LOADED
    }
}

enum class InvStatus(val key: String, val label: String) {
    DRAFT("draft", "مسودة"), SENT("sent", "مرسلة"), PARTIAL("partial", "مدفوعة جزئياً"), PAID("paid", "مدفوعة"), VOID("void", "ملغاة");
    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } ?: DRAFT }
}

data class User(val id: String, val name: String, val login: String, val admin: Boolean, val role: String, val perms: Set<String>) {
    fun can(vararg p: String) = admin || p.any { it in perms }
    /** حساب عميل: لا يرى إلا بوابته */
    val customer get() = role == "cust"
    companion object {
        fun of(d: Doc) = User(d.str("id"), d.str("name").ifEmpty { d.str("user") }, d.str("user"), d.bool("admin"), d.str("role"), d.strs("perms").toSet())
    }
}

fun cargoOf(sh: Doc): List<Doc> = sh.docs("cons")
fun deliveredPk(c: Doc): Double = c.docs("dl").sumOf { it.num("pk") }
fun leftPk(c: Doc): Double = maxOf(0.0, c.num("pk") - deliveredPk(c))
fun fullyDelivered(c: Doc): Boolean { val d = deliveredPk(c); return d > 0 && c.num("pk") > 0 && d >= c.num("pk") }

fun rawStage(sh: Doc): String {
    val cons = cargoOf(sh)
    return if (cons.isNotEmpty() && cons.all(::fullyDelivered)) "dn" else if (sh.str("st") == "dn") "cu" else sh.str("st").ifEmpty { "ld" }
}
fun posted(sh: Doc) = sh.bool("posted")
fun stageOf(sh: Doc): Stage { val s = rawStage(sh); return if (s == "dn" && !posted(sh)) Stage.SETTLING else Stage.of(s) }
fun isLate(sh: Doc, today: String): Boolean { val s = rawStage(sh); return (s == "ld" || s == "tr") && sh.str("eta").let { it.isNotEmpty() && it < today } }
val MODES = listOf("sea" to "بحري", "air" to "جوي", "land" to "بري")

/** نقل المرحلة: يحدّث الحالة وتاريخها في السجل */
fun withStage(sh: Doc, st: Stage, date: String): Doc {
    val h = sh.docs("hist").filter { it.str("st") != st.key } + doc("st" to st.key, "date" to date)
    return sh.with("st" to st.key, "hist" to h).let { it.with("stat" to rawStage(it)) }
}

/** دليل العملاء: الاسم والأسماء البديلة تشير إلى عميل واحد */
class Customers(val all: Map<String, Doc>) {
    private val byName = HashMap<String, String>().apply {
        for ((id, c) in all) for (n in listOf(c.str("name")) + c.strs("aliases")) norm(n).let { if (it.isNotEmpty()) putIfAbsent(it, id) }
    }
    fun find(name: String): Doc? = byName[norm(name)]?.let { all[it] }
    fun byCode(code: String): Doc? = norm(code).let { k -> if (k.isEmpty()) null else all.values.firstOrNull { norm(it.str("code")) == k } }
    fun key(name: String): String = norm(name).let { byName[it] ?: it }

    /** يكمل تسلسل آخر عميل أُضيف بالبادئة نفسها */
    fun nextCode(): String {
        val re = Regex("^(.*?)(\\d+)$")
        fun p(c: Doc) = re.find(c.str("code").trim())
        fun t(c: Doc) = if (Regex("^c[0-9a-z]{11}$").matches(c.str("id"))) c.str("id").substring(1, 9).toLong(36) else c.long("ts")
        val last = all.values.filter { p(it) != null }.maxByOrNull(::t)?.let(::p)
        val pre = last?.groupValues?.get(1) ?: "C-"
        val w = last?.groupValues?.get(2)?.length ?: 4
        var n = (all.values.mapNotNull(::p).filter { it.groupValues[1] == pre }.maxOfOrNull { it.groupValues[2].toLongOrNull() ?: 0 } ?: 0) + 1
        while (true) { val k = pre + n.toString().padStart(w, '0'); if (byCode(k) == null) return k; n++ }
    }
}

/** أرصدة الفواتير بعد طرح الإشعارات الدائنة، وربط الفواتير بحمولات الشحنات */
class Ledger(val invoices: Map<String, Doc>, private val customers: Customers) {
    private val credit: Map<String, Double> = invoices.values
        .filter { it.str("note") == "cr" && it.str("ref").isNotEmpty() && live(it) }
        .groupBy { it.str("ref") }.mapValues { (_, l) -> r2(l.sumOf { Math.abs(it.num("t")) }) }

    fun status(i: Doc) = InvStatus.of(i.str("st"))
    fun live(i: Doc) = InvStatus.of(i.str("st")).let { it != InvStatus.DRAFT && it != InvStatus.VOID }
    /** فاتورة صادرة. الإشعار الدائن ليس فاتورة: يُطرح من فاتورته */
    fun billed(i: Doc) = live(i) && i.str("note") != "cr"
    fun creditOf(code: String) = credit[code] ?: 0.0
    /** المتبقي بإشارته: سالب إن زاد المدفوع على ما بقي بعد الإشعارات الدائنة */
    fun left(i: Doc) = r2(i.num("t") - i.num("pd") - creditOf(i.str("code")))
    fun remaining(i: Doc): Double = if (billed(i)) maxOf(0.0, left(i)) else 0.0

    private val byShip by lazy { invoices.values.filter { it.str("ship").isNotEmpty() }.groupBy { it.str("ship") } }
    private val byCargo by lazy { invoices.values.filter { it.str("cons").isNotEmpty() }.groupBy { it.str("cons") } }

    /** أولوية الربط كما في الموقع: رقم مكتوب في الحمولة، ثم معرّف الحمولة في الفاتورة، ثم اسم العميل للفواتير القديمة (توزَّع بالحجم) */
    fun links(sh: Doc): Map<String, Link> {
        val cons = cargoOf(sh); val out = LinkedHashMap<String, Link>()
        val typed = LinkedHashMap<String, MutableList<Int>>()
        cons.forEachIndexed { i, c -> typedInvoices(c).filter { it in invoices }.forEach { typed.getOrPut(it) { ArrayList() } += i } }
        for ((code, l) in typed) out[code] = Link(invoices.getValue(code), l.map { it to 1.0 / l.size })
        cons.forEachIndexed { i, c -> if (c.str("id").isNotEmpty()) byCargo[c.str("id")]?.forEach { d -> out.getOrPut(d.str("code")) { Link(d, listOf(i to 1.0)) } } }
        val named = cons.indices.groupBy { customers.key(cons[it].str("cust")) }
        for (d in byShip[sh.str("code")].orEmpty()) {
            val idx = named[customers.key(d.str("rcv"))]; if (d.str("cons").isNotEmpty() || d.str("code") in out || idx == null) continue
            val all = idx.sumOf { cons[it].num("cbm") }
            out[d.str("code")] = Link(d, idx.map { it to if (all != 0.0) cons[it].num("cbm") / all else 1.0 / idx.size })
        }
        return out
    }
    fun ofCargo(sh: Doc, c: Doc): List<Doc> { val i = cargoOf(sh).indexOfFirst { it.str("id") == c.str("id") }; return links(sh).values.filter { l -> l.to.any { it.first == i } }.map { it.invoice } }
    fun due(list: Iterable<Doc>): Map<String, Double> {
        val m = LinkedHashMap<String, Double>()
        for (i in list) { val v = remaining(i); if (v > .004) m.merge(i.str("cur").ifEmpty { "$" }, v) { a, b -> r2(a + b) } }
        return m
    }
    fun ofCustomer(c: Doc) = invoices.values.filter { customers.key(it.str("rcv")) == c.str("id") }
}
private val SEP = Regex("[,،\\s]+")
/** أرقام فواتير كُتبت في الحمولة نفسها */
fun typedInvoices(c: Doc): List<String> = c.str("inv").split(SEP).filter { it.isNotEmpty() }

/** فاتورة وما يخص كل حمولة منها: رقم الحمولة في الشحنة ونسبتها */
data class Link(val invoice: Doc, val to: List<Pair<Int, Double>>)

data class Totals(val pk: Double, val cbm: Double, val kg: Double)
fun loadTotals(lines: List<Doc>) = Totals(
    lines.sumOf { it.num("n") },
    r3(lines.sumOf { it.num("n") * it.num("l") * it.num("w") * it.num("h") / 1e6 }),
    r2(lines.sumOf { it.num("kg") }))

/** الحمولة «محمّلة» فقط إن كانت موجودة فعلاً داخل الشحنة */
fun loadedIn(r: Doc, ships: Map<String, Doc>): String? =
    r.str("ship").takeIf { s -> s.isNotEmpty() && ships[s]?.let { h -> cargoOf(h).any { it.str("wid") == r.str("id") } } == true }

fun newId(prefix: String): String {
    val rnd = (1..3).map { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("")
    return prefix + System.currentTimeMillis().toString(36) + rnd
}
