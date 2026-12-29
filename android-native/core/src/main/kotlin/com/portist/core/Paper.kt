package com.portist.core

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * محتوى الأوراق المطبوعة كما في الموقع (10-core-utils، 20-api-sync، 30-payments، 50-documents، c3-quotes).
 * هنا النصوص والأرقام وترتيبها فقط؛ والرسم على الصفحة في التطبيق (PaperDraw.kt، ووصل الاستلام في ReceiptDraw.kt).
 */

/** نص رئيسي وترجمته الصغيرة تحته في اللغات المزدوجة */
data class Tx(val s: String, val sub: String = "") { override fun toString() = if (sub.isEmpty()) s else "$s / $sub" }

/** لغة المستند: ar، en، tr، أو العربية مع الإنجليزية (ae) أو التركية (at) */
class Lang(key: String) {
    val key = if (LANGS.any { it.first == key }) key else "ar"
    val rtl = this.key != "en" && this.key != "tr"
    fun t(ar: String, en: String, tr: String) = when (key) { "ae" -> Tx(ar, en); "at" -> Tx(ar, tr); "en" -> Tx(en); "tr" -> Tx(tr); else -> Tx(ar) }
    fun t(w: Triple<String, String, String>) = t(w.first, w.second, w.third)
    fun l(ar: String, en: String, tr: String) = t(ar, en, tr).toString()
    fun l(w: Triple<String, String, String>) = t(w).toString()
    /** بلا ترجمة مزدوجة: اللغة الأساسية وحدها */
    fun w(ar: String, en: String, tr: String) = when (key) { "en" -> en; "tr" -> tr; else -> ar }
    /** كلمة تقرير من قاموس الموقع */
    fun r(ar: String): String = WORDS[ar]?.let { w(ar, it.first, it.second) } ?: ar
    fun x(ar: String) = Tx(r(ar))
}
private fun w3(a: String, b: String, c: String) = Triple(a, b, c)

class Way(val s: Triple<String, String, String>)
val PAY_WAYS = linkedMapOf("cash" to Way(w3("نقداً", "Cash", "Nakit")), "transfer" to Way(w3("حوالة بنكية", "Bank transfer", "Havale/EFT")), "cheque" to Way(w3("شيك", "Cheque", "Çek")), "card" to Way(w3("بطاقة", "Card", "Kart")), "sham" to Way(w3("شام كاش", "Sham Cash", "Sham Cash")))
private val STATUS = mapOf("draft" to w3("مسودة", "Draft", "Taslak"), "sent" to w3("مرسلة", "Sent", "Gönderildi"), "partial" to w3("مدفوعة جزئياً", "Partially paid", "Kısmen ödendi"), "paid" to w3("مدفوعة", "Paid", "Ödendi"), "void" to w3("ملغاة", "Canceled", "İptal"))
internal val STAGES = linkedMapOf("ld" to w3("محمّلة", "Loaded", "Yüklendi"), "tr" to w3("في الطريق", "In transit", "Yolda"), "ar" to w3("وصلت", "Arrived", "Ulaştı"), "cu" to w3("تخليص جمركي", "Customs clearance", "Gümrükleme"), "dn" to w3("سُلّمت", "Delivered", "Teslim edildi"))
internal val MODE = mapOf("sea" to w3("بحري", "Sea", "Deniz"), "air" to w3("جوي", "Air", "Hava"), "land" to w3("بري", "Land", "Kara"))

// ---------- أجزاء الورقة ----------
sealed interface Block { fun texts(): List<String> }
data class Fact(val label: Tx, val value: String, val wide: Int = 1)
/** بيانات في شبكة؛ box إطار فاتح بعنوان */
class Facts(val items: List<Fact>, val title: Tx? = null, val cols: Int = 3) : Block { override fun texts() = listOfNotNull(title?.toString()) + items.flatMap { listOf(it.label.toString(), it.value) } }
enum class Shade { PLAIN, DUE, TEAL }
/** tail بجانب العنوان، وsub سطر صغير تحت القيمة */
data class Card(val label: Tx, val value: String, val shade: Shade = Shade.PLAIN, val tail: String = "", val sub: String = "")
class Cards(val items: List<Card>) : Block { override fun texts() = items.flatMap { listOf("${it.label} ${it.tail}", it.value, it.sub) } }
data class Cell(val s: String, val sub: String = "", val bold: Boolean = false)
/** wide: خانة واحدة بعرض الجدول تتبع السطر الذي قبلها؛ tint: سطر نتيجة بخلفية فاتحة */
class Row(val cells: List<Cell>, val muted: Boolean = false, val void: Boolean = false, val wide: Boolean = false, val tint: Boolean = false)
/** w: نسب عرض الأعمدة؛ lead: العمود الذي يُحاذى لبداية السطر، وstart أعمدة أخرى مثله؛ solid: ترويسة ملوّنة للفاتورة؛ head فارغ: جدول بلا ترويسة */
class Table(val head: List<Tx>, val rows: List<Row>, val w: List<Float>, val foot: List<String> = emptyList(), val lead: Int = 0, val solid: Boolean = false, val start: Set<Int> = emptySet()) : Block {
    override fun texts() = head.map { it.toString() } + rows.flatMap { r -> r.cells.flatMap { listOf(it.s, it.sub) } } + foot
}
class Heading(val t: Tx, val tail: String = "") : Block { override fun texts() = listOf("$t $tail") }
enum class Style { BODY, SMALL, CENTER, BOX }
class Para(val s: String, val label: String = "", val style: Style = Style.BODY, val tone: MarkTone? = null) : Block { override fun texts() = listOf(label, s) }
class Grand(val label: Tx, val value: String) : Block { override fun texts() = listOf(label.toString(), value) }
/** tone: إطار أحمر أو أخضر لما ينتظر أو اكتمل */
class Strip(val items: List<Pair<String, String>>, val tone: MarkTone? = null) : Block { override fun texts() = items.flatMap { listOf(it.first, it.second) } }
class Sums(val items: List<Pair<String, String>>) : Block { override fun texts() = items.flatMap { listOf(it.first, it.second) } }
class Notes(val label: Tx, val s: String) : Block { override fun texts() = listOf(label.toString(), s) }
class Bank(val name: String, val swift: String, val ibans: List<Pair<String, String>>)
class Banks(val list: List<Int>) : Block { override fun texts() = list.map { BANKS[it] } }
/** سطر التوقيع: عنوان ثم خط، والختم في الوسط، ورمز التحقق */
class Signs(val label: Tx, val qr: String) : Block { override fun texts() = listOf(label.toString()) }
class Boxes(val items: List<String>) : Block { override fun texts() = items }
/** محطات متتابعة. at: رقم الحالية، وما قبلها منتهٍ؛ warm: موعد منتظر يُلفت إليه */
class Stop(val label: String, val sub: String, val warm: Boolean = false)
class Steps(val items: List<Stop>, val at: Int) : Block { override fun texts() = items.flatMapIndexed { i, s -> listOf(if (i < at) "✓" else "${i + 1}", s.label, s.sub) } }
class Progress(val share: Double) : Block { override fun texts() = emptyList<String>() }
/** مقارنة أفقية: المتبقي باللون والمنجز بدرجته الفاتحة */
class Bar(val label: String, val count: String, val left: Double, val done: Double, val value: String, val color: Int)
class Bars(val items: List<Bar>) : Block { override fun texts() = items.flatMap { listOf(it.label, it.count, it.value) } }
/** ترويسة ملوّنة لقسم، وفيها نسبة إنجازه */
class Band(val title: String, val parts: List<String>, val share: Double, val color: Int) : Block { override fun texts() = listOf(title) + parts }
class Points(val items: List<String>) : Block { override fun texts() = items }
/** من تصله البضاعة: اسمه كبيراً وتحته هاتفه وعنوانه. missing: خانة لم تُسجَّل */
class Line0(val s: String, val missing: Boolean = false)
class Person(val label: String, val name: String, val lines: List<Line0>) : Block { override fun texts() = listOf(label, name) + lines.map { it.s } }
/** حكم واحد بارز بلونه، وما يتبعه في آخر السطر */
class Verdict(val s: String, val tail: String, val tone: MarkTone) : Block { override fun texts() = listOf(s, tail) }

