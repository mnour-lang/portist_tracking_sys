package com.portist.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/* النسخ الاحتياطية: نسخ الخادم، وملف على الجوال بصيغة الموقع، والتصفير، وسجل أخطاء النظام */

private suspend fun open(ctx: Context, f: Uri): Backup = withContext(Dispatchers.IO) { (try { ctx.contentResolver.openInputStream(f) } catch (_: Exception) { null } ?: throw ApiException("تعذر فتح الملف")).use(::readBackup) }
internal fun sizeOf(b: Long) = if (b < 1_000_000) "${ltr("${maxOf(1, b / 1000)}")} ك.ب" else "${ltr("${Math.round(b / 1e5) / 10.0}")} م.ب"
private fun kindOf(s: Doc) = SNAP_KINDS[s.str("kind")] ?: "نسخة أمان"
private fun when0(iso: String): String = runCatching { clock(Instant.parse(iso).toEpochMilli()) }.getOrElse { "غير معروف" }

@Composable fun BackupsScreen(model: AppModel, u: User, nav: NavController) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; val save = rememberSaver(model)
    var all by remember { mutableStateOf<List<Doc>?>(null) }; var store by remember { mutableStateOf<Storage?>(null) }; var open by remember { mutableStateOf<Doc?>(null) }; var ask by remember { mutableStateOf<Doc?>(null) }
    var plan by remember { mutableStateOf<ImportPlan?>(null) }; var result by remember { mutableStateOf<ImportResult?>(null) }; var step by remember { mutableStateOf("") }
    val load = loading(model, Unit) { all = model.api.snapshots(); store = model.api.fileStorage() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { f -> if (f != null) model.act(busy) { plan = model.api.planImport(open(ctx, f)) } }
    suspend fun file(s: Doc): File { val b = model.api.snapshotFile(s.str("id")); val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(s.long("ts")), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")); return draftFiles(ctx, listOf("portist-backup-$at.json" to withContext(Dispatchers.Default) { b.text() }))[0] }
    Page("النسخ الاحتياطية", { nav.popBackStack() }, busy = busy.value, loading = load, fab = { Fab("نسخة الآن", Icons.Outlined.Backup) { model.act(busy) { model.api.takeSnapshot(); all = model.api.snapshots(); model.say("حُفظت نسخة على الخادم") } } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (step.isNotEmpty()) item { Panel { Text(step); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp)) } }
        item { Links("", buildList {
            add(Go(Icons.Outlined.FileOpen, "استيراد ملف نسخة", "يضيف الناقص فقط ولا يغيّر الموجود") { if (!busy.value) try { pick.launch(arrayOf("*/*")) } catch (_: android.content.ActivityNotFoundException) { model.say("لا يوجد تطبيق ملفات على هذا الجهاز") } })
            if (u.admin) add(Go(Icons.Outlined.DeleteForever, "تصفير البيانات", "مسح كل شيء والبدء من جديد") { nav.go("reset") })
        }) }
        store?.takeIf { it.on && it.old > 0 && u.admin }?.let { s -> item { Panel { Text("ملفات قديمة داخل قاعدة البيانات", style = MaterialTheme.typography.titleSmall); Muted("${counted(s.old, "ملف واحد", "ملفان", "ملفات", "ملفاً")} من الصور والمستندات وملفات التصدير. نقلها إلى تخزين الملفات الخاص يخفف القاعدة، ولا يغيّر شيئاً في العرض.")
            TextButton({ model.act(busy) { try { val left = model.api.moveOldFiles { step = "بقي $it" }; store = model.api.fileStorage(); model.say(if (left == 0) "نُقلت كل الملفات" else "تعذر نقل بعض الملفات. راجع سجل أخطاء النظام") } finally { step = "" } } }, enabled = !busy.value) { Text("نقل الملفات") } } } }
        item { Column { Head("نسخ الخادم"); Muted("نسخة تلقائية كل يوم، وتبقى آخر 14. لا تشمل الصور ولا المستندات ولا حسابات المستخدمين. اضغط نسخة لحفظها ملفاً أو استعادتها.") } }
        items(all.orEmpty(), { it.str("id") }) { s -> val n = s.obj("n"); Panel(onClick = { open = s }) { Row { Text(clock(s.long("ts")), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Tag(kindOf(s)) }; Muted("الشحنات ${n.long("shipments")}، الفواتير ${n.long("invoices")}، الوصولات ${n.long("receipts")}") } }
        if (all?.isEmpty() == true) item { Empty("لا توجد نسخ بعد", "تُحفظ نسخة تلقائية كل يوم") }
    } }
    open?.let { s -> val n = s.obj("n"); Sheet("نسخة ${clock(s.long("ts"))}", { open = null }, "حفظ ملف على الجوال", !busy.value, { open = null; model.act(busy) { save(listOf(file(s)), "application/json") } }) {
        Column { Line("النوع", kindOf(s)); Line("الشحنات", "${n.long("shipments")}"); Line("الفواتير", "${n.long("invoices")}"); Line("الوصولات", "${n.long("receipts")}"); Line("حجم الملف", sizeOf(s.long("size"))) }
        Muted("الملف يُفتح في الموقع والتطبيق، وفيه أسماء العملاء وأرقامهم وكل الحسابات. لا يشمل ستوك التصديرات.")
        if (u.admin) TextButton({ open = null; ask = s }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("استعادة هذه النسخة", color = MaterialTheme.colorScheme.error) }
        OutlinedButton({ open = null; model.act(busy) { if (!send(ctx, listOf(ctx.out(file(s))), "application/json", "", "")) model.say("لا يوجد تطبيق للمشاركة") } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("مشاركة الملف") }
    } }
    ask?.let { s -> Confirm("استعادة نسخة ${clock(s.long("ts"))}؟", "تُستبدل بيانات الموقع والتطبيق لكل المستخدمين بما في هذه النسخة: الفواتير والوصولات والشحنات والعملاء والمستودع والإعدادات وستوك التصديرات. كل ما سُجّل بعدها يختفي.\n\nيحفظ الخادم الوضع الحالي في نسخة أمان أولاً، ويمكنك الرجوع إليها من هذه الصفحة.", "استعادة", true, { ask = null }) {
        model.act(busy) { try { step = "جارٍ استعادة النسخة"; model.api.restoreSnapshot(s); model.sync(); all = model.api.snapshots(); model.say("تمت الاستعادة") } finally { step = "" } } } }
    plan?.let { x -> Sheet("استيراد ملف نسخة", { plan = null }, if (x.size == 0) "إغلاق" else "إضافة الناقص (${x.size})", !busy.value, { plan = null; if (x.size > 0) model.act(busy) { try { step = "جارٍ الاستيراد"; val r = model.api.importBackup(x) { step = "أُضيف $it من ${x.size}" }; model.sync(); result = r } finally { step = "" } } }) {
        Muted("تاريخ الملف ${when0(x.at)}")
        Column { x.parts.forEach { t -> Line(t.label, if (!t.allowed) "لا تملك صلاحيتها" else if (t.missing.isEmpty()) "موجودة كلها (${t.total})" else "يُضاف ${t.missing.size} من ${t.total}") } }
        Notice("", listOf(if (x.size == 0) "كل ما تقدر على إضافته من هذا الملف موجود على الخادم" else "الموجود على الخادم لا يتغير. لاستبدال كل البيانات بوضع سابق استعد نسخة من نسخ الخادم"))
        if (x.stock) Muted("في الملف بيانات ستوك التصديرات، ولا تُستورد إلا من الموقع.")
        if (x.files > 0) Muted("في الملف ${counted(x.files, "مستند واحد", "مستندان", "مستندات", "مستنداً")} للحمولات والشحنات، ولا تُستعاد إلا من الموقع.")
    } }
    result?.let { r -> Sheet("اكتمل الاستيراد", { result = null }, "تم", true, { result = null }) {
        Column { Line("أُضيف", "${r.added}"); Line("موجود مسبقاً", "${r.existing}"); if (r.failed.isNotEmpty()) Line("لم يُضف", "${r.failed.size}") }
        Notice("ما لم يُضف", r.failed.take(8) + if (r.failed.size > 8) listOf("و${r.failed.size - 8} غيرها") else emptyList(), true)
    } }
}

// ---------- التصفير ----------
@Composable fun ResetScreen(model: AppModel, d: Data, back: () -> Unit) {
    val busy = remember { mutableStateOf(false) }; var word by rememberSaveable { mutableStateOf("") }; var settings by rememberSaveable { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }
    val ready = (norm(word) == norm("تصفير") || word.trim().lowercase(Ui.locale) == tr("تصفير")) && !busy.value
    Page("تصفير البيانات", back, busy = busy.value, bottom = { Dock { Button({ ask = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = ready, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError), shape = MaterialTheme.shapes.medium) { Text("تصفير البيانات نهائياً") } } }) { p -> Column(Modifier.padding(p).imePadding().verticalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
        Text("يُمسح كل شيء من الموقع والتطبيق لكل المستخدمين", style = MaterialTheme.typography.titleLarge)
        Panel { Line("الشحنات", "${d.ships.size}"); Line("الفواتير", "${d.invoices.size}"); Line("الوصولات", "${d.receipts.size}"); Line("العملاء", "${d.customers.all.size}"); Line("حمولات المستودع", "${d.loads.size}"); Line("عروض الأسعار", "${d.quotes.size}") }
        Notice("يُمسح نهائياً ولا تعيده أي نسخة", listOf("صور البضاعة", "مستندات الحمولات والشحنات", "ملفات ستوك التصديرات", "المحادثات والتعليقات والمهام"), true)
        Muted("قبل المسح يحفظ الخادم نسخة أمان بنفسه، وتجدها في «النسخ الاحتياطية». استعادتها تعيد الفواتير والوصولات والشحنات والعملاء والمستودع والإعدادات وسجلات ستوك التصديرات. حسابات المستخدمين لا تُمسح.")
        Panel { Toggle("امسح الإعدادات أيضاً", settings, { settings = it }, "القوالب والختم والتذييل والعملات والسياسة المحاسبية") }
        Field("اكتب كلمة تصفير للتأكيد", word, { word = it }, enabled = !busy.value)
    } }
    if (ask) Confirm("مسح كل البيانات الآن؟", if (settings) "هذا آخر تأكيد. تُمسح بيانات الشركة كلها من الموقع والتطبيق مع الإعدادات." else "هذا آخر تأكيد. تُمسح بيانات الشركة كلها من الموقع والتطبيق.", "مسح كل شيء", true, { ask = false }) { model.act(busy) { model.api.resetAll(settings); word = ""; model.sync(); model.say("تم تصفير البيانات"); back() } }
}

// ---------- سجل أخطاء النظام ----------
@Composable fun SystemLogScreen(model: AppModel, back: () -> Unit) {
    var all by remember { mutableStateOf<List<Doc>?>(null) }; var on by remember { mutableStateOf("") }; var ask by remember { mutableStateOf(false) }; val busy = remember { mutableStateOf(false) }
    val load = loading(model, Unit) { all = model.api.systemLog() }
    Page("سجل أخطاء النظام", back, busy = busy.value, loading = load, actions = { IconButton({ model.act(busy) { all = model.api.systemLog() } }, enabled = !busy.value) { Icon(Icons.Outlined.Refresh, "تحديث السجل") }; if (!all.isNullOrEmpty()) IconButton({ ask = true }) { Icon(Icons.Outlined.DeleteSweep, "مسح السجل") } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Muted("آخر 100 خطأ من الخادم والموقع والتطبيق. اضغط أي سطر لتفاصيله التقنية.") }
        items(all.orEmpty(), { it.str("id") }) { x -> val id = x.str("id"); Panel(onClick = { on = if (on == id) "" else id }, pad = 12) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(if (x.str("kind") == "client") "الموقع أو التطبيق" else "الخادم", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(clock(x.long("ts"))) }
            Text(x.str("msg").ifEmpty { "بلا رسالة" }, style = MaterialTheme.typography.bodyMedium); listOf(x.str("who"), ltr(x.str("a").replace("errrep", ""))).filter { it.isNotEmpty() }.let { if (it.isNotEmpty()) Muted(it.joinToString("  ")) }
            if (on == id && x.str("info").isNotEmpty()) Text(x.str("info"), Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr, textAlign = TextAlign.Left))
        } }
        if (all?.isEmpty() == true) item { Empty("لا أخطاء مسجلة", "كل شيء يعمل") }
    } }
    if (ask) Confirm("مسح سجل الأخطاء؟", "تُحذف رسائل الأخطاء وحدها، ولا تتأثر بيانات العمل.", "مسح", true, { ask = false }) { model.act(busy) { model.api.clearSystemLog(); all = model.api.systemLog(); model.say("مُسح سجل الأخطاء") } }
}
