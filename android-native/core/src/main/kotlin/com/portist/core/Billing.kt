package com.portist.core

import java.time.LocalDate

/* حساب الفواتير وعروض الأسعار كما في الموقع (src/js/10-core-utils.js و 30-payments-customers.js و c3-quotes.js) */

private fun col(id: String, l: String, t: String, v: Int, s: Int, e: String, tr: String, vararg x: Pair<String, Any?>) =
    doc("id" to id, "l" to l, "t" to t, "v" to v, "s" to s, "e" to e, "tr" to tr).with(*x)

/** أعمدة الفاتورة القياسية: v ظاهر، s إشارته في الإجمالي (0 لا يُجمع) */
fun defaultColumns(): List<Doc> = listOf(
    col("name", "اسم المنتج", "text", 1, 0, "Product", "Ürün"),
    col("qty", "الكمية", "num", 0, 0, "Qty", "Adet"),
    col("w", "الوزن (كغ)", "num", 1, 0, "Weight (kg)", "Ağırlık (kg)"),
    col("unit", "سعر الوحدة", "num", 0, 0, "Unit price", "Birim fiyat", "ns" to 1),
    col("amt", "المبلغ", "calc", 0, 1, "Amount", "Tutar", "a" to "qty", "o" to "*", "b" to "unit"),
    col("ship", "أجور الشحن", "num", 1, 1, "Shipping", "Nakliye"),
    col("cus", "الجمارك", "num", 1, 1, "Customs", "Gümrük"),
    col("exp", "رسم الإنفاق الاستهلاكي", "num", 1, 1, "Consumption spending fee", "Tüketim harcama vergisi"),
    col("tax", "السلفة الضريبية", "num", 1, 1, "Tax advance", "Vergi avansı"),
    col("disc", "الخصم", "num", 1, -1, "Discount", "İndirim"))

/** أعمدة البيع البسيط: الاسم والكمية والسعر والمبلغ */
fun quickColumns(): List<Doc> = defaultColumns().map { c -> if (c.str("id") in setOf("name", "qty", "unit", "amt")) c.with("v" to 1, "ns" to 0) else c.with("v" to 0) }

fun shown(c: Doc) = c.bool("v")
fun summed(c: Doc) = c.str("t") != "text" && c.num("s") != 0.0
fun titleOf(r: Doc) = r.str("name").trim()

/** قيمة خانة في بند؛ المعادلة التي تدور على نفسها قيمتها صفر */
fun cell(cols: List<Doc>, r: Doc, id: String, seen: Set<String> = emptySet()): Double {
    val c = cols.firstOrNull { it.str("id") == id } ?: return 0.0
    val t = c.str("t")
    if (t != "pct" && t != "calc") return r.num(id)
    if (id in seen) return 0.0
    val s = seen + id; val a = cell(cols, r, c.str("a"), s)
    if (t == "pct") return a * r.num(id) / 100
    val b = if (c.str("b") == "#") c.num("bc") else cell(cols, r, c.str("b"), s)
    return when (c.str("o")) { "*" -> a * b; "%" -> a * b / 100; "+" -> a + b; "-" -> a - b; else -> if (b != 0.0) a / b else 0.0 }
}
fun rowTotal(cols: List<Doc>, r: Doc): Double = cols.filter { shown(it) && summed(it) }.sumOf { it.num("s") * cell(cols, r, it.str("id")) }
fun invoiceTotal(cols: List<Doc>, rows: List<Doc>): Double = r2(rows.sumOf { rowTotal(cols, it) })
/** أعمدة مخفية فيها أرقام لا تدخل في الإجمالي */
fun hiddenSums(cols: List<Doc>, rows: List<Doc>): List<String> = cols.filter { !shown(it) && summed(it) && rows.any { r -> cell(cols, r, it.str("id")) != 0.0 } }.map { it.str("l") }

/** أسماء الحسابات البنكية بترتيبها في الموقع؛ أرقامها تُطبع من هناك */
val BANKS = listOf("Kuveyt Türk", "Garanti BBVA", "Albaraka Türk", "شام كاش")
val LANGS = listOf("ar" to "العربية", "ae" to "العربية والإنجليزية", "at" to "العربية والتركية", "en" to "الإنجليزية", "tr" to "التركية")
fun contactOf(c: Doc) = doc("cref" to c.str("code"), "raddr" to c.str("addr"), "rphone" to c.str("phone"), "rmail" to c.str("email"), "rtax" to c.str("tax"))

