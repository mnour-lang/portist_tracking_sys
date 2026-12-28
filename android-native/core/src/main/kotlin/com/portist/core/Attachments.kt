package com.portist.core

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Base64
import kotlin.math.abs

/*
 * مستندات الحمولات والشحنات: فاتورة البضاعة، البيان الجمركي، بوليصة الشحن… كل مستند ملف PDF أو صورة، مع رقمه وتاريخه إن كُتبا.
 * صاحبها على الخادم (lib/docs.js) حمولة المستودع نفسها أينما كانت، فتبقى معها في الشحنة وحين تعود منها.
 * داخلية: لا تصل إلى العميل ولا إلى من ليس معه إلا «تسجيل التسليم». القاعدة على الخادم، وهنا ما يظهر من الأزرار فقط.
 */

/** بترتيب الموقع والخادم */
enum class AttachKind(val key: String, val label: String) {
    GOODS("inv", "فاتورة البضاعة"), CUSTOMS("dec", "البيان الجمركي"), PACKING("pl", "قائمة التعبئة"), LADING("bl", "بوليصة الشحن"), ORIGIN("coo", "شهادة المنشأ"), OTHER("oth", "مستند آخر");
    companion object {
        fun of(k: String) = entries.firstOrNull { it.key == k } ?: OTHER
        /** ما يُحدَّد مطلوباً: المستند الآخر لا اسم له يُعرف به */
        val asked get() = entries - OTHER
    }
}
fun kindsText(l: Collection<AttachKind>) = l.joinToString("، ") { it.label }
private fun kinds(d: Doc) = d.strs("k").mapNotNull { k -> AttachKind.entries.firstOrNull { it.key == k } }

/** cid فارغ: للشحنة كلها */
class Attachment(val d: Doc) {
    val id get() = d.str("id"); val cid get() = d.str("cid"); val kind get() = AttachKind.of(d.str("k")); val title get() = d.str("t"); val no get() = d.str("no"); val date get() = d.str("date")
    val by get() = d.str("by"); val ts get() = d.long("ts"); val size get() = d.long("size"); val parts get() = maxOf(1, d.num("parts").toInt()); val mime get() = d.str("mime"); val pdf get() = mime == PDF
    val ext get() = when (mime) { PDF -> ".pdf"; "image/png" -> ".png"; else -> ".jpg" }
    /** ما كتبه صاحبه اسماً للمستند يسبق اسم نوعه */
    val label get() = if (kind == AttachKind.OTHER && title.isNotEmpty()) own(title) else kind.label
    companion object { const val PDF = "application/pdf" }
}

/** مستندات شحنة بحمولاتها، أو حمولات المستودع كلها. need: ما حُدّد مطلوباً لكل منها */
class Attachments(val items: List<Attachment> = emptyList(), val need: Map<String, List<AttachKind>> = emptyMap()) {
    fun of(cid: String) = items.filter { it.cid == cid }
    /** x: وصل الآن من هذا الجوال، فيظهر قبل أن تُجلب القائمة من جديد */
    fun with(x: Attachment) = Attachments(items.filter { it.id != x.id } + x, need)
    /** l: حُدّدت الآن مطلوبة من هذا الجوال */
    fun asking(cid: String, l: List<AttachKind>) = Attachments(items, if (l.isEmpty()) need - cid else need + (cid to l))
    fun lack(cid: String): List<AttachKind> { val have = of(cid).map { it.kind }.toSet(); return need[cid].orEmpty().filter { it !in have } }
}
/** مطلوب لم يُضف بعد، بمكانه الآن */
class Missing(val ship: String, val cid: String, val kinds: List<AttachKind>) {
    fun toDoc() = doc("ship" to ship, "cid" to cid, "k" to kinds.map { it.key })
    companion object { fun of(d: Doc) = Missing(d.str("ship"), d.str("cid"), kinds(d)) }
}

/**
 * صاحب المستندات كما يراه المستخدم: حمولة في شحنة أو في المستودع (ship = WH)، أو الشحنة كلها (cid فارغ).
 * load: رقمها في المستودع إن كان أصلها منه، وبه يُرسل المستند: فيصل ولو حُمّلت أو عادت قبل وصوله.
 */
