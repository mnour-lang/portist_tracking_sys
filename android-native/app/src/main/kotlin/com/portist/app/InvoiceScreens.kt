package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** اختيار عميل معروف يملأ بيانات التواصل؛ الاسم الحر يُضاف للدليل عند الحفظ */
fun Doc.withCustomer(name: String, d: Data): Doc { val c = d.customers.find(name) ?: d.customers.byCode(name); return if (c == null) with("rcv" to name) else JsonMerged(with("rcv" to if (norm(name) == norm(c.str("code"))) c.str("name") else name), contactOf(c)) }
private fun JsonMerged(a: Doc, b: Doc): Doc = kotlinx.serialization.json.JsonObject(a + b)
fun Doc.flags(k: String, n: Int): List<Boolean> = (this[k] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.booleanOrNull ?: false }.let { l -> List(n) { l.getOrElse(it) { false } } }

/** key: new أو edit:رقم أو unlock:رقم أو copy:رقم أو cargo:شحنة:حمولة */
@Composable fun InvoiceEditScreen(model: AppModel, d: Data, u: User, key: String, nav: NavController) {
    val part = key.split(":"); val kind = part[0]; val busy = remember { mutableStateOf(false) }
    var f by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(when (kind) {
        "new" -> blankInvoice(d.currencies.first()); "cargo" -> d.ships[part[1]]?.let { s -> cargoOf(s).firstOrNull { it.str("id") == part.getOrNull(2) }?.let { invoiceForCargo(s, it, d.customers, d.currencies.first()) } } ?: blankInvoice(d.currencies.first()); else -> EMPTY }) }
    LaunchedEffect(Unit) { if (f.isEmpty()) model.act(busy) { f = when (kind) { "copy" -> copyInvoice(model.api.invoice(part[1])); "unlock" -> model.api.unlockInvoice(part[1]); else -> model.api.invoice(part[1]) } } }
    if (f.isEmpty()) { Page("الفاتورة", { nav.popBackStack() }, busy = busy.value) {}; return }
    val isNew = f.str("code").isEmpty(); val draft = f.str("st").ifEmpty { "draft" } == "draft"; val cols = f.docs("cols"); val rows = f.docs("rows").ifEmpty { listOf(EMPTY) }; val cur = f.str("cur"); val total = invoiceTotal(cols, rows)
    var more by rememberSaveable { mutableStateOf(false) }; var pickCols by remember { mutableStateOf(false) }; var leave by remember { mutableStateOf(false) }; val first = rememberSaveable(saver = DocSaver) { f }
    fun set(k: String): (String) -> Unit = { f = f.with(k to it) }
    fun row(i: Int, r: Doc) { f = f.with("rows" to rows.mapIndexed { k, x -> if (k == i) r else x }) }
    fun save(st: String) = model.act(busy) {
        val s = model.api.saveInvoice(f, st); val code = s.invoice.str("code"); model.sync()
        model.say(s.note ?: if (st == "draft") "حُفظت المسودة ${ltr(code)}" else if (draft) "صدرت الفاتورة ${ltr(code)}" else "حُفظ التعديل"); nav.popBackStack(); if (isNew) nav.go("invoice", code)
    }
    val quit = { if (f != first) leave = true else { nav.popBackStack(); Unit } }
    androidx.activity.compose.BackHandler(!busy.value) { quit() }
    FormPage(if (isNew) "فاتورة جديدة" else "تعديل ${ltr(f.str("code"))}", quit, if (draft) "حفظ وإصدار" else "حفظ التعديل", busy.value, { save(if (draft) "sent" else f.str("st")) }, f.str("rcv").isNotBlank(), if (draft) "حفظ كمسودة" else null, { save("draft") },
        { Sum("الإجمالي", money(total, cur), if (total < 0) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified); if (f.num("pd") > 0) Muted("المدفوع ${money(f.num("pd"), cur)}") }) {
        CustomerField("العميل", f.str("rcv"), { f = f.withCustomer(it, d) }, d.customers)
        Pair2 { DateField("التاريخ", f.str("date"), set("date"), Modifier.weight(1f)); DateField("الاستحقاق", f.str("due"), set("due"), Modifier.weight(1f)) }
        Pick("العملة", cur, (d.currencies + cur).distinct().map { it to it }, set("cur"), Modifier.fillMaxWidth())
        CargoLink(f, d) { f = it }

        Head("البنود", action = "الأعمدة") { pickCols = true }
        hiddenSums(cols, rows).let { if (it.isNotEmpty()) Notice("", listOf("فيها أرقام لكنها مخفية فلا تدخل في الإجمالي: ${it.joinToString("، ")}")) }
        rows.forEachIndexed { i, r -> RowEditor(i, r, cols, cur, d, rows.size > 1, { row(i, it) }) { f = f.with("rows" to rows.filterIndexed { k, _ -> k != i }) } }
        OutlinedButton({ f = f.with("rows" to rows + EMPTY) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text("إضافة بند") }

        Field("ملاحظات", f.str("notes"), set("notes"), lines = 2)
        TextButton({ more = !more }) { Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null); Spacer(Modifier.width(6.dp)); Text(if (more) "إخفاء التفاصيل" else "تفاصيل إضافية للطباعة") }
        if (more) {
            Pair2 { Field("كود العميل", f.str("cref"), set("cref"), Modifier.weight(1f)); Field("رقم الفاتورة الرسمية", f.str("offno"), set("offno"), Modifier.weight(1f)) }
            Field("الهاتف", f.str("rphone"), set("rphone"), phone = true); Field("العنوان", f.str("raddr"), set("raddr")); Field("البريد الإلكتروني", f.str("rmail"), set("rmail")); Field("الرقم الضريبي", f.str("rtax"), set("rtax"))
            Pair2 { Field("عدد الطرود", f.str("pk"), set("pk"), Modifier.weight(1f), number = true); Field("الحجم م³", f.str("cbm"), set("cbm"), Modifier.weight(1f), number = true) }
            PrintOptions(f) { f = it }
        }
    }
    if (leave) Confirm("مغادرة دون حفظ؟", "تُفقد التعديلات التي كتبتها في هذه الفاتورة.", "مغادرة", true, { leave = false }) { nav.popBackStack() }
    if (pickCols) ColumnsSheet(cols, d.templates, { pickCols = false }) { f = f.with("cols" to it) }
}