enum class MarkTone { GREEN, AMBER, RED }
class Mark(val s: String, val tone: MarkTone)
/**
 * وصل الاستلام: حقوله بأسمائها وبترتيب الموقع (rcCopy)، ولكل منها مكانه على الورقة.
 * pairs حقول قصيرة في عمودين؛ sum المبلغ المستلم؛ void كلمة ختم الإلغاء، فارغة في وصل سليم
 */
class Voucher(val no: String, val date: Pair<Tx, String>, val from: Fact, val phone: Fact?, val sum: Sum?, val pairs: List<Fact>, val about: Fact?, val goods: Goods?, val notes: List<Fact>, val giver: Fact, val taker: Fact, val qr: String, val void: String) {
    /** رمز العملة منفصل عن الرقم لأنه أصغر منه؛ words: المبلغ كتابةً */
    class Sum(val label: Tx, val number: String, val cur: String, val words: String) { fun texts() = listOf(label.toString(), number, cur, words) }
    /** الأصناف المستلمة: كل سطر رقمه ووصفه وعدده ووزنه وحالته، ثم مجموع العدد والوزن */
    class Goods(val head: List<Tx>, val rows: List<List<String>>, val total: Tx, val count: String, val weight: String) { fun texts() = head.map { it.toString() } + rows.flatten() + listOf(total.toString(), count, weight) }
    fun texts() = listOf(no, "${date.first}: ${date.second}") + listOfNotNull(from, phone).text() + sum?.texts().orEmpty() + (pairs + listOfNotNull(about)).text() + goods?.texts().orEmpty() + (notes + giver + taker).text() + void
    private fun List<Fact>.text() = flatMap { listOf(it.label.toString(), it.value) }
}
/** note: سطر أسفل الصفحة؛ stamp: ختم الشركة بجانبه؛ name: اسم الملف؛ say: نص الرسالة المرافقة؛ voucher: ورقة وصل استلام، ولها شكلها وحدها */
class Paper(val title: String, val sub: Tx, val lang: Lang, val blocks: List<Block>, val note: String, val name: String, val say: String, val land: Boolean = false, val stamp: Boolean = true, val mark: Mark? = null, val voucher: Voucher? = null) {
    fun text() = (listOf(title, sub.toString()) + voucher?.texts().orEmpty() + blocks.flatMap { it.texts() } + note + listOfNotNull(mark?.takeIf { it.tone == MarkTone.RED }?.s)).joinToString(" ")
}

val BANK_INFO = listOf(
    Bank("Kuveyt Türk Katılım Bankası A.Ş.", "KTEFTRISXXX", listOf("TL" to "TR51 0020 5000 0957 8840 2000 04", "USD" to "TR29 0020 5000 0957 8840 2001 09", "EUR" to "TR02 0020 5000 0957 8840 2001 10", "CAD" to "TR61 0020 5000 0957 8840 2001 15")),
    Bank("Garanti BBVA", "TGBATRISXXX", listOf("TL" to "TR94 0006 2000 4370 0006 2956 36", "USD" to "TR21 0006 2000 4370 0009 0809 47", "EUR" to "TR48 0006 2000 4370 0009 0809 46")),
    Bank("Albaraka Türk Katılım Bankası A.Ş.", "BTFHTRISXXX", listOf("TL" to "TR05 0020 3000 0928 1604 0000 01", "USD" to "TR75 0020 3000 0928 1604 0000 02", "EUR" to "TR48 0020 3000 0928 1604 0000 03")))
const val ACCOUNT_NAME = "PORTIST LOJISTIK DIS TICARET LIMITED SIRKETI"
const val SHAM_NAME = "حسين محمود سروجي"
const val SHAM_CODE = "21625c9dc09b83a8b444b296bea8a2ed"

// ---------- الأرقام ----------
/** رقم بخانتين بلا عملة ولا رموز اتجاه، لما داخل الجداول */
fun amount(v: Double) = money(v, "").let { if (v < 0) it else it.trim('\u2066', '\u2069') }
private fun fixed2(v: Double) = BigDecimal(v).setScale(2, RoundingMode.HALF_UP).toPlainString()

/** بصمة المستند في رمز التحقق — مطابقة لدالة hash في الموقع */
fun sealOf(code: String, date: String, t: Double, cur: String): String {
    var h = 0x811C9DC5.toInt(); for (c in "PST|$code|$date|${fixed2(t)}|$cur") h = (h xor c.code) * 16777619
    return (h.toLong() and 0xffffffffL).toString(36).uppercase()
}
fun qrOf(code: String, date: String, t: Double, cur: String) = "PORTIST|$code|$date|${fixed2(t)}$cur|${sealOf(code, date, t, cur)}"