class Holder(val ship: String, val cid: String, val load: String, val name: String, val code: String = "", val goods: String = "") {
    val key: Pair<String, String> get() = if (load.isNotEmpty()) "WH" to load else ship to cid
    val stock get() = load.isNotEmpty()
    /** كما يكتبه الموقع في سجل العمليات */
    val ref get() = if (ship == "WH") listOf(code, name).filter { it.isNotEmpty() }.joinToString(" · ") else ship + if (cid.isEmpty()) "" else " · $name"
}
fun holderOf(sh: Doc, c: Doc) = Holder(sh.str("code"), c.str("id"), c.str("wid"), c.str("cust"), c.str("wcode"), c.str("goods"))
fun holderOf(sh: Doc) = Holder(sh.str("code"), "", "", WHOLE)
/** حمولة في المستودع، أو استُلمت دون شبكة ولم تصل بعد (id رقمها المحجوز) */
fun holderOfLoad(r: Doc, id: String = r.str("id")) = Holder("WH", id, id, r.str("cu").trim(), r.str("code"), r.str("goods"))
const val WHOLE = "الشحنة كاملة"

/** stock: حمولة أصلها من المستودع، فلموظفه أن يرى مستنداتها ويضيف إليها */
fun User.seesAttachments(stock: Boolean) = !customer && (can("ship", "inv", "cost") || stock && can("wh"))
fun User.addsAttachments(stock: Boolean) = !customer && (can("ship") || stock && can("wh"))

/** الشحنة المقفلة لا يُطلب لها شيء بعد */
internal fun wants(sh: Doc) = !(posted(sh) && rawStage(sh) == "dn")
/** ما ينقص شحنة واحدة: اسم كل حمولة وما يلزمها */
fun lacking(sh: Doc, missing: List<Missing>): List<Pair<String, List<AttachKind>>> = if (!wants(sh)) emptyList() else missing.filter { it.ship == sh.str("code") }.let { l ->
    listOfNotNull(l.firstOrNull { it.cid.isEmpty() }?.let { WHOLE to it.kinds }) + cargoOf(sh).mapNotNull { c -> l.firstOrNull { it.cid == c.str("id") }?.let { c.str("cust").ifEmpty { "—" } to it.kinds } } }
fun lackText(x: Pair<String, List<AttachKind>>) = "${if (x.first == WHOLE) x.first else own(x.first)}: ${kindsText(x.second)}"

/** ship = WH: حمولات المستودع كلها، أو load وحدها */
suspend fun Portist.attachments(ship: String, load: String = ""): Attachments = api.call("dclist", "ship" to ship, "cid" to load).let { j -> Attachments(j.docs("items").map(::Attachment), j.docs("need").associate { it.str("cid") to kinds(it) }) }
suspend fun Portist.missingAttachments(): List<Missing> = api.call("dcmiss").docs("items").map(Missing::of).filter { it.kinds.isNotEmpty() }
/** محتوى الملف جزءاً بعد جزء: رد الخادم لا يتجاوز 4.5 ميغابايت */
suspend fun Portist.download(x: Attachment, to: OutputStream, step: (Int) -> Unit = {}) { for (n in 0 until x.parts) { to.write(Base64.getDecoder().decode(api.call("dcget", "id" to x.id, "n" to n).str("d"))); step(n + 1) } }
suspend fun Portist.saveAttachment(x: Attachment, kind: AttachKind, title: String, no: String, date: String, ref: String): Attachment {
    val n = Attachment(api.call("dcset", "id" to x.id, "cid" to x.cid, "k" to kind.key, "t" to if (kind == AttachKind.OTHER) title.trim() else "", "no" to no.trim(), "date" to date).obj("item")); log("تعديل مستند", named(ref, n)); return n
}
suspend fun Portist.deleteAttachment(x: Attachment, ref: String) { api.call("dcdel", "id" to x.id); log("حذف مستند", named(ref, x)) }
suspend fun Portist.askAttachments(h: Holder, l: Collection<AttachKind>) {
    val got = kinds(api.call("dcneed", "ship" to h.key.first, "cid" to h.key.second, "k" to l.map { it.key })); log("تحديد المستندات المطلوبة", h.ref + if (got.isEmpty()) "" else " · " + kindsText(got))
}
private fun named(ref: String, x: Attachment) = "$ref · ${if (x.kind == AttachKind.OTHER && x.title.isNotEmpty()) x.title else x.kind.label}${if (x.no.isEmpty()) "" else " ${x.no}"}"

// ---------- الرفع ----------
/** 15 ميغابايت على خمسة أجزاء، كما في الموقع */
const val ATTACH_MAX = 15_000_000L
private const val PART = 3_000_000
private fun File.part(n: Int): String = RandomAccessFile(this, "r").use { f -> val at = n * PART.toLong(); f.seek(at); val b = ByteArray(minOf(PART.toLong(), f.length() - at).toInt()); f.readFully(b); Base64.getEncoder().encodeToString(b) }
/**
 * يرسل مستنداً من قائمة الإرسال. إعادته بعد انقطاع لا تكرره، وتبدأ من أول جزء لم يصل (sent).
 * step: وصل هذا العدد من الأجزاء
 */
