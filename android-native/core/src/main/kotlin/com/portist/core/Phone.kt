package com.portist.core

/* أرقام واتساب: يلزمها رمز الدولة، والأرقام في السجلات مكتوبة بطرق مختلفة */

/** رمز الدولة، واسمها، وأطوال الرقم كاملاً مع رمزه */
class Dial(val code: String, val name: String, val size: IntRange)
val DIALS = listOf(
    Dial("90", "تركيا", 12..12), Dial("963", "سوريا", 11..12), Dial("86", "الصين", 13..13), Dial("964", "العراق", 12..13), Dial("962", "الأردن", 11..12), Dial("961", "لبنان", 10..11), Dial("966", "السعودية", 12..12), Dial("971", "الإمارات", 11..12),
    Dial("965", "الكويت", 11..11), Dial("974", "قطر", 11..11), Dial("973", "البحرين", 11..11), Dial("968", "عُمان", 11..11), Dial("967", "اليمن", 11..12), Dial("970", "فلسطين", 11..12), Dial("20", "مصر", 11..12), Dial("218", "ليبيا", 11..12), Dial("216", "تونس", 11..11), Dial("213", "الجزائر", 11..12), Dial("212", "المغرب", 12..12), Dial("249", "السودان", 12..12),
    Dial("49", "ألمانيا", 11..13), Dial("44", "بريطانيا", 12..12), Dial("7", "روسيا", 11..11), Dial("380", "أوكرانيا", 12..12), Dial("995", "جورجيا", 12..12), Dial("994", "أذربيجان", 12..12), Dial("98", "إيران", 12..12), Dial("1", "أمريكا وكندا", 11..11))
/** أطول رمز يبدأ به الرقم */
private fun dialOf(n: String) = DIALS.filter { n.startsWith(it.code) }.maxByOrNull { it.code.length }

private val CUT = Regex("[,،;؛/\\\\|\\n]")
/** مكان أول رقم في الخانة: يكتب بعضهم رقمين تفصل بينهما فاصلة أو شرطة مائلة */
private fun firstRange(raw: String): IntRange {
    val l = ArrayList<IntRange>(); var from = 0; for (m in CUT.findAll(raw)) { l += from until m.range.first; from = m.range.last + 1 }; l += from until raw.length
    fun digits(r: IntRange) = raw.substring(r).count(Char::isDigit)
    val r = l.firstOrNull { digits(it) >= 7 } ?: l.firstOrNull { digits(it) > 0 } ?: return IntRange.EMPTY
    var a = r.first; var b = r.last; while (a < b && raw[a].isWhitespace()) a++; while (b > a && raw[b].isWhitespace()) b--; return a..b
}
fun firstPhone(raw: String): String = firstRange(raw).let { if (it.isEmpty()) "" else latinDigits(raw.substring(it)) }
/** يضع الرقم الكامل مكان الناقص، ويبقى ما كُتب بجانبه */
fun withPhone(raw: String, full: String): String = firstRange(raw).let { if (it.isEmpty()) full else raw.replaceRange(it, full) }
/** ما يُكتب بعد رمز الدولة: بلا رموز ولا أصفار في أوله */
fun localPhone(raw: String): String = firstPhone(raw).filter(Char::isDigit).trimStart('0')

/** الرقم كاملاً كما يطلبه واتساب: رمز الدولة ثم الرقم، أرقاماً فقط. null: رمز الدولة ناقص أو لا يُعرف يقيناً */
fun fullPhone(raw: String): String? {
    val p = firstPhone(raw); val d = p.filter(Char::isDigit); val plus = p.trimStart('(', ' ').startsWith("+"); val zeros = d.startsWith("00")
    if (plus || zeros) return joinPhone("", d.trimStart('0')).takeIf { it.length in 8..15 }
    if (d.startsWith("0")) return null
    // بلا علامة: يُقبل إن بدأ برمز معروف وكان طوله طول رقم كامل. ما يبدأ بـ1 يلتبس برقم صيني أو مصري
    return dialOf(d)?.takeIf { it.code != "1" && it.code != "7" && d.length in it.size && d.length > 10 }?.let { d }
}
/** يصل الرمز بالرقم، ويحذف الصفر المحلي إن كُتب بينهما: 90 مع 0532 */
fun joinPhone(code: String, local: String): String { val c = code.filter(Char::isDigit); val n = local.filter(Char::isDigit)
    if (c.isNotEmpty()) return c + n.trimStart('0')
    val x = dialOf(n) ?: return n; return x.code + n.substring(x.code.length).trimStart('0') }
/** أقرب رمز لرقم محلي من أوله وطوله. usual: أكثر الرموز استعمالاً عند بقية العملاء */
fun guessDial(raw: String, usual: String = ""): String { val n = localPhone(raw); val a = n.firstOrNull()
    return when { n.length == 10 && a == '5' -> "90"; n.length == 9 && a == '9' -> "963"; n.length == 10 && a == '7' -> "964"; n.length == 9 && a == '7' -> "962"; n.length == 10 && a == '1' -> "20"; n.length == 11 && a == '1' -> "86"; n.length == 9 && a == '5' -> "966"; else -> usual.ifEmpty { "90" } } }
/** أكثر رموز الدول استعمالاً في أرقام كاملة */
fun usualDial(phones: Iterable<String>): String = phones.mapNotNull { p -> fullPhone(p)?.let { dialOf(it)?.code } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