@Composable fun PrintOptions(f: Doc, set: (Doc) -> Unit) {
    Pick("لغة الطباعة", f.str("lang").ifEmpty { "ar" }, LANGS, { set(f.with("lang" to it)) }, Modifier.fillMaxWidth())
    val bk = f.flags("bk", BANKS.size)
    Panel { Toggle("إظهار الحسابات البنكية", f.bool("sb"), { set(f.with("sb" to it)) }); if (f.bool("sb")) BANKS.forEachIndexed { i, n -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(bk[i], { v -> set(f.with("bk" to bk.mapIndexed { k, x -> if (k == i) v else x })) }); Text(n) } } }
}

/** ربط الفاتورة بحمولة من حمولات العميل نفسه */
@Composable private fun CargoLink(f: Doc, d: Data, set: (Doc) -> Unit) {
    val key = d.customers.key(f.str("rcv")); val at = f.str("ship")
    val own = remember(d.ships, key) { if (key.isEmpty()) emptyList() else d.ships.values.sortedByDescending { it.str("code") }.flatMap { s -> cargoOf(s).filter { d.customers.key(it.str("cust")) == key }.map { s to it } }.take(30) }
    if (own.isEmpty() && at.isEmpty()) return
    val opts = listOf("" to "بلا شحنة") + own.map { (s, c) -> "${s.str("code")}/${c.str("id")}" to "${ltr(s.str("code"))}  ${c.str("goods").ifEmpty { "حمولة" }}" }; val now = if (at.isEmpty()) "" else "$at/${f.str("cons")}"
    Pick("الشحنة المرتبطة", now, if (opts.any { it.first == now }) opts else opts + (now to ltr(at)), { v -> set(f.with("ship" to v.substringBefore("/"), "cons" to v.substringAfter("/", ""))) }, Modifier.fillMaxWidth())
}

private const val LONG = 14
/** حقلان في السطر، والاسم الطويل يأخذ السطر كاملاً كي يُقرأ */
private fun pairs(cols: List<Doc>): List<List<Doc>> { val out = mutableListOf<List<Doc>>(); var wait: Doc? = null; for (c in cols) if (c.str("l").length > LONG) { wait?.let { out += listOf(it) }; wait = null; out += listOf(c) } else if (wait != null) { out += listOf(wait, c); wait = null } else wait = c; wait?.let { out += listOf(it) }; return out }

@Composable private fun RowEditor(i: Int, r: Doc, cols: List<Doc>, cur: String, d: Data, removable: Boolean, set: (Doc) -> Unit, remove: () -> Unit) = Panel {
    val names = remember(d.products) { d.products.keys.map { it to "" } }; val use = cols.filter { shown(it) && it.str("id") != "name" }
    Row(verticalAlignment = Alignment.CenterVertically) { Text("بند ${i + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (removable) IconButton(remove) { Icon(Icons.Outlined.DeleteOutline, "حذف البند ${i + 1}") } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SuggestField("الوصف", r.str("name"), { v ->
            // المنتج المعروف يملأ البند إن كان ما زال فارغاً
            val p = d.products[v.trim()]; set(if (p != null && r.none { (k, x) -> k != "name" && x.toString().trim('"').isNotBlank() }) p.with("name" to v) else r.with("name" to v))
        }, names)
        pairs(use.filter { it.str("t") != "calc" }).forEach { two -> Pair2 { two.forEach { c -> val id = c.str("id"); val text = c.str("t") == "text"; Field(c.str("l"), r.str(id), { set(r.with(id to it)) }, Modifier.weight(1f), number = !text, rate = c.str("t") == "pct", suffix = if (c.str("t") == "pct") "%" else null) }; if (two.size == 1 && two[0].str("l").length <= LONG) Spacer(Modifier.weight(1f)) } }
        use.filter { it.str("t") == "calc" }.forEach { c -> cell(cols, r, c.str("id")).let { if (it != 0.0) Line(c.str("l"), money(it, cur)) } }
        rowTotal(cols, r).let { if (it != 0.0 && use.count(::summed) > 1) Line("مجموع البند", money(it, cur)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable private fun ColumnsSheet(cols: List<Doc>, saved: Map<String, List<Doc>>, close: () -> Unit, set: (List<Doc>) -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(8.dp)) {
        Text("أعمدة الفاتورة", style = MaterialTheme.typography.titleLarge); Muted("العمود المخفي لا يُطبع ولا يدخل في الإجمالي.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf("كمية وسعر" to quickColumns(), "شحن وجمارك" to defaultColumns()) + saved.filter { it.value.isNotEmpty() }.toList()).forEach { (n, c) -> SuggestionChip({ set(c) }, { Text(n) }) } }
        cols.forEach { c -> if (c.str("id") != "name") Toggle(c.str("l"), shown(c), { v -> set(cols.map { if (it.str("id") == c.str("id")) it.with("v" to if (v) 1 else 0) else it }) }) }
        Button(close, Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) { Text("تم") }
    }
}
