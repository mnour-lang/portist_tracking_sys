package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

@Composable fun WarehouseScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; var f by rememberSaveable { mutableStateOf("in") }; val k = norm(q); val all = d.loads.values; val inn = all.filter { loadedIn(it, d.ships) == null }
    val list = remember(d.loads, d.ships, k, f) { (if (f == "in") inn else all.filter { loadedIn(it, d.ships) != null }).filter { k.isEmpty() || norm(listOf("code", "cu", "cc", "rcN", "rcP", "rcC", "goods").joinToString(" ") { x -> it.str(x) }).contains(k) }.sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") }) }
    var info by remember { mutableStateOf<CargoInfo?>(null) }; info?.let { CargoShare(model, it) { info = null } }
    Page("المستودع", fab = { ExtendedFloatingActionButton({ Text("استلام حمولة") }, { Icon(Icons.Outlined.Add, "استلام حمولة") }, { nav.go("load", "new") }) }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(d) }
            item { Panel { Muted("الموجود الآن"); Text("${qty(inn.sumOf { it.num("pk") })} قطعة", style = MaterialTheme.typography.headlineSmall); Muted("${qty(r3(inn.sumOf { it.num("cbm") }))} م³، ${qty(r2(inn.sumOf { it.num("kg") }))} كغ") } }
            item { SearchBox(q, { q = it }, "كود الحمولة أو العميل أو المستلم") }; item { Chips(listOf(Triple("in", "في المستودع", inn.size as Int?), Triple("ld", "محمّلة", all.size - inn.size)), f) { f = it } }
            items(list, { it.str("id") }) { r -> val s = loadedIn(r, d.ships)
                Panel(onClick = { nav.go("load", r.str("id")) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(r.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag(if (s == null) "في المستودع" else ltr(s), if (s == null) Tone.PLAIN else Tone.DONE); IconButton({ info = loadInfo(d, r) }) { Icon(Icons.Outlined.Share, "مشاركة الحمولة ${r.str("code")}", tint = MaterialTheme.colorScheme.primary) } }
                    Text("${r.str("cu")} ← ${r.str("rcN")}${r.str("rcC").let { if (it.isEmpty()) "" else "، $it" }}"); Row { Muted("${qty(r.num("pk"))} قطعة، ${qty(r.num("cbm"))} م³، ${qty(r.num("kg"))} كغ", Modifier.weight(1f)); Muted(ltr(r.str("date"))) }
                } }
            if (list.isEmpty() && !d.refreshing) item { Empty(if (all.isEmpty()) "المستودع فارغ" else "لا نتائج مطابقة", if (all.isEmpty()) "سجّل أول حمولة عند استلامها" else "جرّب كلمة أخرى أو التبويب الآخر") }
        }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LoadScreen(model: AppModel, d: Data, u: User, id: String, nav: NavController) {
    val isNew = id == "new"; val blank = doc("n" to "", "u" to "كرتون", "l" to "", "w" to "", "h" to "", "kg" to "")
    var r by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(d.loads[id]?.let { if (it.docs("lines").isEmpty()) it.with("lines" to listOf(blank)) else it } ?: doc("date" to today(), "pcu" to d.currencies.first(), "lines" to listOf(blank))) }
    val busy = remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }; var info by remember { mutableStateOf<CargoInfo?>(null) }; info?.let { CargoShare(model, it) { info = null } }; val ship = d.loads[id]?.let { loadedIn(it, d.ships) }; val ro = ship != null
    fun set(k: String): (String) -> Unit = { r = r.with(k to it) }
    val lines = r.docs("lines"); val t = loadTotals(lines)
    fun setLine(i: Int, k: String): (String) -> Unit = { v -> r = r.with("lines" to lines.mapIndexed { j, l -> if (i == j) l.with(k to v) else l }) }
    FormPage(if (isNew) "استلام حمولة" else ltr(r.str("code")), { nav.popBackStack() }, if (isNew) "حفظ وتصوير البضاعة" else "حفظ", busy.value, {
        model.act(busy) {
            val num = r.with("pr" to latinDigits(r.str("pr")), "pd" to latinDigits(r.str("pd")), "lines" to lines.map { l -> listOf("n", "l", "w", "h", "kg").fold(l) { a, k -> a.with(k to latinDigits(a.str(k)).trim()) } })
            val fresh = model.api.kv("pst_wh")["pst_wh"]!!
            if (!isNew && fresh[id]?.long("ts") != d.loads[id]?.long("ts")) { model.refresh(true); throw ApiException("عُدّلت الحمولة من جهاز آخر. ارجع وافتحها من جديد ثم أعد التعديل") }
            val s = model.api.saveLoad(num, d.customers, fresh); model.say("حُفظت الحمولة ${ltr(s.str("code"))}"); nav.popBackStack(); if (isNew) nav.go("photos", "WH", s.str("id"), s.str("code")); model.refresh()
        }
    }, r.str("cu").isNotBlank() && t.pk > 0 && !ro, actions = { if (!isNew) CommentsButton(u, Record.LOAD, id, r.str("code"), nav) }) {
        if (ro) Panel { Text("محمّلة في الشحنة ${ltr(ship!!)}", style = MaterialTheme.typography.titleSmall); Muted("تُعدَّل بياناتها من الشحنة"); TextButton({ nav.go("ship", ship) }) { Text("فتح الشحنة") } }
        if (!isNew) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ if (ro) nav.go("photos", ship!!, d.loads[id]!!.str("cons"), r.str("code")) else nav.go("photos", "WH", id, r.str("code")) }, Modifier.weight(1f).height(48.dp), shape = MaterialTheme.shapes.medium) { Text("الصور") }
            if (!ro && u.can("ship")) OutlinedButton({ pick = true }, Modifier.weight(1f).height(48.dp), shape = MaterialTheme.shapes.medium) { Text("تحميل في شحنة") }
        }
        // تُشارك النسخة المحفوظة، فيُعطَّل الزر ما دام في النموذج تعديل لم يُحفظ
        d.loads[id]?.let { x -> val same = (r.keys + x.keys - setOf("lines", "ts", "ver")).all { k -> r.str(k) == x.str(k) } && (x.docs("lines").isEmpty() || r.docs("lines") == x.docs("lines"))
            OutlinedButton({ info = loadInfo(d, x) }, Modifier.fillMaxWidth().height(48.dp), enabled = same && !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("مشاركة المعلومات والصور") }; if (!same) Muted("احفظ التعديلات أولاً لتتمكن من مشاركتها") }
        CustomerField("العميل المرسل", r.str("cu"), set("cu"), d.customers); DateField("تاريخ الاستلام", r.str("date"), set("date"))
        Head("القطع"); Muted("الأبعاد بالسنتيمتر، والوزن هو وزن السطر كله")
        lines.forEachIndexed { i, l -> Panel(pad = 12) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("سطر ${i + 1}: ${qty(loadTotals(listOf(l)).cbm)} م³", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (lines.size > 1 && !ro) IconButton({ r = r.with("lines" to lines.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, "حذف السطر") } }
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) { Field("العدد", l.str("n"), setLine(i, "n"), Modifier.weight(1f), number = true); Field("النوع", l.str("u"), setLine(i, "u"), Modifier.weight(1f)); Field("كغ", l.str("kg"), setLine(i, "kg"), Modifier.weight(1f), number = true) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Field("طول", l.str("l"), setLine(i, "l"), Modifier.weight(1f), number = true); Field("عرض", l.str("w"), setLine(i, "w"), Modifier.weight(1f), number = true); Field("ارتفاع", l.str("h"), setLine(i, "h"), Modifier.weight(1f), number = true) }
        } }
        if (!ro) OutlinedButton({ r = r.with("lines" to lines + blank) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Text("إضافة سطر") }
        Text("الإجمالي ${qty(t.pk)} قطعة، ${qty(t.cbm)} م³، ${qty(t.kg)} كغ", style = MaterialTheme.typography.titleSmall)
        Field("وصف البضاعة", r.str("goods"), set("goods")); Head("المستلم"); Field("الاسم", r.str("rcN"), set("rcN")); Field("الهاتف", r.str("rcP"), set("rcP"), phone = true); Field("المدينة أو الدولة", r.str("rcC"), set("rcC")); Field("العنوان", r.str("rcA"), set("rcA"))
        Head("المبالغ"); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field("سعر البيع", r.str("pr"), set("pr"), Modifier.weight(1f), number = true); Field("المستلم منه", r.str("pd"), set("pd"), Modifier.weight(1f), number = true) }; Pick("العملة", r.str("pcu"), (d.currencies + r.str("pcu")).distinct().map { it to it }, set("pcu"), Modifier.fillMaxWidth()); Field("ملاحظات", r.str("nt"), set("nt"), lines = 2)
    }
    if (pick) ModalBottomSheet({ pick = false }) { val open = d.ships.values.filter { rawStage(it) == "ld" && !posted(it) }.sortedByDescending { it.str("code") }
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Head("اختر الشحنة") }; if (open.isEmpty()) item { Empty("لا شحنة في مرحلة التحميل", "أنشئ شحنة جديدة أولاً") }
            items(open) { s -> ShipCard(s, d, u) { pick = false; model.act(busy) { model.putShip(model.api.loadIntoShipment(d.loads[id]!!, s)); model.say("حُمّلت في ${ltr(s.str("code"))}"); nav.popBackStack(); model.refresh(true) } } }
        } }
}
