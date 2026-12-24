package com.portist.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.portist.core.*

private val SIGNS = listOf("1" to "يُجمع", "-1" to "يُطرح", "0" to "لا يدخل")
private fun nameOf(cols: List<Doc>, id: String) = cols.firstOrNull { it.str("id") == id }?.str("l") ?: "؟"
/** نوع العمود وأثره في الإجمالي بسطر واحد: «الكمية × سعر الوحدة، يُجمع» */
private fun about(cols: List<Doc>, c: Doc): String {
    val how = when (c.str("t")) { "text" -> "نص"; "pct" -> "نسبة من ${term(nameOf(cols, c.str("a")))}"; "calc" -> "${term(nameOf(cols, c.str("a")))} ${COLUMN_OPS.firstOrNull { it.first == c.str("o") }?.second ?: "÷"} ${if (c.str("b") == FIXED) ltr(plain(c.num("bc"))) else term(nameOf(cols, c.str("b")))}"; else -> "رقم" }
    return if (c.str("t") == "text") how else "$how، ${SIGNS.firstOrNull { it.first == plain(c.num("s")) }?.second ?: "لا يدخل"}${if (c.num("s") == 0.0) " في الإجمالي" else ""}"
}

/** أعمدة الفاتورة وقوالبها: ما يُطبع، وترتيبه، ومعادلاته */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun ColumnsSheet(model: AppModel, cols: List<Doc>, saved: Map<String, List<Doc>>, close: () -> Unit, set: (List<Doc>) -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
    var edit by rememberSaveable { mutableStateOf("") }; var sort by rememberSaveable { mutableStateOf(false) }; var name by rememberSaveable { mutableStateOf("") }; var del by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }
    val now = cols.firstOrNull { it.str("id") == edit }
    Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
        if (now != null) { ColumnEditor(cols, now, { edit = "" }, set); return@Column }
        Column { Text("أعمدة الفاتورة", style = MaterialTheme.typography.titleLarge); Muted("العمود المخفي لا يُطبع ولا يدخل في الإجمالي.") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("كمية وسعر" to { quickColumns() }, "شحن وجمارك" to { defaultColumns() }, "مبسطة للعميل" to { clientColumns(cols) }, "كل الأعمدة" to { fullColumns(cols) }).forEach { (n, c) -> SuggestionChip({ set(c()) }, { Text(n) }) } }
        Column {
            Head("الأعمدة", action = if (sort) "تم الترتيب" else "ترتيب") { sort = !sort }
            cols.forEach { c -> val id = c.str("id"); val l = c.str("l")
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(!sort, "تعديل العمود ${term(l)}") { edit = id }.padding(vertical = 6.dp)) { Text(l, color = if (shown(c)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant); Muted(about(cols, c)) }
                    if (sort) { IconButton({ set(moveColumn(cols, id, true)) }) { Icon(Icons.Outlined.KeyboardArrowUp, "نقل ${term(l)} لأعلى") }; IconButton({ set(moveColumn(cols, id, false)) }) { Icon(Icons.Outlined.KeyboardArrowDown, "نقل ${term(l)} لأسفل") } }
                    else if (id != "name") Switch(shown(c), { v -> set(cols.map { if (it.str("id") == id) it.with("v" to if (v) 1 else 0) else it }) }, Modifier.semanticsLabel("إظهار ${term(l)}"))
                }
            }
            TextButton({ val n = newColumn(); set(cols + n); edit = n.str("id") }) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text("عمود جديد") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Head("القوالب المحفوظة")
            saved.filter { it.value.isNotEmpty() }.forEach { (n, c) -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(n, Modifier.weight(1f)); TextButton({ set(c) }) { Text("تطبيق") }; IconButton({ del = n }, enabled = !busy.value) { Icon(Icons.Outlined.DeleteOutline, "حذف القالب ${own(n)}") } } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("اسم القالب", name, { name = it }, Modifier.weight(1f)); val over = name.trim() in saved
                OutlinedButton({ val n = name.trim(); model.act(busy) { model.api.saveTemplate(n, cols); model.sync(); name = ""; model.say("حُفظ القالب «${own(n)}»") } }, Modifier.padding(top = 8.dp).heightIn(min = 56.dp), enabled = name.isNotBlank() && !busy.value, shape = MaterialTheme.shapes.medium) { Text(if (over) "استبدال" else "حفظ كقالب") }
            }
            Muted("القوالب مشتركة مع الموقع وكل المستخدمين.")
        }
        Button(close, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("تم") }
    }
    if (del.isNotEmpty()) Confirm("حذف القالب «${own(del)}»؟", "يُحذف لكل المستخدمين، ولا تتغير الفواتير التي استخدمته.", "حذف", true, { del = "" }) { val n = del; model.act(busy) { model.api.deleteTemplate(n); model.sync(); model.say("حُذف القالب") } }
}

@Composable private fun ColumnScope.ColumnEditor(cols: List<Doc>, c: Doc, back: () -> Unit, set: (List<Doc>) -> Unit) {
    val id = c.str("id"); val type = c.str("t"); val nums = cols.filter { it.str("t") != "text" && it.str("id") != id }.map { it.str("id") to it.str("l") }
    fun put(vararg x: Pair<String, Any?>) = set(cols.map { if (it.str("id") == id) it.with(*x) else it })
    androidx.activity.compose.BackHandler { back() }
    Row(verticalAlignment = Alignment.CenterVertically) { IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع إلى الأعمدة") }; Text(c.str("l").ifBlank { "عمود" }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge) }
    Field("الاسم", c.str("l"), { put("l" to it) })
    Pair2 { Field("بالإنجليزية", c.str("e"), { put("e" to it) }, Modifier.weight(1f)); Field("بالتركية", c.str("tr"), { put("tr" to it) }, Modifier.weight(1f)) }
    if (id != "name") {
        Pick("نوع العمود", type, COLUMN_TYPES, { set(retype(cols, id, it)) }, Modifier.fillMaxWidth())
        if (type == "calc") {
            Pick("العمود الأول", c.str("a"), nums, { put("a" to it) }, Modifier.fillMaxWidth())
            Pair2 { Pick("العملية", c.str("o"), COLUMN_OPS, { put("o" to it) }, Modifier.weight(1f)); Pick("العمود الثاني", c.str("b"), nums + (FIXED to "قيمة ثابتة"), { v -> if (v == FIXED && "bc" !in c) put("b" to v, "bc" to 1) else put("b" to v) }, Modifier.weight(1.4f)) }
            if (c.str("b") == FIXED) Field("القيمة الثابتة", c.str("bc"), { put("bc" to it) }, rate = true)
        }
        if (type == "pct") { Pick("نسبة من", c.str("a"), nums, { put("a" to it) }, Modifier.fillMaxWidth()); Muted("تُكتب النسبة في كل بند داخل الفاتورة.") }
        if (type != "text") Pick("أثره في الإجمالي", plain(c.num("s")), SIGNS, { put("s" to it.toInt()) }, Modifier.fillMaxWidth())
        columnProblem(cols, c)?.let { Notice("", listOf(it), true) }
        if (c.bool("custom")) TextButton({ set(cols.filter { it.str("id") != id }); back() }) { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text("حذف العمود", color = MaterialTheme.colorScheme.error) }
    }
    Button(back, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("رجوع إلى الأعمدة") }
}