internal suspend fun Portist.upload(op: FieldOp, file: File, step: (Int) -> Unit): Attachment {
    val a = op.args; val size = file.length(); val parts = ((size + PART - 1) / PART).toInt()
    suspend fun put(from: Int): Doc { var r = EMPTY; for (n in from until parts) { r = api.call("dcadd", *listOf("ship", "cid", "k", "t", "no", "date", "name", "mime").map { it to a.str(it) }.toTypedArray(), "id" to op.id, "size" to size, "parts" to parts, "n" to n, "d" to file.part(n)); if ("item" in r) return r; step(n + 1) }; return r }
    // طال الانقطاع فمسح الخادم ما وصله من قبل: يُرسل كله
    var r = put(a.num("sent").toInt()); if ("item" !in r) r = put(0)
    if ("item" !in r) throw ApiException("لم يكتمل رفع المستند. أعد إرساله")
    return Attachment(r.obj("item")).also { log("إضافة مستند", named(a.str("ref"), it)) }
}

// ---------- صفحات مصوّرة في ملف PDF واحد ----------
class JpegSize(val w: Int, val h: Int, val colors: Int)
/** مقاس صورة JPEG وعدد ألوانها من ترويستها */
fun jpegSize(b: ByteArray): JpegSize? {
    fun u(i: Int) = b[i].toInt() and 255
    fun two(i: Int) = (u(i) shl 8) or u(i + 1)
    var i = 2
    while (i + 9 < b.size) {
        if (u(i) != 255) { i++; continue }; val m = u(i + 1); if (m == 255) { i++; continue }; if (m == 1 || m in 0xD0..0xD8) { i += 2; continue }
        if (m in 0xC0..0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) return JpegSize(two(i + 7), two(i + 5), u(i + 9))
        i += 2 + two(i + 2)
    }
    return null
}
/** toFixed(2) كما في JavaScript */
private fun fixed(x: Double) = (if (x < 0) "-" else "") + BigDecimal(abs(x)).setScale(2, RoundingMode.HALF_UP).toPlainString()
/** كل صورة صفحة A4 باتجاهها، كما هي دون إعادة ضغط. الملف نفسه الذي يصنعه الموقع بايتاً ببايت (pdfPages) */
fun pdfPages(pages: List<File>, to: OutputStream) {
    var n = 0L; val at = LongArray(3 + pages.size * 3)
    fun put(b: ByteArray) { to.write(b); n += b.size }
    fun put(s: String) = put(s.toByteArray())
    fun obj(i: Int, s: String) { at[i] = n; put("$i 0 obj\n$s") }
    put("%PDF-1.4\n%âãÏÓ\n"); obj(1, "<</Type/Catalog/Pages 2 0 R>>\nendobj\n"); obj(2, "<</Type/Pages/Kids[${pages.indices.joinToString(" ") { "${3 + it * 3} 0 R" }}]/Count ${pages.size}>>\nendobj\n")
    pages.forEachIndexed { i, f ->
        val b = f.readBytes(); val s = jpegSize(b) ?: throw ApiException("تعذر قراءة الصورة"); val o = 3 + i * 3; val pw = if (s.w > s.h) 842.0 else 595.0; val ph = if (s.w > s.h) 595.0 else 842.0
        val k = minOf(pw / s.w, ph / s.h); val w = s.w * k; val h = s.h * k; val c = "q ${fixed(w)} 0 0 ${fixed(h)} ${fixed((pw - w) / 2)} ${fixed((ph - h) / 2)} cm /I Do Q"
        obj(o, "<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${pw.toInt()} ${ph.toInt()}]/Resources<</XObject<</I ${o + 1} 0 R>>>>/Contents ${o + 2} 0 R>>\nendobj\n")
        obj(o + 1, "<</Type/XObject/Subtype/Image/Width ${s.w}/Height ${s.h}/ColorSpace/${if (s.colors == 1) "DeviceGray" else "DeviceRGB"}/BitsPerComponent 8/Filter/DCTDecode/Length ${b.size}>>\nstream\n"); put(b); put("\nendstream\nendobj\n")
        obj(o + 2, "<</Length ${c.length}>>\nstream\n$c\nendstream\nendobj\n")
    }
    val x = n; put("xref\n0 ${at.size}\n0000000000 65535 f \n${at.drop(1).joinToString("") { "${it.toString().padStart(10, '0')} 00000 n \n" }}trailer\n<</Size ${at.size}/Root 1 0 R>>\nstartxref\n$x\n%%EOF\n")
}
