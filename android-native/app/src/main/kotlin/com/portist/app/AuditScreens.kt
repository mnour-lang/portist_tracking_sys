package com.portist.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

// ---------- فحص التطابق المحاسبي ----------
@Composable fun AuditScreen(model: AppModel, d: Data, nav: NavController) {
    var parts by remember { mutableStateOf<List<AuditPart>?>(null) }; var old by remember { mutableStateOf(false) }; val busy = remember { mutableStateOf(false) }
    LaunchedEffect(d.invoices, d.receipts) { model.act(busy) { val (rc, ok) = model.fullReceipts(); old = !ok; parts = withContext(Dispatchers.Default) { audit(d.invoices, rc) } } }
    Page("فحص التطابق المحاسبي", { nav.popBackStack() }, busy = busy.value) { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val l = parts ?: return@LazyColumn; val bad = l.sumOf { x -> x.list.count { it.bad } }; val info = l.sumOf { it.list.size } - bad
        item { Muted("يقارن الفواتير بالوصولات وتوزيعها. اضغط أي ملاحظة لفتح مستندها.") }
        if (old) item { Notice("", listOf("تعذر جلب آخر الوصولات، فالنتيجة من آخر نسخة على الجوال. اسحب للأسفل للمحاولة من جديد")) }
        item { Panel { Text(if (bad > 0) counted(bad, "خلل واحد يحتاج تصحيحاً", "خللان يحتاجان تصحيحاً", "أخطاء تحتاج تصحيحاً", "خطأً يحتاج تصحيحاً") else "لا أخطاء في الحسابات", style = MaterialTheme.typography.titleLarge, color = if (bad > 0) MaterialTheme.colorScheme.error else LocalSignals.current.done)
            Muted(if (info > 0) counted(info, "وملاحظة واحدة للعلم", "وملاحظتان للعلم", "ملاحظات للعلم", "ملاحظة للعلم") else "ولا ملاحظات") } }
        items(l, { it.title }) { x -> Panel(pad = 12) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(x.title, Modifier.weight(1f).padding(4.dp), style = MaterialTheme.typography.titleSmall); Tag(if (x.list.isEmpty()) "سليم" else "${x.list.size}", if (x.list.isEmpty()) Tone.DONE else if (x.list.any { it.bad }) Tone.BAD else Tone.WAIT) }
            if (x.list.isEmpty()) Muted(x.ok, Modifier.padding(4.dp, 0.dp, 4.dp, 4.dp))
            x.list.forEach { f -> val go = if (f.ref.isEmpty()) null else ({ nav.go(if (f.receipt) "receipt" else "invoice", f.ref) })
                Text(f.text, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).let { m -> if (go == null) m else m.clickable(onClick = go) }.heightIn(min = 48.dp).padding(4.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = if (f.bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
        } }
    } } }
}

// ---------- ملفات للمحاسب ----------
@Composable fun ExportScreen(model: AppModel, d: Data, u: User, back: () -> Unit) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; val save = rememberSaver(model); val now = LocalDate.now(); val seesInv = u.can("inv", "rc", "cust", "bal", "cost", "audit"); val seesRc = u.can("rc", "cust", "audit")
    val kinds = Export.entries.filter { when (it) { Export.INVOICES -> seesInv; Export.RECEIPTS -> seesRc; Export.BALANCES -> seesInv && seesRc; Export.COSTS -> u.can("cost") } }
    var on by rememberSaveable { mutableStateOf(kinds.map { it.name }) }; var from by rememberSaveable { mutableStateOf("") }; var to by rememberSaveable { mutableStateOf("") }
    val spans = listOf("كل الفترات" to ("" to ""), "الشهر الماضي" to lastMonth(now), "هذا الشهر" to ("${now.withDayOfMonth(1)}" to ""), "هذه السنة" to ("${now.withDayOfYear(1)}" to ""))
    fun make(then: suspend (List<java.io.File>) -> Unit) = model.act(busy) {
        val pick = kinds.filter { it.name in on }; val (rc, ok) = if (pick.any { it == Export.RECEIPTS || it == Export.BALANCES }) model.fullReceipts() else (emptyMap<String, Doc>() to true)
        if (!ok) throw ApiException("تعذر جلب الوصولات كاملة. تحقق من الاتصال ثم أعد المحاولة")
        val files = withContext(Dispatchers.Default) { val b = Books(d.invoices, rc, d.ships.values, d.customers, d.icosts); pick.map { it.fileName(today()) to csv(b.rows(it, from, to)) } }
        then(draftFiles(ctx, files)); model.api.logExport(pick)
    }
    Page("ملفات للمحاسب", back, busy = busy.value, bottom = { Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
        val ready = on.isNotEmpty() && !busy.value
        Button({ make { f -> if (!send(ctx, f.map { ctx.out(it) }, "text/csv", "", "")) model.say("لا يوجد تطبيق للمشاركة") } }, Modifier.weight(1f).height(52.dp), enabled = ready, shape = MaterialTheme.shapes.medium) { Text(if (busy.value) "جارٍ التجهيز…" else "مشاركة") }
        OutlinedButton({ make { save(it, "text/csv") } }, Modifier.weight(1f).height(52.dp), enabled = ready, shape = MaterialTheme.shapes.medium) { Text("حفظ على الجوال", maxLines = 1) }
    } } }) { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp), Arrangement.spacedBy(14.dp)) {
        Muted("ملفات CSV تُفتح في Excel، وكل قائمة في ملف مستقل.")
        Panel { kinds.forEach { k -> Toggle(k.label, k.name in on, { v -> on = if (v) on + k.name else on - k.name }, if (k == Export.BALANCES) "الرصيد الحالي، ولا يتأثر بالفترة" else "") } }
        Head("الفترة"); Chips(spans.map { Triple(it.second, it.first, null) }, from to to) { from = it.first; to = it.second }
        Pair2 { DateField("من تاريخ", from, { from = it }, Modifier.weight(1f)); DateField("إلى تاريخ", to, { to = it }, Modifier.weight(1f)) }
        if (from.isNotEmpty() && to.isNotEmpty() && from > to) Notice("", listOf("تاريخ البداية بعد تاريخ النهاية"))
    } }
}