private val ONES = listOf("", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة", "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر", "ستة عشر", "سبعة عشر", "ثمانية عشر", "تسعة عشر")
private val TENS = listOf("", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون")
private val HUNDREDS = listOf("", "مئة", "مئتان", "ثلاثمئة", "أربعمئة", "خمسمئة", "ستمئة", "سبعمئة", "ثمانمئة", "تسعمئة")
private val SCALES = listOf("" to "", "ألف" to "آلاف", "مليون" to "ملايين", "مليار" to "مليارات")
private fun words3(n: Int): String {
    val p = ArrayList<String>(); val r = n % 100; if (n >= 100) p += HUNDREDS[n / 100]
    if (r in 1..19) p += ONES[r] else if (r >= 20) p += if (r % 10 > 0) ONES[r % 10] + " و" + TENS[r / 10] else TENS[r / 10]
    return p.joinToString(" و")
}
fun numberWords(n0: Long): String {
    if (n0 == 0L) return "صفر"
    var n = n0; val p = ArrayList<String>(); var i = 0
    while (n > 0 && i < 4) {
        val g = (n % 1000).toInt(); n /= 1000; val (one, many) = SCALES[i]
        if (g > 0) p.add(0, if (i == 0) words3(g) else if (g == 1) one else if (g == 2) one + "ان" else words3(g) + " " + if (g <= 10) many else one)
        i++
    }
    return p.joinToString(" و")
}
/** المبلغ كتابةً بالعربية: «مئة دولاراً أمريكياً و50/100 فقط لا غير» */
fun amountWords(t: Double, cur: String): String {
    if (t <= 0) return ""
    val i = Math.floor(t + 1e-9).toLong(); val c = Math.round((t - i) * 100)
    return numberWords(i) + " " + (mapOf("$" to "دولاراً أمريكياً", "€" to "يورو", "₺" to "ليرة تركية")[cur] ?: cur) + (if (c > 0) " و$c/100" else "") + " فقط لا غير"
}

internal fun orDash(s: String) = s.ifBlank { "—" }
internal fun side(s: String) = if (s.isBlank()) "—" else ltr(s)
fun routeText(sh: Doc, g: Lang): String { val f = sh.str("from").trim(); val t = sh.str("to").trim(); return if (f.isEmpty() && t.isEmpty()) "—" else if (t.isEmpty()) f else orDash(f) + (if (g.rtl) " ← " else " → ") + t }

// ---------- الفاتورة ----------
fun invoicePaper(d: Doc, credit: Double, g: Lang): Paper {
    val cur = d.str("cur").ifEmpty { "$" }; val cols = d.docs("cols"); val seen = cols.filter(::shown); val rows = d.docs("rows"); val total = invoiceTotal(cols, rows); val code = d.str("code"); val st = d.str("st").ifEmpty { "draft" }; val pd = d.num("pd")
    fun name(c: Doc): Tx { val std = STANDARD.firstOrNull { it.str("id") == c.str("id") }; return g.t(c.str("l"), c.str("e").ifEmpty { std?.str("e").orEmpty().ifEmpty { c.str("l") } }, c.str("tr").ifEmpty { std?.str("tr").orEmpty().ifEmpty { c.str("l") } }) }
    val b = ArrayList<Block>()
    b += Facts(listOfNotNull(Fact(g.t("الاسم التجاري", "Trade name", "Ticari unvan"), orDash(d.str("rcv")), 2), fact(g.t("كود العميل", "Customer code", "Müşteri kodu"), ltr(d.str("cref"))), fact(g.t("العنوان", "Address", "Adres"), d.str("raddr"), 2),
        fact(g.t("الهاتف", "Phone", "Telefon"), ltr(d.str("rphone"))), fact(g.t("البريد الإلكتروني", "Email", "E-posta"), ltr(d.str("rmail"))), fact(g.t("الرقم الضريبي", "Tax no.", "Vergi no"), ltr(d.str("rtax")))), g.t("بيانات الجهة المستلمة", "Bill to", "Alıcı bilgileri"))
    b += Facts(listOfNotNull(Fact(g.t("رقم الفاتورة", "Invoice No", "Fatura No"), side(code)), Fact(g.t("التاريخ", "Date", "Tarih"), side(d.str("date"))), Fact(g.t("الحالة", "Status", "Durum"), g.l(STATUS[st] ?: STATUS.getValue("draft"))),
        fact(g.t("عدد الطرود", "Packages", "Koli adedi"), d.str("pk")), fact(Tx("CBM"), d.str("cbm")), fact(g.t("تاريخ الاستحقاق", "Due date", "Vade tarihi"), ltr(d.str("due"))), fact(g.t("رقم الفاتورة الرسمية", "Official invoice no.", "Resmi fatura no"), ltr(d.str("offno")))))
    val live = rows.filter { r -> seen.any { c -> r.str(c.str("id")).isNotBlank() } || rowTotal(cols, r) != 0.0 }
    b += Table(seen.map(::name) + g.t("الإجمالي", "Total", "Toplam"), live.map { r ->
        Row(seen.map { c -> val id = c.str("id"); val raw = r.str(id).trim(); when (c.str("t")) {
            "text" -> Cell(raw); "calc" -> Cell(cell(cols, r, id).let { if (it == 0.0) "" else amount(it) }); "pct" -> Cell(if (raw.isEmpty()) "" else "${plain(r.num(id))}%", cell(cols, r, id).let { if (it == 0.0) "" else amount(it) }); else -> Cell(if (raw.isEmpty()) "" else count(r.num(id))) } } +
            Cell(if (seen.any { summed(it) && cell(cols, r, it.str("id")) != 0.0 }) amount(rowTotal(cols, r)) else "", bold = true)) },
        seen.map { if (it.str("t") == "text") (if (it.str("id") == "name") 2.6f else 1.8f) else 1f } + 1.25f,
        seen.mapIndexed { i, c -> if (c.str("t") == "text") (if (i == 0) g.l("المجموع", "Total", "Toplam") else "") else if (c.bool("ns")) "" else amount(rows.sumOf { r -> cell(cols, r, c.str("id")) }) } + amount(total), solid = true)
    b += Grand(g.t("المبلغ الإجمالي المستحق", "Total due", "Ödenecek toplam"), money(total, cur))
    if (d.num("rate") > 0 && d.str("cur2").isNotBlank()) b += Para("≈ " + money(total * d.num("rate"), d.str("cur2")), style = Style.CENTER)
    if (g.rtl && total > 0) b += Para(amountWords(total, cur), "المبلغ كتابةً:")
    val rcs = d.strs("rcs")
    if (pd > 0 || credit > 0) b += Strip(listOfNotNull(if (pd > 0) g.l("المدفوع", "Paid", "Ödenen") to money(pd, cur) else null, if (credit > 0) g.l("إشعارات دائنة", "Credit notes", "Alacak dekontları") to money(credit, cur) else null, g.l("المتبقي", "Balance", "Kalan") to money(total - pd - credit, cur), if (rcs.isNotEmpty()) g.w("الوصولات", "Receipts", "Makbuzlar") to ltr(rcs.joinToString(", ")) else null))
    if (d.str("notes").isNotBlank()) b += Notes(g.t("ملاحظات", "Notes", "Notlar"), d.str("notes").trim())
    banks(d)?.let { b += it }
    b += Signs(g.t("التوقيع", "Signature", "İmza"), qrOf(code, d.str("date"), total, cur))
    val mark = when (st) { "paid" -> Mark(g.l("مدفوع", "PAID", "ÖDENDİ"), MarkTone.GREEN); "partial" -> Mark(g.l("مدفوع جزئياً", "PARTIAL", "KISMİ"), MarkTone.AMBER); "void" -> Mark(g.l("ملغاة", "CANCELED", "İPTAL"), MarkTone.RED); else -> null }
    val left = r2(total - pd - credit)
    return Paper("INVOICE", Tx("فاتورة شحن · Shipping Invoice"), g, b, g.l("شكراً لثقتكم بنا", "Thank you for your business", "Bizi tercih ettiğiniz için teşekkürler"), "$code - ${d.str("rcv")}",
        g.w("فاتورة", "Invoice", "Fatura") + " ${ltr(code)}\n" + g.w("الإجمالي", "Total", "Toplam") + ": " + money(total, cur) + (if (left > .004 && left < total && st != "void") "\n" + g.w("المتبقي", "Balance", "Kalan") + ": " + money(left, cur) else ""), d.bool("land"), false, mark)
}
private val STANDARD = defaultColumns()
private fun fact(l: Tx, v: String, wide: Int = 1) = if (v.isBlank()) null else Fact(l, v, wide)
/** رقم كما كُتب، بفواصل آلاف وبلا أصفار زائدة */
private fun count(v: Double) = qty(v).let { if (parseNum(it.replace(",", "")) == v) it else plain(v) }
private fun banks(d: Doc): Banks? = (d["bk"] as? kotlinx.serialization.json.JsonArray)?.mapIndexedNotNull { i, e -> if (i < BANKS.size && (e.toString() == "true" || e.toString() == "1")) i else null }?.takeIf { d.bool("sb") && it.isNotEmpty() }?.let(::Banks)

// ---------- وصل الاستلام ----------
/** «حوالة بنكية — TR-998»: المرجع في الوصل بلغتين مع الترجمة، فيُقرآن معاً من اليسار */
private fun payWay(m: String, ref: String, g: Lang): String { val w = PAY_WAYS[m]?.let { g.t(it.s) } ?: Tx(m); val r = if (ref.isBlank()) "" else " — "
    return if (w.sub.isEmpty()) w.s + r + ltr(ref) else w.s + " / " + if (r.isEmpty()) w.sub else ltr(w.sub + r + ref) }
fun receiptPaper(d: Doc, g: Lang): Paper {
    val money = moneyReceipt(d); val goods = d.str("type").let { it == "goods" || it == "both" }; val amt = r2(d.num("amt")); val cur = d.str("cur"); val no = d.str("no").ifEmpty { d.str("code") }; val void = !validReceipt(d)
    val items = d.docs("items").filter { it.str("d").isNotEmpty() || it.str("q").isNotEmpty() || it.str("w").isNotEmpty() }
    val v = Voucher(ltr(no).ifEmpty { "—" }, g.t("التاريخ", "Date", "Tarih") to d.str("date"), Fact(g.t("استلمنا من السيد/السادة", "Received from", "Teslim alınan"), d.str("from")), fact(g.t("هاتف", "Phone", "Telefon"), ltr(d.str("phone"))),
        if (money) Voucher.Sum(g.t("المبلغ المستلم", "Amount received", "Alınan tutar"), amount(amt), cur, if (g.rtl) amountWords(amt, cur) else "") else null,
        listOfNotNull(if (money) fact(g.t("طريقة الدفع", "Payment", "Ödeme şekli"), payWay(d.str("method"), d.str("ref"), g)) else null,
            fact(g.t("الفاتورة", "Invoice", "Fatura"), ltr(d.str("inv"))), fact(g.t("بوليصة / تتبع", "BL / Tracking", "Konşimento / Takip"), ltr(d.str("bl")))),
        fact(g.t("وذلك عن", "Being", "Açıklama"), d.str("for")),
        if (goods) Voucher.Goods(listOf(Tx("#"), g.t("الوصف", "Description", "Açıklama"), g.t("العدد", "Qty", "Adet"), g.t("الوزن (كغ)", "Weight (kg)", "Ağırlık (kg)"), g.t("الحالة", "Condition", "Durum")),
            items.mapIndexed { i, x -> listOf("${i + 1}", x.str("d"), x.str("q"), x.str("w"), x.str("nt").ifEmpty { if (x.str("c") == "n") g.l("بها ملاحظة", "With remarks", "Notlu") else g.l("سليمة", "Good", "Sağlam") }) },
            g.t("المجموع", "Total", "Toplam"), items.sumOf { it.num("q") }.let { if (it % 1 != 0.0) amount(it) else plain(it) }, amount(items.sumOf { it.num("w") })) else null,
        listOfNotNull(fact(g.t("ملاحظات", "Notes", "Notlar"), d.str("notes")), if (void) fact(Tx(g.w("سبب الإلغاء", "Cancellation reason", "İptal nedeni")), d.str("why")) else null),
        Fact(g.t("المُسلِّم", "Delivered by", "Teslim eden"), d.str("from")), Fact(g.t("المُستلِم", "Received by", "Teslim alan"), d.str("emp")), qrOf(no, d.str("date"), amt, cur), if (void) g.l("ملغى", "VOID", "İPTAL") else "")
    return Paper("", g.t("وصل استلام", "Receipt voucher", "Makbuz"), g, emptyList(), "", "$no - ${d.str("from")}", g.w("وصل استلام", "Receipt voucher", "Makbuz") + " ${ltr(no)}" + (if (money) "\n" + g.w("المبلغ المستلم", "Amount received", "Alınan tutar") + ": " + money(amt, cur) else ""), stamp = false, voucher = v)
}

// ---------- عرض السعر ----------
fun quotePaper(q: Doc, g: Lang): Paper {
    val s = quoteSum(q); val cu = q.str("cur"); val b = ArrayList<Block>(); val valid = q.str("valid")
    b += Facts(listOfNotNull(Fact(g.t("رقم العرض", "Quotation no.", "Teklif no"), side(q.str("code"))), Fact(g.t("التاريخ", "Date", "Tarih"), side(q.str("date"))), Fact(g.t("صالح حتى", "Valid until", "Geçerlilik"), side(valid)), Fact(g.t("العميل", "Customer", "Müşteri"), orDash(q.str("cu")), 2),
        fact(g.t("كود العميل", "Customer code", "Müşteri kodu"), ltr(q.str("cc"))), fact(g.t("الهاتف", "Phone", "Telefon"), ltr(q.str("ph"))), fact(g.t("البريد الإلكتروني", "Email", "E-posta"), ltr(q.str("ml"))), fact(g.t("الرقم الضريبي", "Tax no.", "Vergi no"), ltr(q.str("tx"))),
        fact(g.t("العنوان", "Address", "Adres"), q.str("ad"), 2), fact(g.t("الموضوع", "Subject", "Konu"), q.str("ref"), 2)))
    b += Table(listOf(Tx("#"), g.t("الوصف", "Description", "Açıklama"), g.t("الكمية", "Qty", "Miktar"), g.t("الوحدة", "Unit", "Birim"), g.t("سعر الوحدة", "Unit price", "Birim fiyat"), g.t("الإجمالي", "Total", "Toplam")),
        q.docs("lines").filter { it.str("n").isNotBlank() || it.num("p") != 0.0 }.mapIndexed { i, l -> Row(listOf(Cell("${i + 1}"), Cell(l.str("n")), Cell(l.num("q").let { if (it == 0.0) "" else plain(r3(it)) }), Cell(l.str("u")), Cell(l.num("p").let { if (it == 0.0) "" else amount(it) }), Cell(lineTotal(l).let { if (it == 0.0) "" else amount(it) }, bold = true))) },
        listOf(.45f, 3.4f, .9f, .9f, 1.2f, 1.3f), lead = 1)
    val sums = listOfNotNull(if (s.disc != 0.0 || s.tax != 0.0) g.l("المجموع", "Subtotal", "Ara toplam") to money(s.sub, cu) else null, if (s.disc != 0.0) g.l("الخصم", "Discount", "İndirim") to ltr("− " + money(s.disc, cu)) else null, if (s.tax != 0.0) g.l("الضريبة", "Tax", "Vergi") + " ${ltr(plain(q.num("taxp")) + "%")}" to money(s.tax, cu) else null)
    if (sums.isNotEmpty()) b += Sums(sums)
    b += Grand(g.t("إجمالي العرض", "Quotation total", "Teklif toplamı"), money(s.total, cu))
    if (g.rtl && s.total > 0) b += Para(amountWords(s.total, cu), "المبلغ كتابةً:")
    b += Para(side(valid), g.l("هذا العرض صالح حتى", "This quotation is valid until", "Bu teklif şu tarihe kadar geçerlidir"), Style.BOX)
    if (q.str("notes").isNotBlank()) { b += Heading(g.t("ملاحظات", "Notes", "Notlar")); b += Para(q.str("notes").trim()) }
    if (q.str("terms").isNotBlank()) { b += Heading(g.t("شروط العرض", "Terms", "Şartlar")); b += Para(q.str("terms").trim()) }
    banks(q)?.let { b += it }
    return Paper("PRICE QUOTATION", g.t("عرض سعر", "Price quotation", "Fiyat teklifi"), g, b, g.l("هذا المستند عرض سعر وليس فاتورة، والأسعار قابلة للتغيير بعد انتهاء مدة الصلاحية.", "This document is a price quotation, not an invoice. Prices may change after the validity date.", "Bu belge bir fiyat teklifidir, fatura değildir. Geçerlilik süresi sonrasında fiyatlar değişebilir."),
        "${q.str("code")} - ${q.str("cu")}", g.w("عرض سعر", "Price quotation", "Fiyat teklifi") + " ${ltr(q.str("code"))}\n" + g.w("الإجمالي", "Total", "Toplam") + ": " + money(s.total, cu) + (if (valid.isEmpty()) "" else "\n" + g.w("صالح حتى", "Valid until", "Geçerlilik") + ": " + ltr(valid)))
}

// ---------- الإشعار الدائن والمدين ----------
/** original: الفاتورة الأصلية من القائمة، و credits مجموع إشعاراتها الدائنة */
fun notePaper(d: Doc, original: Doc?, credits: Double, g: Lang): Paper {
    val cr = d.str("note") == "cr"; val cu = curOf(d); val amt = Math.abs(d.num("t")); val b = ArrayList<Block>()
    b += Facts(listOfNotNull(Fact(g.t("رقم الإشعار", "Note no.", "Belge no"), side(d.str("code"))), Fact(g.t("التاريخ", "Date", "Tarih"), side(d.str("date"))), Fact(g.t("العميل", "Customer", "Müşteri"), orDash(d.str("rcv"))), Fact(g.t("الفاتورة الأصلية", "Original invoice", "Asıl fatura"), side(d.str("ref"))),
        fact(g.t("رقم الفاتورة الرسمية", "Official invoice no.", "Resmi fatura no"), ltr(d.str("refOff"))), fact(g.t("الشحنة", "Shipment", "Sevkiyat"), ltr(d.str("ship"))), Fact(g.t("السبب", "Reason", "Neden"), orDash(d.str("reason")), 2)))
    b += Cards(listOf(Card(if (cr) g.t("قيمة التخفيض على العميل", "Reduction in customer balance", "Müşteri bakiyesinde azalış") else g.t("قيمة الزيادة على العميل", "Increase in customer balance", "Müşteri bakiyesinde artış"), money(amt, cu), Shade.DUE)))
    if (cr && original != null) b += Table(listOf(g.t("الفاتورة الأصلية", "Original invoice", "Asıl fatura"), g.t("الإجمالي", "Total", "Toplam"), g.t("مجموع الإشعارات الدائنة", "Total credit notes", "Toplam alacak dekontu"), g.t("الصافي بعد الإشعارات", "Net after credits", "Net tutar")),
        listOf(Row(listOf(Cell(ltr(d.str("ref"))), Cell(money(original.num("t"), cu)), Cell(money(credits, cu)), Cell(money(original.num("t") - credits, cu), bold = true)))), listOf(1f, 1f, 1.2f, 1.2f), lead = -1)
    val t = if (cr) w3("إشعار دائن", "Credit note", "Alacak dekontu") else w3("إشعار مدين", "Debit note", "Borç dekontu")
    return Paper(if (cr) "CREDIT NOTE" else "DEBIT NOTE", g.t(t), g, b, g.l("هذه وثيقة تجارية معدِّلة للفاتورة المذكورة. أي أثر رسمي أو ضريبي يُعالَج في البرنامج الرسمي.", "This is a commercial document adjusting the invoice above. Any official or tax effect is handled in the official system.", "Bu belge yukarıdaki faturayı düzenleyen ticari bir belgedir. Resmî veya vergisel etki resmî sistemde işlenir."),
        "${d.str("code")} - ${d.str("rcv")}", g.w(t.first, t.second, t.third) + " ${ltr(d.str("code"))}\n" + money(amt, cu) + " · " + ltr(d.str("ref")), mark = if (d.str("st") == "void") Mark(g.l("ملغى", "VOID", "İPTAL"), MarkTone.RED) else null)
}

// ---------- كشف حساب العميل ----------
fun statementPaper(a: Account, ledger: Ledger, today: String, g: Lang): Paper {
    val c = a.customer; val sums = balances(a); val b = ArrayList<Block>()
    b += Facts(listOfNotNull(Fact(g.t("العميل", "Customer", "Müşteri"), c.str("name")), fact(g.t("كود العميل", "Customer code", "Müşteri kodu"), ltr(c.str("code"))), fact(g.t("هاتف", "Phone", "Telefon"), ltr(c.str("phone"))), Fact(g.t("تاريخ الإصدار", "Issued", "Düzenleme tarihi"), ltr(today)), fact(g.t("العنوان", "Address", "Adres"), c.str("addr"), 2)))
    if (sums.isEmpty()) b += Para(g.l("لا توجد حركات", "No records", "Kayıt yok"), style = Style.SMALL)
    for ((cu, m) in sums) b += Cards(listOfNotNull(Card(g.t("إجمالي الفواتير", "Total invoiced", "Toplam fatura"), amount(m.invoiced), tail = "($cu)"), Card(g.t("المدفوع", "Paid", "Ödenen"), amount(m.paid)), if (m.credit > .004) Card(g.t("دفعات غير موزعة", "Unallocated payments", "Dağıtılmamış ödemeler"), amount(m.credit)) else null,
        Card(if (m.due < -.004) g.t("رصيد دائن للعميل", "Credit balance", "Müşteri alacağı") else g.t("الرصيد المستحق", "Balance due", "Kalan bakiye"), money(Math.abs(m.due), cu), Shade.DUE)))
    for (cu in sums.keys) {
        val e = movements(a, cu, g); if (e.isEmpty()) continue
        b += Heading(g.t("كشف الحركة", "Statement of movements", "Hesap hareketleri"), "($cu)")
        b += Table(listOf(g.t("التاريخ", "Date", "Tarih"), g.t("الرقم", "No.", "No"), g.t("البيان", "Description", "Açıklama"), g.t("مدين", "Debit", "Borç"), g.t("دائن", "Credit", "Alacak"), g.t("الرصيد", "Balance", "Bakiye")),
            e.map { x -> Row(listOf(Cell(ltr(x.date)), Cell(ltr(x.code)), Cell(x.desc, x.sub), Cell(if (x.debit == 0.0) "" else amount(x.debit)), Cell(if (x.credit == 0.0) "" else amount(x.credit)), Cell(if (x.muted) "" else amount(x.balance), bold = true)), x.muted, x.void) }, listOf(1.15f, 1.1f, 3.6f, 1.15f, 1.15f, 1.25f), lead = 2)
    }
    b += Para("${g.l("الفواتير", "Invoices", "Faturalar")}: ${a.invoices.size} · ${g.l("الوصولات المستلمة", "Receipts", "Makbuzlar")}: ${a.receipts.size} · ${g.l("الحمولات", "Consignments", "Yükler")}: ${a.cargo.size}", style = Style.SMALL)
    if (a.cargo.isNotEmpty()) {
        b += Heading(g.t("الحمولات", "Consignments", "Yükler"))
        b += Table(listOf(g.t("الشحنة", "Shipment", "Sevkiyat"), g.t("الحالة", "Status", "Durum"), g.t("البضاعة", "Goods", "Mal"), g.t("الطرود", "Packages", "Koli"), Tx("CBM"), g.t("المسلَّم", "Delivered", "Teslim"), g.t("الفواتير", "Invoices", "Faturalar"), g.t("الشحن", "Freight", "Navlun")), a.cargo.map { x ->
            val pk = x.cargo.str("pk").ifEmpty { "0" }; val inv = ledger.ofCargo(x.ship, x.cargo).filter(ledger::live).joinToString("، ") { it.str("code") }; val fr = if (x.ship.num("freight") == 0.0) null else freightShares(x.ship).getOrNull(cargoOf(x.ship).indexOfFirst { it === x.cargo || it.str("id") == x.cargo.str("id") })
            Row(listOf(Cell(ltr(x.ship.str("code"))), Cell(STAGES[rawStage(x.ship)]!!.let { g.w(it.first, it.second, it.third) }), Cell(x.cargo.str("goods").ifEmpty { "—" }), Cell(pk), Cell(x.cargo.str("cbm").ifEmpty { "—" }), Cell(ltr("${plain(deliveredPk(x.cargo))}/$pk")), Cell(if (inv.isEmpty()) "—" else ltr(inv)), Cell(if (fr == null) "—" else money(fr, x.ship.str("cur"))))) },
            listOf(1.1f, 1.2f, 2f, .8f, .8f, 1f, 1.5f, 1.3f), lead = 2)
    }
    val due = sums.filter { it.value.due > .004 }
    return Paper("STATEMENT", g.t("كشف حساب", "Account statement", "Hesap ekstresi"), g, b, g.l("لا تشمل المسودات", "Drafts excluded", "Taslaklar hariç"), g.w("كشف حساب", "Account statement", "Hesap ekstresi") + " - ${c.str("name")}",
        g.w("كشف حساب", "Account statement", "Hesap ekstresi") + ": ${c.str("name")}\n" + (if (due.isEmpty()) g.w("لا رصيد مستحق", "No balance due", "Ödenecek bakiye yok") else g.w("الرصيد المستحق", "Balance due", "Kalan bakiye") + ": " + due.entries.joinToString(" + ") { money(it.value.due, it.key) }), stamp = false)
}

// ---------- أوراق الشحنة ----------
fun deliveryPaper(sh: Doc, c: Doc, no: String, g: Lang): Paper {
    val dl = c.docs("dl"); val at = dl.indexOfFirst { it.str("no") == no }; val d = dl[at]; val all = c.num("pk"); val done = dl.take(at + 1).sumOf { it.num("pk") }; val b = ArrayList<Block>()
    b += Facts(listOf(Fact(Tx(g.w("رقم الوصل", "Receipt number", "Makbuz numarası")), side(no)), Fact(Tx(g.w("التاريخ", "Date", "Tarih")), side(d.str("date"))), Fact(Tx(g.w("الشحنة", "Shipment", "Sevkiyat")), side(sh.str("code"))), Fact(Tx(g.w("العميل", "Customer", "Müşteri")), orDash(c.str("cust")), 2), Fact(Tx(g.w("البوليصة", "Bill of lading", "Konşimento")), side(sh.str("bl"))),
        Fact(Tx(g.w("المسار", "Route", "Güzergâh")), routeText(sh, g), 2), Fact(Tx(g.w("الحاوية", "Container", "Konteyner")), side(sh.str("cont")))))
    b += Table(listOf(Tx(g.w("البضاعة", "Goods", "Mal")), Tx(g.w("الطرود المسلَّمة الآن", "Packages delivered now", "Şimdi teslim edilen koliler")), Tx(g.w("المسلَّم حتى الآن", "Delivered so far", "Şimdiye kadar teslim edilen")), Tx(g.w("المتبقي", "Remaining", "Kalan"))),
        listOf(Row(listOf(Cell(c.str("goods").ifEmpty { "—" }), Cell(plain(d.num("pk")), bold = true), Cell("${plain(done)} ${g.w("من", "of", "/")} ${plain(all)}"), Cell(plain(maxOf(0.0, all - done)))))), listOf(2.2f, 1.2f, 1.2f, 1f))
    b += Facts(listOfNotNull(Fact(Tx(g.w("اسم المستلم", "Consignee name", "Alıcı adı")), orDash(d.str("by")), 2), Fact(Tx(g.w("الهوية / الهاتف", "ID / phone", "Kimlik / telefon")), side(d.str("idn"))), fact(Tx(g.w("المبلغ المقبوض", "Collected amount", "Tahsil edilen tutar")), ltr(d.str("paid"))), fact(Tx(g.w("ملاحظة", "Note", "Not")), d.str("note"), 2)))
    b += Para(g.w("أقرّ المستلم بأنه استلم الطرود المذكورة أعلاه بحالة جيدة.", "The consignee acknowledges receiving the above packages in good condition.", "Alıcı, yukarıda belirtilen kolileri sağlam teslim aldığını kabul eder."), style = Style.SMALL)
    b += Boxes(listOf(g.w("توقيع المستلم", "Consignee's signature", "Alıcının imzası"), g.w("توقيع وختم الشركة", "Company signature and stamp", "Şirket imzası ve kaşesi")))
    return Paper("DELIVERY RECEIPT", Tx(g.w("وصل تسليم بضاعة", "Goods delivery receipt", "Mal teslim makbuzu")), g, b, g.w("وصل تسليم صادر عن شحنة مشتركة، ولا يتضمن بيانات عملاء آخرين.", "A delivery receipt issued from a shared shipment; it does not include other customers' data.", "Ortak bir sevkiyattan düzenlenen teslim makbuzu; diğer müşterilerin verilerini içermez."),
        g.w("وصل تسليم", "Delivery receipt", "Teslim makbuzu") + " $no - ${c.str("cust")}", g.w("وصل تسليم", "Delivery receipt", "Teslim makbuzu") + " ${ltr(no)}\n" + g.w("الشحنة", "Shipment", "Sevkiyat") + " ${ltr(sh.str("code"))} · ${plain(d.num("pk"))} " + g.w("طرد", "packages", "koli"))
}

/** ورقة حالة ترسَل للعميل: بلا أي بيانات مالية ولا بيانات عملاء آخرين */
fun statusPaper(sh: Doc, c: Doc, today: String, g: Lang): Paper {
    val st = rawStage(sh); val keys = STAGES.keys.toList(); val at = keys.indexOf(st); val pk = c.num("pk"); val done = deliveredPk(c); val dl = c.docs("dl"); val b = ArrayList<Block>(); fun x(a: String, e: String, t: String) = Tx(g.w(a, e, t))
    fun stage(k: String) = STAGES.getValue(k).let { g.w(it.first, it.second, it.third) }
    b += Facts(listOf(Fact(x("العميل", "Customer", "Müşteri"), orDash(c.str("cust"))), Fact(x("رقم الشحنة", "Shipment number", "Sevkiyat numarası"), side(sh.str("code"))), Fact(x("تاريخ الورقة", "Document date", "Belge tarihi"), ltr(today)), Fact(x("طريقة الشحن", "Shipping method", "Sevkiyat yöntemi"), MODE[sh.str("mode")]?.let { g.w(it.first, it.second, it.third) } ?: "—"),
        Fact(x("البوليصة", "Bill of lading", "Konşimento"), side(sh.str("bl"))), Fact(x("الحاوية", "Container", "Konteyner"), side(sh.str("cont"))), Fact(x("المسار", "Route", "Güzergâh"), routeText(sh, g), 2), Fact(x("الناقل", "Carrier", "Taşıyıcı"), orDash(sh.str("car"))), Fact(x("طرود حمولتك", "Your consignment packages", "Yükünüzün kolileri"), if (pk == 0.0) "—" else plain(pk)),
        Fact(x("حجم حمولتك (م³)", "Your consignment volume (m³)", "Yükünüzün hacmi (m³)"), orDash(c.str("cbm"))), Fact(x("وزن حمولتك (كغ)", "Your consignment weight (kg)", "Yükünüzün ağırlığı (kg)"), orDash(c.str("kg"))), Fact(x("البضاعة", "Goods", "Mal"), orDash(c.str("goods")), 2)))
    b += Cards(listOf(Card(x("حالة الشحنة", "Shipment status", "Sevkiyat durumu"), stage(st)), Card(x("الوصول المتوقع", "Expected arrival", "Beklenen varış"), sh.str("eta").let { if (it.isEmpty()) g.w("يُحدَّد لاحقاً", "To be determined later", "Daha sonra belirlenecek") else ltr(it) }), Card(x("تسليم حمولتك", "Delivery of your consignment", "Yükünüzün teslimi"), "${plain(done)} ${g.w("من", "of", "/")} ${plain(pk)} ${g.w("طرد", "packages", "koli")}", Shade.TEAL)))
    b += Heading(x("مراحل الشحنة", "Shipment stages", "Sevkiyat aşamaları")); val hist = sh.docs("hist"); val ok = "✓ " + g.w("تمّت", "Done", "Tamam")
    b += Table(listOf(x("المرحلة", "Stage", "Aşama"), x("التاريخ", "Date", "Tarih"), x("الحالة", "Status", "Durum")), keys.take(4).mapIndexed { i, k -> Row(listOf(Cell(stage(k)), Cell(side(hist.firstOrNull { it.str("st") == k }?.str("date").orEmpty())), if (i == at) Cell(g.w("المرحلة الحالية", "Current stage", "Mevcut aşama"), bold = true) else Cell(if (i < at || st == "dn") ok else g.w("قادمة", "Upcoming", "Gelecek")))) } +
        Row(listOf(Cell(g.w("تسليم حمولتك لك", "Delivery of your consignment to you", "Yükünüzün size teslimi")), Cell(side(dl.lastOrNull()?.str("date").orEmpty())), if (fullyDelivered(c)) Cell("✓ " + g.w("تمّ", "Done", "Tamam")) else if (done > 0) Cell(g.w("تسليم جزئي", "Partial delivery", "Kısmi teslimat"), bold = true) else Cell(g.w("يُحدَّد الموعد بعد التخليص", "Date set after clearance", "Tarih gümrükten sonra belirlenir")))), listOf(1.6f, 1f, 1.4f))
    if (dl.isNotEmpty()) { b += Heading(x("عمليات التسليم", "Deliveries", "Teslimatlar")); b += Table(listOf(x("الوصل", "Receipt", "Makbuz"), x("التاريخ", "Date", "Tarih"), x("الطرود", "Packages", "Koliler"), x("المستلم", "Consignee", "Alıcı")), dl.map { Row(listOf(Cell(ltr(it.str("no"))), Cell(ltr(it.str("date"))), Cell(plain(it.num("pk"))), Cell(it.str("by")))) }, listOf(1f, 1f, .8f, 1.6f)) }
    return Paper("SHIPMENT STATUS", x("ورقة حالة الشحنة", "Shipment status sheet", "Sevkiyat durum sayfası"), g, b, g.w("لأي استفسار عن شحنتك اذكر رقم الشحنة", "For any inquiry about your shipment, quote the shipment number", "Sevkiyatınızla ilgili her soruda sevkiyat numarasını belirtin") + " ${ltr(sh.str("code"))}.\n" +
        g.w("هذه الورقة لعرض حالة الشحنة فقط ولا تتضمن أي بيانات مالية. الشحنة مشتركة مع عملاء آخرين ولا تظهر بياناتهم هنا.", "This sheet only shows the shipment status and contains no financial data. The shipment is shared with other customers and their data does not appear here.", "Bu sayfa yalnızca sevkiyat durumunu gösterir ve mali veri içermez. Sevkiyat diğer müşterilerle ortaktır ve onların verileri burada görünmez."),
        g.w("حالة الشحنة", "Shipment status", "Sevkiyat durumu") + " ${sh.str("code")} - ${c.str("cust")}", g.w("حالة الشحنة", "Shipment status", "Sevkiyat durumu") + " ${ltr(sh.str("code"))}: ${stage(st)}" + (if (sh.str("eta").isEmpty() || at >= 2) "" else "\n" + g.w("الوصول المتوقع", "Expected arrival", "Beklenen varış") + ": " + ltr(sh.str("eta"))))
}

// ---------- رسائل واتساب ----------
/** كلمات الرسالة بلغة الواجهة كما في الموقع، والبيانات كما هي */
typealias Say = (String) -> String
internal fun wh(v: Double, d: Int = 3) = java.text.DecimalFormat("#,##0" + if (d > 0) "." + "#".repeat(d) else "", java.text.DecimalFormatSymbols(java.util.Locale.US)).apply { roundingMode = RoundingMode.HALF_UP }.format(v)
private class Msg(private val t: Say, first: String) { private val l = arrayListOf(first); fun add(k: String, v: String) { if (v.isNotBlank()) l += "${t(k)}: ${v.trim()}" }; override fun toString() = l.joinToString("\n") }
/** المستحقات كلمةً دون أرقام، لأن الرسالة قد تصل لغير صاحبها */
fun loadPayWord(r: Doc): String { val p = r.num("pr"); val d = r.num("pd"); return if (p <= 0) "" else if (d <= 0) "غير مدفوعة" else if (d >= p - .005) "مدفوعة بالكامل" else "مدفوع جزء والمتبقي جزء" }
private fun shipLine(sh: Doc, c: Doc?, t: Say): String {
    val done = c?.let(::deliveredPk) ?: 0.0
    return "${t(stageOf(sh).let { if (it == Stage.SETTLING) "تخليص الذمم المالية" else it.label })} — ${t("الشحنة")} ${sh.str("code")}" + if (c == null || done <= 0) "" else if (fullyDelivered(c)) " — ${t("سُلّمت بالكامل")}" else " — ${t("سُلّمت جزئياً")} (${wh(done, 0)} / ${wh(c.num("pk"), 0)} ${t("طرد")})"
}
fun loadMessage(r: Doc, ships: Map<String, Doc>, customers: Customers, at: Pair<Doc, Doc>? = null, t: Say = { it }): String {
    val sum = loadTotals(r.docs("lines")); val c = customers.find(r.str("cu")) ?: customers.byCode(r.str("cu")); val code = c?.str("code").orEmpty().ifEmpty { r.str("cc") }; val sh = loadedIn(r, ships)?.let { ships[it] }
    val m = Msg(t, "${t("حمولة")} ${r.str("code")}"); m.add("الحالة", at?.let { shipLine(it.first, it.second, t) } ?: if (sh == null) t("في المستودع") else shipLine(sh, cargoOf(sh).firstOrNull { it.str("wid") == r.str("id") }, t))
    m.add("المرسل", r.str("cu") + if (code.isEmpty()) "" else " — ${t("كود العميل")}: $code"); m.add("المستلم", r.str("rcN")); m.add("هاتف المستلم", r.str("rcP")); m.add("المدينة / الدولة", r.str("rcC")); m.add("عنوان المستلم", r.str("rcA")); m.add("البضاعة", r.str("goods"))
    val units = r.docs("lines").filter { it.num("n") != 0.0 }.joinToString(t("،") + " ") { t("${wh(it.num("n"), 0)} ${it.str("u").ifEmpty { "قطعة" }}") }
    m.add("عدد القطع", wh(sum.pk, 0) + if (units.isEmpty()) "" else " ($units)"); m.add("الوزن الإجمالي", "${wh(sum.kg, 1)} ${t("كغ")}"); m.add("الحجم", "${wh(sum.cbm)} ${t("م³")}"); m.add("ملاحظات", r.str("nt")); m.add("المستحقات", t(loadPayWord(r)))
    return m.toString()
}
fun cargoMessage(sh: Doc, c: Doc, loads: Map<String, Doc>, ships: Map<String, Doc>, customers: Customers, t: Say = { it }): String {
    loads[c.str("wid")]?.let { return loadMessage(it, ships, customers, sh to c, t) }
    val cu = customers.find(c.str("cust")) ?: customers.byCode(c.str("cust")); val code = cu?.str("code").orEmpty().ifEmpty { c.str("wcc") }
    val m = Msg(t, "${t("حمولة")} ${c.str("wcode").ifEmpty { c.str("cust") }}"); m.add("الحالة", shipLine(sh, c, t)); m.add("المرسل", c.str("snN").ifEmpty { c.str("cust") } + if (code.isEmpty()) "" else " — ${t("كود العميل")}: $code")
    m.add("المستلم", c.str("rcN")); m.add("هاتف المستلم", c.str("rcP")); m.add("المدينة / الدولة", c.str("rcC")); m.add("عنوان المستلم", c.str("rcA")); m.add("البضاعة", c.str("goods"))
    m.add("عدد القطع", if (c.str("pk").isEmpty()) "" else wh(c.num("pk"), 0)); m.add("الوزن الإجمالي", if (c.str("kg").isEmpty()) "" else "${wh(c.num("kg"), 1)} ${t("كغ")}"); m.add("الحجم", if (c.str("cbm").isEmpty()) "" else "${wh(c.num("cbm"))} ${t("م³")}"); m.add("ملاحظات", c.str("nt"))
    return m.toString()
}