fun blankInvoice(cur: String, date: String = LocalDate.now().toString()): Doc = doc("code" to "", "cref" to "", "offno" to "", "rcv" to "", "raddr" to "", "rphone" to "", "rmail" to "", "rtax" to "", "date" to date, "notes" to "", "cur" to cur, "land" to false,
    "cols" to defaultColumns(), "rows" to emptyList<Doc>(), "sb" to false, "bk" to BANKS.indices.map { it == 0 }, "t" to 0, "pk" to "", "cbm" to "", "st" to "draft", "pd" to 0, "due" to "", "cur2" to "", "rate" to "", "lang" to Tongue.docLang, "rcs" to emptyList<String>(), "ship" to "", "cons" to "", "ul" to "")

/** فاتورة لحمولة في شحنة: حصتها من أجرة الشحن معبأة، والباقي يضيفه المستخدم */
fun invoiceForCargo(sh: Doc, c: Doc, customers: Customers, fallbackCur: String): Doc {
    val i = cargoOf(sh).indexOfFirst { it.str("id") == c.str("id") }; val share = if (i >= 0) r2(freightShares(sh)[i]) else 0.0; val code = sh.str("code")
    var row = doc("name" to c.str("goods").ifBlank { Tongue.write("شحن بضاعة — $code") })
    if (c.str("kg").isNotBlank()) row = row.with("w" to c.str("kg"))
    if (share > 0) row = row.with("ship" to plain(share))
    val notes = Tongue.write("الشحنة $code") + (if (sh.str("bl").isNotEmpty()) " · BL ${sh.str("bl")}" else "") + (if (c.str("cbm").isNotEmpty()) " · ${c.str("cbm")} ${Tongue.write("م³")}" else "")
    val d = blankInvoice(sh.str("cur").ifEmpty { fallbackCur }).with("rcv" to c.str("cust"), "pk" to c.str("pk"), "cbm" to c.str("cbm"), "ship" to code, "cons" to c.str("id"), "rows" to listOf(row), "notes" to notes)
    return customers.find(c.str("cust"))?.let { JsonMerge(d, contactOf(it)) } ?: d
}
/** نسخة جديدة بتاريخ اليوم بلا دفعات ولا كود عميل، كما في الموقع */
fun copyInvoice(d: Doc): Doc = JsonMerge(blankInvoice(d.str("cur").ifEmpty { "$" }), d).without("ver", "ts").with("code" to "", "date" to LocalDate.now().toString(), "st" to "draft", "pd" to 0, "due" to "", "ul" to "", "rcs" to emptyList<String>())

fun checkInvoice(d: Doc) {
    val t = invoiceTotal(d.docs("cols"), d.docs("rows"))
    if (d.str("rcv").isBlank()) throw ApiException("اكتب اسم المستلم")
    if (d.str("date").isBlank()) throw ApiException("اختر تاريخ الفاتورة")
    if (t == 0.0 && d.docs("rows").none { titleOf(it).isNotEmpty() }) throw ApiException("أضف بنداً واحداً على الأقل")
    if (t < 0) throw ApiException("الإجمالي سالب. راجع قيمة الخصم")
    if (d.num("pd") > t + .005) throw ApiException("المدفوع ${money(d.num("pd"), d.str("cur"))} أكبر من الإجمالي الجديد ${money(t, d.str("cur"))}")
}

// ---------- عروض الأسعار ----------
enum class QuoteStatus(val key: String, val label: String) {
    DRAFT("draft", "مسودة"), SENT("sent", "مُرسَل"), ACCEPTED("accepted", "مقبول"), REJECTED("rejected", "مرفوض"), EXPIRED("expired", "منتهي");
    companion object { val manual = listOf(DRAFT, SENT, ACCEPTED, REJECTED); fun of(k: String) = entries.firstOrNull { it.key == k } ?: DRAFT }
}
fun quoteStatus(q: Doc, today: String): QuoteStatus { val s = QuoteStatus.of(q.str("st")); return if ((s == QuoteStatus.DRAFT || s == QuoteStatus.SENT) && q.str("valid").let { it.isNotEmpty() && it < today }) QuoteStatus.EXPIRED else s }

