package com.portist.core

import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/*
 * مستندات الخادم تُحفظ كاملةً (JSON)، لذلك نحتفظ بها كما هي ونعدّل الحقول المطلوبة فقط؛
 * أي حقل لا يعرفه التطبيق يعود إلى الخادم دون تغيير.
 */
typealias Doc = JsonObject

val EMPTY: Doc = JsonObject(emptyMap())

fun Doc.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
fun Doc.num(k: String): Double = parseNum(str(k))
fun Doc.long(k: String): Long = num(k).toLong()
fun Doc.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.contentOrNull == "1") } ?: false
fun Doc.obj(k: String): Doc = this[k] as? JsonObject ?: EMPTY
fun Doc.docs(k: String): List<Doc> = (this[k] as? JsonArray)?.filterIsInstance<JsonObject>() ?: emptyList()
fun Doc.strs(k: String): List<String> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

fun js(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is Boolean -> JsonPrimitive(v)
    is Double -> if (v == Math.rint(v) && Math.abs(v) < 1e15) JsonPrimitive(v.toLong()) else JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to js(it.value) })
    is Iterable<*> -> JsonArray(v.map { js(it) })
    else -> JsonPrimitive(v.toString())
}

fun doc(vararg p: Pair<String, Any?>): Doc = JsonObject(p.associate { it.first to js(it.second) })
fun Doc.with(vararg p: Pair<String, Any?>): Doc = JsonObject(this + p.associate { it.first to js(it.second) })
fun Doc.without(vararg k: String): Doc = JsonObject(this - k.toSet())

/** أرقام عربية/فارسية وفواصل → رقم لاتيني */
fun latinDigits(s: String): String = buildString {
    for (c in s) append(when (c) {
        in '٠'..'٩' -> '0' + (c - '٠'); in '۰'..'۹' -> '0' + (c - '۰'); '٫' -> '.'; else -> c
    })
}

private val NUM = Regex("^[+-]?\\d*\\.?\\d+(?:[eE][+-]?\\d+)?")
private val BLANKS = Regex("[\\s\u00A0\u202F']")
private val BY_COMMA = Regex("^-?\\d{1,3}(,\\d{3})+$")
private val ZERO_COMMA = Regex("^-?0+,\\d+$")
private val BY_DOT = Regex("^-?\\d{1,3}(\\.\\d{3}){2,}$")
/** قراءة الأرقام المكتوبة كما في الموقع (normNum): «12,5» تعني 12.5 و«0,025» تعني 0.025 و«1,250» تعني 1250 */
fun parseNum(s: String): Double {
    var t = latinDigits(s).replace('٬', ',').replace('،', ',').replace(BLANKS, "")
    val comma = ',' in t; val dot = '.' in t
    t = when {
        comma && dot -> if (t.lastIndexOf(',') > t.lastIndexOf('.')) t.replace(".", "").replace(',', '.') else t.replace(",", "")
        comma && ZERO_COMMA.matches(t) -> t.replace(',', '.')
        comma -> if (BY_COMMA.matches(t) || t.count { it == ',' } > 1) t.replace(",", "") else t.replace(',', '.')
        dot && BY_DOT.matches(t) -> t.replace(".", "")
        else -> t
    }
    return (NUM.find(t)?.value?.toDoubleOrNull() ?: 0.0).takeIf { it.isFinite() } ?: 0.0
}
/** الرقم نصاً بلا أصفار زائدة ولا صيغة أسية */
fun plain(v: Double): String = if (v == 0.0) "0" else BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
/**
 * الفاصلة أثناء الكتابة: «0,025» كسر دائماً وليست فاصل آلاف. وفي أسعار الصرف والنِّسب (rate) كل فاصلة كسر،
 * لأن «1,085» يورو تُقرأ وإلا 1085. ما حُفظ سابقاً يبقى يُقرأ كما في الموقع.
 */
fun typed(s: String, rate: Boolean = false): String {
    val t = latinDigits(s); val p = t.indexOfFirst { it == ',' || it == '،' }
    if (p < 0 || '.' in t) return s
    return if (rate || t.substring(0, p).trim().trimStart('-') == "0") t.replaceRange(p, p + 1, ".") else s
}
/** ما كتبه المستخدم في حقل رقمي بالصيغة التي تُحفظ على الخادم */
fun tidy(s: String): String = if (s.isBlank()) "" else plain(parseNum(s))

/** تقريب مطابق لـ Math.round(v*100)/100 في الموقع، حتى لا يختلف قرش بين الجهازين */
fun r2(v: Double): Double = Math.round(v * 100) / 100.0
fun r3(v: Double): Double = Math.round(v * 1000) / 1000.0

private fun df(p: String) = DecimalFormat(p, DecimalFormatSymbols(Locale.US))
fun qty(v: Double): String = df("#,##0.###").format(v)
/** العدد ومعدوده: مفرد ومثنى، ثم الجمع من 3 إلى 10، ثم التمييز المنصوب */
fun counted(n: Int, one: String, two: String, few: String, many: String) = when { n == 1 -> one; n == 2 -> two; n % 100 in 3..10 -> "${qty(n.toDouble())} $few"; else -> "${qty(n.toDouble())} $many" }
fun packsText(n: Double) = if (n % 1 != 0.0) "${qty(n)} طرد" else counted(n.toInt(), "طرد واحد", "طردان", "طرود", "طرداً")
/** «10 من 25 طرداً» */
fun ofPacks(some: Double, all: Double) = "${qty(some)} من ${if (all > 2) packsText(all) else qty(all)}"
fun piecesText(n: Double) = if (n % 1 != 0.0) "${qty(n)} قطعة" else counted(n.toInt(), "قطعة واحدة", "قطعتان", "قطع", "قطعة")
/** يُعزل اتجاه النص كي لا ينقلب الرقم والعملة داخل العربية */
fun money(v: Double, cur: String): String = "\u2066" + df("#,##0.00").format(r2(v) + 0.0) + (if (cur.isBlank()) "" else " $cur") + "\u2069"
fun ltr(s: String): String = if (s.isEmpty()) "" else "\u2066$s\u2069"

private val TASHKEEL = Regex("[\u064B-\u065F\u0640]")
private val ALEF = Regex("[أإآٱ]")
private val WS = Regex("\\s+")
/** توحيد الأسماء للمقارنة والبحث — مطابق لدالة nk في الموقع */
fun norm(s: String): String = s.replace(TASHKEEL, "").replace(ALEF, "ا").replace('ى', 'ي').replace('ة', 'ه').replace(WS, " ").trim().lowercase(Locale.ROOT)
