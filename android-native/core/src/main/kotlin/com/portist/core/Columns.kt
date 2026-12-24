package com.portist.core

/* تعديل أعمدة الفاتورة وقوالبها كما في الموقع (src/js/10-core-utils.js و 80-auth-users.js) */

val COLUMN_TYPES = listOf("num" to "رقم", "text" to "نص", "pct" to "نسبة من عمود آخر", "calc" to "معادلة بين عمودين")
val COLUMN_OPS = listOf("*" to "×", "%" to "% من", "+" to "+", "-" to "−", "/" to "÷")
/** قيمة ثابتة بدل عمود ثانٍ في المعادلة */
const val FIXED = "#"

fun newColumn(): Doc = doc("id" to "c${System.currentTimeMillis()}", "l" to Tongue.write("عمود جديد"), "t" to "num", "v" to 1, "s" to 0, "custom" to 1)
fun fullColumns(cols: List<Doc>): List<Doc> = cols.map { it.with("v" to 1) }
/** للعميل: الاسم والوزن والإجمالي فقط */
fun clientColumns(cols: List<Doc>): List<Doc> = cols.map { it.with("v" to if (it.str("id") in setOf("name", "w")) 1 else 0) }

/** العمود الظاهر يتخطى المخفية عند نقله، فكل نقلة تغيّر ترتيباً يُرى */
fun moveColumn(cols: List<Doc>, id: String, up: Boolean): List<Doc> {
    val i = cols.indexOfFirst { it.str("id") == id }; val st = if (up) -1 else 1; var j = i + st
    if (i < 0) return cols
    if (shown(cols[i])) while (j in cols.indices && !shown(cols[j])) j += st
    if (j !in cols.indices) return cols
    return cols.toMutableList().apply { add(j, removeAt(i)) }
}
/** تغيير نوع العمود يضبط ما يحتاجه النوع الجديد كي لا يبقى ناقصاً */
fun retype(cols: List<Doc>, id: String, type: String): List<Doc> {
    val other = cols.firstOrNull { it.str("id") != id && it.str("t") != "text" }?.str("id").orEmpty()
    return cols.map { c -> if (c.str("id") != id) c else when {
        type == "text" -> c.with("t" to type, "s" to 0)
        type == "calc" && c.str("a").isEmpty() -> c.with("t" to type, "a" to other, "o" to "*", "b" to FIXED, "bc" to 1)
        type == "pct" -> c.with("t" to type, "a" to c.str("a").let { a -> if (a == id || cols.none { it.str("id") == a }) other else a }, "bc" to "")
        else -> c.with("t" to type)
    } }
}
/** ما يمنع حفظ الأعمدة: معادلة أو نسبة بلا عمود صالح، أو تدور على نفسها */
fun columnProblem(cols: List<Doc>, c: Doc): String? {
    val ids = cols.filter { it.str("t") != "text" }.map { it.str("id") }.toSet(); val t = c.str("t")
    if (c.str("l").isBlank()) return "اكتب اسم العمود"
    if (t != "pct" && t != "calc") return null
    if (c.str("a") !in ids || (t == "calc" && c.str("b") != FIXED && c.str("b") !in ids)) return "اختر العمود الذي يُحسب منه"
    fun loops(id: String, seen: Set<String>): Boolean { val x = cols.firstOrNull { it.str("id") == id } ?: return false; if (id in seen) return true; return when (x.str("t")) { "pct" -> loops(x.str("a"), seen + id); "calc" -> loops(x.str("a"), seen + id) || (x.str("b") != FIXED && loops(x.str("b"), seen + id)); else -> false } }
    return if (loops(c.str("id"), emptySet())) "العمود يُحسب من نفسه، فتبقى قيمته صفراً" else null
}

suspend fun Portist.saveTemplate(name: String, cols: List<Doc>) {
    if (name.isBlank()) throw ApiException("اكتب اسم القالب")
    put(op("pst_tpl", name.trim(), cols)); log("حفظ قالب أعمدة", name.trim())
}
suspend fun Portist.deleteTemplate(name: String) { put(del("pst_tpl", name)); log("حذف قالب أعمدة", name) }

/** الختم المطبوع على المستندات: صورة PNG كاملة الترميز، أو فارغ لإعادة الختم الأصلي */
suspend fun Portist.saveStamp(png64: String) { put(op("pst_stamp", "", if (png64.isEmpty()) "" else "data:image/png;base64,$png64")); log(if (png64.isEmpty()) "إعادة الختم الأصلي" else "تغيير الختم", "") }