data class QuoteSum(val sub: Double, val disc: Double, val net: Double, val tax: Double, val total: Double)
fun lineTotal(l: Doc) = r2(l.num("q") * l.num("p"))
fun quoteSum(q: Doc): QuoteSum {
    val sub = r2(q.docs("lines").sumOf(::lineTotal)); val disc = minOf(maxOf(0.0, q.num("disc")), sub); val net = r2(sub - disc); val tax = r2(net * maxOf(0.0, q.num("taxp")) / 100)
    return QuoteSum(sub, disc, net, tax, r2(net + tax))
}
private val QT = Regex("^QT-(\\d+)$", RegexOption.IGNORE_CASE)
fun nextQuoteCode(all: Map<String, Doc>) = "QT-" + ((all.values.mapNotNull { QT.find(it.str("code"))?.groupValues?.get(1)?.toLongOrNull() }.maxOrNull() ?: 0) + 1).toString().padStart(4, '0')
fun blankQuote(all: Map<String, Doc>, cur: String): Doc = LocalDate.now().let { d -> doc("id" to newId("c"), "code" to nextQuoteCode(all), "date" to d.toString(), "valid" to d.plusDays(15).toString(), "cu" to "", "cc" to "", "ph" to "", "ad" to "", "ml" to "", "tx" to "", "ref" to "", "cur" to cur,
    "lines" to listOf(blankLine()), "disc" to "", "taxp" to "", "notes" to "", "terms" to "", "sb" to true, "bk" to BANKS.indices.map { it == 0 }, "lang" to Tongue.docLang, "st" to "draft", "inv" to "") }
fun blankLine() = doc("n" to "", "q" to "1", "u" to "", "p" to "")

fun checkQuote(q: Doc, all: Map<String, Doc>) {
    if (q.str("code").isBlank()) throw ApiException("اكتب رقم العرض")
    if (all.values.any { it.str("id") != q.str("id") && it.str("code").trim().equals(q.str("code").trim(), true) }) throw ApiException("رقم العرض مستخدم لعرض آخر")
    if (q.str("cu").isBlank()) throw ApiException("اكتب اسم العميل")
    if (q.docs("lines").none { it.str("n").isNotBlank() }) throw ApiException("أضف بنداً واحداً على الأقل")
    if (q.num("disc") < 0 || q.num("taxp") < 0) throw ApiException("الخصم والضريبة لا يكونان سالبين")
    if (q.num("disc") > quoteSum(q).sub + .005) throw ApiException("الخصم أكبر من مجموع البنود")
}
/** فاتورة مسودة ببنود العرض نفسها؛ الخصم والضريبة بندان كي يتطابق الإجمالي */
fun invoiceFromQuote(q: Doc): Doc {
    val s = quoteSum(q)
    fun word(ar: String, en: String, tr: String) = when (q.str("lang")) { "ae" -> "$ar / $en"; "at" -> "$ar / $tr"; "en" -> en; "tr" -> tr; else -> ar }
    val rows = q.docs("lines").filter { it.str("n").isNotBlank() }.map { l -> doc("name" to l.str("n").trim() + (if (l.str("u").isNotBlank()) " (${l.str("u").trim()})" else ""), "qty" to plain(l.num("q").let { if (it == 0.0) 1.0 else it }), "unit" to plain(l.num("p"))) } +
        listOfNotNull(if (s.disc != 0.0) doc("name" to word("خصم", "Discount", "İndirim"), "qty" to "1", "unit" to plain(-s.disc)) else null, if (s.tax != 0.0) doc("name" to word("ضريبة", "Tax", "Vergi") + " ${plain(q.num("taxp"))}%", "qty" to "1", "unit" to plain(s.tax)) else null)
    return blankInvoice(q.str("cur").ifEmpty { "$" }).with("cols" to quickColumns(), "rows" to rows, "rcv" to q.str("cu"), "cref" to q.str("cc"), "raddr" to q.str("ad"), "rphone" to q.str("ph"), "rmail" to q.str("ml"), "rtax" to q.str("tx"),
        "notes" to listOf(q.str("ref"), q.str("notes")).filter { it.isNotBlank() }.joinToString("\n"), "sb" to q.bool("sb"), "bk" to (q["bk"] ?: BANKS.indices.map { it == 0 }), "lang" to q.str("lang").ifEmpty { "ar" })
}
