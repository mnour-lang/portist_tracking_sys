package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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

fun LazyListScope.quotesTab(d: Data, q: String, setQ: (String) -> Unit, f: String, setF: (String) -> Unit, nav: NavController) {
    val t = today(); val k = norm(q); val all = d.quotes.values.map { it to quoteStatus(it, t) }; val open = all.filter { it.second == QuoteStatus.DRAFT || it.second == QuoteStatus.SENT }
    val worth = LinkedHashMap<String, Double>(); open.forEach { (x, _) -> worth.merge(x.str("cur"), quoteSum(x).total) { a, b -> r2(a + b) } }
    val list = all.filter { (x, s) -> (f.isEmpty() || s.key == f) && (k.isEmpty() || norm(listOf("code", "cu", "cc", "ref").joinToString(" ") { x.str(it) }).contains(k)) }.sortedWith(compareByDescending<Pair<Doc, QuoteStatus>> { it.first.str("date") }.thenByDescending { it.first.str("code") })
    item { Panel { Muted("${counted(open.size, "عرض مفتوح واحد", "عرضان مفتوحان", "عروض مفتوحة", "عرضاً مفتوحاً")} بقيمة"); Text(if (worth.isEmpty()) "لا شيء" else dueText(worth), style = MaterialTheme.typography.headlineSmall) } }
    item { SearchBox(q, setQ, "رقم العرض أو العميل أو المرجع") }
    item { Chips(listOf(Triple("", "الكل", all.size as Int?)) + QuoteStatus.entries.map { s -> Triple(s.key, s.label, all.count { it.second == s }) }, f, setF) }
    items(list, { "q" + it.first.str("id") }) { (x, s) -> Panel(onClick = { nav.go("quote", x.str("id")) }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(x.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag(s.label, tone(s)) }
        Text(x.str("cu")); if (x.str("ref").isNotBlank()) Muted(x.str("ref")); Row { Muted("حتى ${ltr(x.str("valid"))}", Modifier.weight(1f)); Text(money(quoteSum(x).total, x.str("cur")), style = MaterialTheme.typography.titleSmall) }
    } }
    if (list.isEmpty()) item { Empty(if (all.isEmpty()) "لا توجد عروض أسعار بعد" else "لا نتائج مطابقة", if (all.isEmpty()) "أنشئ عرضاً ثم حوّله إلى فاتورة عند قبوله" else "جرّب رقماً أو حالة أخرى") }
}

@Composable fun QuoteScreen(model: AppModel, d: Data, u: User, id: String, nav: NavController) {
    val q = d.quotes[id]; val busy = remember { mutableStateOf(false) }; var ask by remember { mutableStateOf("") }
    val can = q != null && u.can("inv") && q.str("inv").isEmpty() && q.str("st") != "rejected" && quoteSum(q).total > 0
    Page(ltr(q?.str("code") ?: "عرض سعر"), { nav.popBackStack() }, busy = busy.value, actions = { if (q != null) { IconButton({ nav.go("quoteedit", id) }) { Icon(Icons.Outlined.Edit, "تعديل العرض") }; IconButton({ nav.go("paper", "quote", id, "-") }) { Icon(Icons.Outlined.Print, "طباعة ومشاركة") }; MenuButton("خيارات العرض", listOf(Triple("حذف العرض", true) { ask = "del" })) } },
        bottom = { if (can) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Button({ ask = "conv" }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp).heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تحويل إلى فاتورة") } } }) { p ->
        if (q == null) { Box(Modifier.padding(p)) { Empty("العرض غير موجود", "ربما حُذف من جهاز آخر") }; return@Page }
        val s = quoteSum(q); val cur = q.str("cur"); val st = quoteStatus(q, today())
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Panel { Row { Text(q.str("cu"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); Tag(st.label, tone(st)) }; Spacer(Modifier.height(8.dp)); Line("المجموع", money(s.sub, cur)); if (s.disc > 0) Line("الخصم", money(-s.disc, cur)); if (s.tax > 0) Line("الضريبة ${ltr(plain(q.num("taxp")) + "%")}", money(s.tax, cur)); Sum("الإجمالي", money(s.total, cur)) } }
            if (q.str("inv").isNotEmpty()) item { Panel(onClick = { nav.go("invoice", q.str("inv")) }) { Text("تحوّل إلى الفاتورة ${ltr(q.str("inv"))}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) } }
            item { Panel { Line("التاريخ", ltr(q.str("date"))); Line("صالح حتى", ltr(q.str("valid"))); Line("المرجع", q.str("ref")); Line("الهاتف", ltr(q.str("ph"))); Line("ملاحظات", q.str("notes")); Line("الشروط", q.str("terms")); Line("أعدّه", q.str("by")) } }
            item { Head("البنود") }
            items(q.docs("lines")) { l -> Panel { Text(l.str("n"), style = MaterialTheme.typography.titleSmall); Row { Muted("${listOf(qty(l.num("q")), term(l.str("u"))).filter { it.isNotBlank() }.joinToString(" ")} × ${money(l.num("p"), "")}", Modifier.weight(1f)); Text(money(lineTotal(l), cur)) } } }
        }
    }
    if (ask == "del") Confirm("حذف عرض السعر؟", "يُحذف العرض نهائياً من الموقع والتطبيق.", "حذف", true, { ask = "" }) { model.act(busy) { model.api.deleteQuote(q!!); nav.popBackStack(); model.say("حُذف العرض"); model.sync() } }
    if (ask == "conv") Confirm("تحويل العرض إلى فاتورة؟", "تُنشأ فاتورة مسودة بالبنود نفسها، ويصبح العرض «مقبولاً».", "تحويل", false, { ask = "" }) { model.act(busy) { val c = try { model.api.convertQuote(id) } catch (e: ApiException) { model.sync(); throw e }; model.sync(); model.say("أُنشئت الفاتورة ${ltr(c)}"); nav.go("invoice", c) } }
}

@Composable fun QuoteEditScreen(model: AppModel, d: Data, id: String, nav: NavController) {
    val base = rememberSaveable(saver = DocSaver) { d.quotes[id] ?: EMPTY }; val first = rememberSaveable(saver = DocSaver) { if (base.isEmpty()) blankQuote(d.quotes, d.currencies.first()) else base }
    var q by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(first) }; val busy = remember { mutableStateOf(false) }; var more by rememberSaveable { mutableStateOf(false) }; var leave by remember { mutableStateOf(false) }
    val lines = q.docs("lines").ifEmpty { listOf(blankLine()) }; val s = quoteSum(q); val cur = q.str("cur"); val names = remember(d.products) { d.products.keys.map { it to "" } }
    fun set(k: String): (String) -> Unit = { q = q.with(k to it) }
    fun line(i: Int, l: Doc) { q = q.with("lines" to lines.mapIndexed { k, x -> if (k == i) l else x }) }
    fun customer(v: String) {
        val c = d.customers.find(v) ?: d.customers.byCode(v); q = q.with("cu" to if (c != null && norm(v) == norm(c.str("code"))) c.str("name") else v)
        if (c != null) for ((a, b) in listOf("cc" to "code", "ph" to "phone", "ad" to "addr", "ml" to "email", "tx" to "tax")) q = q.with(a to c.str(b))
    }
    val quit = { if (q != first) leave = true else { nav.popBackStack(); Unit } }
    androidx.activity.compose.BackHandler(!busy.value) { quit() }
    FormPage(if (base.isEmpty()) "عرض سعر جديد" else "تعديل ${ltr(q.str("code"))}", quit, "حفظ العرض", busy.value, {
        model.act(busy) { val r = model.api.saveQuote(q, base.takeIf { it.isNotEmpty() }); model.sync(); nav.popBackStack(); if (base.isEmpty()) nav.go("quote", r.str("id")); model.say("حُفظ العرض ${ltr(r.str("code"))}") }
    }, q.str("cu").isNotBlank(), summary = { Sum("الإجمالي", money(s.total, cur)) }) {
        CustomerField("العميل", q.str("cu"), ::customer, d.customers); Field("الموضوع أو المرجع", q.str("ref"), set("ref"))
        Pair2 { DateField("التاريخ", q.str("date"), set("date"), Modifier.weight(1f)); DateField("صالح حتى", q.str("valid"), set("valid"), Modifier.weight(1f)) }
        Pair2 { Pick("العملة", cur, (d.currencies + cur).distinct().map { it to it }, set("cur"), Modifier.weight(1f)); Pick("الحالة", q.str("st"), QuoteStatus.manual.map { it.key to it.label }, set("st"), Modifier.weight(1f)) }
        Head("البنود")
        lines.forEachIndexed { i, l -> Panel {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("بند ${i + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (lineTotal(l) != 0.0) Text(money(lineTotal(l), cur)); if (lines.size > 1) IconButton({ q = q.with("lines" to lines.filterIndexed { k, _ -> k != i }) }) { Icon(Icons.Outlined.DeleteOutline, "حذف البند ${i + 1}") } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SuggestField("الوصف", l.str("n"), { v -> line(i, l.with("n" to v).let { x -> d.products[v.trim()]?.str("unit")?.takeIf { it.isNotEmpty() && l.str("p").isEmpty() }?.let { x.with("p" to it) } ?: x }) }, names)
                Pair2 { Field("الكمية", l.str("q"), { line(i, l.with("q" to it)) }, Modifier.weight(1f), number = true); Field("الوحدة", l.str("u"), { line(i, l.with("u" to it)) }, Modifier.weight(1f)); Field("السعر", l.str("p"), { line(i, l.with("p" to it)) }, Modifier.weight(1.2f), number = true) }
            }
        } }
        OutlinedButton({ q = q.with("lines" to lines + blankLine()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text("إضافة بند") }
        Pair2 { Field("الخصم", q.str("disc"), set("disc"), Modifier.weight(1f), number = true, suffix = cur, error = if (q.num("disc") > s.sub + .005) "أكبر من المجموع" else null); Field("الضريبة", q.str("taxp"), set("taxp"), Modifier.weight(1f), rate = true, suffix = "%") }
        Field("ملاحظات", q.str("notes"), set("notes"), lines = 2); Field("الشروط", q.str("terms"), set("terms"), lines = 2)
        TextButton({ more = !more }) { Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null); Spacer(Modifier.width(6.dp)); Text(if (more) "إخفاء التفاصيل" else "تفاصيل إضافية للطباعة") }
        if (more) { Field("رقم العرض", q.str("code"), set("code")); Field("الهاتف", q.str("ph"), set("ph"), phone = true); Field("العنوان", q.str("ad"), set("ad")); Field("البريد الإلكتروني", q.str("ml"), set("ml")); Field("الرقم الضريبي", q.str("tx"), set("tx")); PrintOptions(q) { q = it } }
    }
    if (leave) Confirm("مغادرة دون حفظ؟", "تُفقد التعديلات التي كتبتها في هذا العرض.", "مغادرة", true, { leave = false }) { nav.popBackStack() }
}
