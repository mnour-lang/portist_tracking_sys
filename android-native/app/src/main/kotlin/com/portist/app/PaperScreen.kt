package com.portist.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.*
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File

// ---------- تجهيز المستند ----------
/** make يبني الورقة بأي لغة من بيانات جُلبت مرة واحدة؛ langs: اللغات المتاحة لها؛ gaps: نواقص تظهر على الشاشة ولا تُطبع */
class Sheet0(val lang: String, val langs: List<Pair<String, String>>, val gaps: List<String> = emptyList(), val make: (Lang) -> Paper)

/** سطر أسفل المستندات والختم كما ضُبطا في الموقع؛ وتبقى آخر نسخة عند انقطاع الاتصال */
suspend fun AppModel.look(): Look {
    val d = try { api.scalars("pst_foot", "pst_stamp").let { doc("foot" to it["pst_foot"].orEmpty(), "stamp" to it["pst_stamp"].orEmpty()) }.also { keep("look", it) } } catch (e: SessionExpired) { throw e } catch (e: ApiException) { kept("look") }
    val pic = withContext(Dispatchers.Default) { d.str("stamp").substringAfter("base64,", "").takeIf { it.isNotEmpty() }?.let { s -> runCatching { Base64.decode(s, Base64.DEFAULT).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() } }
    return Look(d.str("foot"), pic)
}

suspend fun AppModel.sheet(kind: String, id: String, sub: String, d: Data): Sheet0 {
    fun gone(): Nothing = throw ApiException("المستند غير موجود. ربما حُذف من جهاز آخر")
    val one = LANGS.filter { it.first in setOf("ar", "en", "tr") }
    return when (kind) {
        "invoice" -> { val i = d.invoices[id]; val f = api.invoice(id).with("code" to id).let { if (i == null) it else it.with("pd" to i.num("pd"), "st" to i.str("st")) }; val lang = f.str("lang").ifEmpty { Ui.lang }
            if (f.str("note").isNotEmpty()) Sheet0(lang, LANGS) { notePaper(f, d.invoices[f.str("ref")], d.ledger.creditOf(f.str("ref")), it) } else Sheet0(lang, LANGS) { invoicePaper(f, d.ledger.creditOf(id), it) } }
        "receipt" -> { val r = api.receipt(id).with("code" to id); Sheet0(r.str("lang").ifEmpty { Ui.lang }, LANGS) { receiptPaper(r, it) } }
        "quote" -> { val q = d.quotes[id] ?: gone(); Sheet0(q.str("lang").ifEmpty { Ui.lang }, LANGS) { quotePaper(q, it) } }
        "statement" -> { val a = api.account(d.customers.all[id] ?: gone(), d.invoices.values, d.receipts, d.ships.values, d.customers); Sheet0(Ui.lang, LANGS) { statementPaper(a, d.ledger, today(), it) } }
        "ops" -> { val sh = d.ships[id] ?: gone(); val amounts = user.value?.can("bal") == true; Sheet0(Ui.lang, one, incomplete(sh).map { (c, l) -> "${own(c.str("cust"))}: ${l.joinToString("، ")}" }) { opsPaper(sh, d.ledger, d.loads, today(), it, amounts) } }
        "profit" -> { val sh = d.ships[id] ?: gone(); val f = finance(sh, d.ledger, d.policy, api.receiptsFor(d.foreignPaid(listOf(sh)))); Sheet0(Ui.lang, one) { profitPaper(sh, f, today(), it) } }
        "profits" -> { val rc = api.receiptsFor(d.foreignPaid(d.ships.values)); val l = Json.parseToJsonElement(sub).jsonObject.nets(d, d.ships.values.map { it to finance(it, d.ledger, d.policy, rc) }); Sheet0(Ui.lang, one) { profitsPaper(l, today(), it) } }
        "notice" -> { val n = try { api.notice(id) } catch (_: NetworkException) { d.notices.firstOrNull { it.no == id } } ?: gone(); Sheet0(Ui.lang, one) { noticePaper(n, it) } }
        "ledger" -> { val l = d.costs.filtered(Json.parseToJsonElement(sub).jsonObject.costFilter(), java.time.LocalDate.now()); Sheet0(Ui.lang, one) { ledgerPaper(l, today(), it) } }
        else -> { val sh = d.ships[id] ?: gone(); val c = cargoOf(sh).firstOrNull { it.str("id") == sub.substringBefore('/') } ?: gone(); val no = sub.substringAfter('/', "")
            if (kind == "delivery") { if (c.docs("dl").none { it.str("no") == no }) gone(); Sheet0(Ui.lang, one) { deliveryPaper(sh, c, no, it) } } else Sheet0(Ui.lang, one) { statusPaper(sh, c, today(), it) } }
    }
}

// ---------- الإخراج إلى التطبيقات الأخرى ----------
private const val WA = "com.whatsapp"; private const val WAB = "com.whatsapp.w4b"
internal fun chatApps(ctx: Context) = listOf(WA to "واتساب", WAB to "واتساب للأعمال").filter { ctx.has(it.first) }
@Composable internal fun AppPick(apps: List<Pair<String, String>>, close: () -> Unit, go: (String) -> Unit) = AlertDialog(close, {}, title = { Text("إرسال عبر") }, text = { Column { apps.forEach { (p, n) -> TextButton({ go(p) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(n, Modifier.fillMaxWidth()) } } } }, dismissButton = { TextButton(close) { Text("تراجع") } })
private fun Context.has(pkg: String) = try { packageManager.getPackageInfo(pkg, 0); true } catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
internal fun Context.out(f: File): Uri = FileProvider.getUriForFile(this, "$packageName.files", f)
fun papers(ctx: Context) = File(ctx.cacheDir, "papers")

/** pkg: تطبيق بعينه، أو فارغ لقائمة المشاركة */
internal fun send(ctx: Context, files: List<Uri>, mime: String, text: String, pkg: String): Boolean {
    val i = Intent(if (files.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType(if (files.isEmpty()) "text/plain" else mime).putExtra(Intent.EXTRA_TEXT, text)
    if (files.isNotEmpty()) {
        if (files.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files)) else i.putExtra(Intent.EXTRA_STREAM, files[0])
        i.clipData = ClipData.newRawUri(null, files[0]).apply { files.drop(1).forEach { addItem(ClipData.Item(it)) } }; i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try { ctx.startActivity(if (pkg.isEmpty()) Intent.createChooser(i, null) else i.setPackage(pkg)); true } catch (_: ActivityNotFoundException) { false }
}
class Parcel0(val files: List<Uri>, val mime: String, val text: String)
/** يفتح واتساب مباشرة؛ ومن لديه واتساب للأعمال أيضاً يختار بينهما، ومن لا يملكه تفتح له قائمة المشاركة */
@Composable fun ToWhatsApp(model: AppModel, x: Parcel0, done: () -> Unit) {
    val ctx = LocalContext.current; val apps = remember { chatApps(ctx) }
    fun go(pkg: String) { if (!send(ctx, x.files, x.mime, x.text, pkg)) model.say("تعذر فتح تطبيق للمشاركة"); done() }
    if (apps.size < 2) LaunchedEffect(x) { if (apps.isEmpty()) model.say("واتساب غير مثبّت على هذا الجهاز. اختر تطبيقاً آخر"); go(apps.firstOrNull()?.first.orEmpty()) }
    else AppPick(apps, done, ::go)
}

private class PdfPrint(private val f: File, private val pages: Int) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, x: Bundle?) { if (c?.isCanceled == true) cb.onLayoutCancelled() else cb.onLayoutFinished(PrintDocumentInfo.Builder(f.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages).build(), old != new) }
    override fun onWrite(r: Array<out PageRange>?, dst: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) = try { ParcelFileDescriptor.AutoCloseOutputStream(dst).use { o -> f.inputStream().use { it.copyTo(o) } }; cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) } catch (e: java.io.IOException) { cb.onWriteFailed(tr("تعذر تجهيز الملف للطباعة")) }
}

// ---------- المعاينة ----------
@Composable fun PaperScreen(model: AppModel, d: Data, kind: String, id: String, sub: String, back: () -> Unit) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var src by remember { mutableStateOf<Sheet0?>(null) }; var look by remember { mutableStateOf(Look()) }; var lang by rememberSaveable { mutableStateOf("") }; var failed by remember { mutableStateOf(false) }
    var art by remember { mutableStateOf<Drawn?>(null) }; var zoom by remember { mutableStateOf<Int?>(null) }; var parcel by remember { mutableStateOf<Parcel0?>(null) }
    fun load() = model.act(busy) { failed = true; coroutineScope { val l = async { model.look() }; val s = model.sheet(kind, id, sub, d); look = l.await(); if (lang.isEmpty()) lang = s.lang; src = s }; failed = false }
    LaunchedEffect(Unit) { if (src == null) load() }
    LaunchedEffect(src, lang, Ui.fullSheet) { src?.let { s -> art = withContext(Dispatchers.Default) { drawn(ctx, s.make(Lang(lang)), look) } } }
    fun file(then: suspend (File) -> Unit) { val a = art ?: return; model.act(busy) { val f = try { withContext(Dispatchers.IO) { a.pdf(papers(ctx)) } } catch (_: java.io.IOException) { throw ApiException("لا مساحة كافية لتجهيز الملف") }; then(f) } }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u -> if (u != null) file { f -> val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(u, "wt")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }.isSuccess }; model.say(if (ok) "حُفظ الملف" else "تعذر حفظ الملف في هذا المكان") } }
    val ready = art != null && !busy.value
    Page(when (kind) { "invoice" -> if (d.invoices[id]?.str("note").isNullOrEmpty()) "طباعة الفاتورة" else "طباعة الإشعار"; "receipt" -> "طباعة الوصل"; "quote" -> "طباعة عرض السعر"; "statement" -> "كشف حساب"; "delivery" -> "وصل تسليم"; "ops" -> "تقرير التسليم"; "profit" -> "تقرير الربحية"; "profits" -> "ملخص الأرباح"; "ledger" -> "سجل التكاليف"; "notice" -> "إشعار تسليم"; else -> "حالة الشحنة" }, back, busy = busy.value, actions = { src?.let { s -> LangMenu(lang, s.langs) { lang = it } } }, bottom = {
        Dock { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Button({ file { parcel = Parcel0(listOf(ctx.out(it)), "application/pdf", art!!.paper.say) } }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = ready, shape = MaterialTheme.shapes.medium) { Text("إرسال عبر واتساب", maxLines = 1) }
            Tool(Icons.Outlined.Share, "مشاركة", 52.dp, ready) { file { if (!send(ctx, listOf(ctx.out(it)), "application/pdf", art!!.paper.say, "")) model.say("لا يوجد تطبيق للمشاركة") } }
            Tool(Icons.Outlined.Print, "طباعة", 52.dp, ready) { model.act(busy) { val a = art!!.paper.let { p -> withContext(Dispatchers.Default) { drawn(ctx, p, look, true) } }; try { val f = withContext(Dispatchers.IO) { a.pdf(File(papers(ctx), "print")) }; (ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(f.name, PdfPrint(f, a.count), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4.let { if (a.paper.land) it.asLandscape() else it.asPortrait() }).build()) } catch (_: java.io.IOException) { throw ApiException("لا مساحة كافية لتجهيز الملف") } catch (_: RuntimeException) { model.say("الطباعة غير متاحة على هذا الجهاز") } } }
            Tool(Icons.Outlined.Download, "حفظ الملف", 52.dp, ready) { file { try { saver.launch(it.name) } catch (_: ActivityNotFoundException) { model.say("لا يوجد تطبيق ملفات على هذا الجهاز") } } }
        } }
    }) { p ->
        val a = art
        if (a == null) { if (failed && !busy.value) Column(Modifier.padding(p).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Empty("تعذر تجهيز المستند", "تحقق من الاتصال ثم أعد المحاولة"); OutlinedButton({ load() }, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("إعادة المحاولة") } } else Box(Modifier.padding(p).fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }; return@Page }
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            src?.gaps?.let { if (it.isNotEmpty()) item { Notice("بيانات توزيع ناقصة، استكملها قبل التسليم", it) } }
            if (kind == "receipt") item { SheetSize() }
            items((0 until a.count).toList()) { i -> PageView(a, i) { zoom = i } }
        }
    }
    parcel?.let { ToWhatsApp(model, it) { parcel = null } }
    zoom?.let { i -> art?.let { a -> if (i < a.count) Zoom(a, i) { zoom = null } } }
}
/** صفحة من المستند كما ستُطبع، وتُكبَّر بالضغط */
@Composable fun PageView(a: Drawn, i: Int, zoom: () -> Unit) { val b by picture(a, i, 1240)
    Box(Modifier.fillMaxWidth().aspectRatio(a.w / a.h.toFloat()).shadow(3.dp, MaterialTheme.shapes.extraSmall).background(Color.White).clickable(onClickLabel = tr("تكبير الصفحة"), onClick = zoom)) { b?.let { Image(it.asImageBitmap(), tr("الصفحة ${i + 1} من ${a.count}"), Modifier.fillMaxSize()) } } }
/** حجم ملف الوصل، كما في نموذج الوصل على الموقع */
@Composable fun SheetSize() { val ctx = LocalContext.current; Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Muted("حجم الملف عند الحفظ والمشاركة")
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf(false to "بحجم الوصل نفسه", true to "ورقة A4 كاملة").forEach { (v, n) -> Choice(v == Ui.fullSheet, n) { Ui.sheet(ctx, v) } } } } }
@Composable private fun picture(a: Drawn, i: Int, px: Int) = produceState<Bitmap?>(null, a, i) { value = withContext(Dispatchers.Default) { try { a.bitmap(i, px) } catch (_: OutOfMemoryError) { null } } }
@Composable private fun LangMenu(now: String, langs: List<Pair<String, String>>, set: (String) -> Unit) { var open by remember { mutableStateOf(false) }
    Box { TextButton({ open = true }) { Icon(Icons.Outlined.Translate, "لغة المستند", Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(langs.firstOrNull { it.first == now }?.second ?: now) }; DropdownMenu(open, { open = false }) { langs.forEach { (k, n) -> DropdownMenuItem({ Text(n) }, { open = false; set(k) }, trailingIcon = { if (k == now) Icon(Icons.Outlined.Check, "المختارة") }) } } } }

@Composable internal fun Zoom(a: Drawn, i: Int, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    val b by picture(a, i, 2000); var z by remember { mutableFloatStateOf(1f) }; var off by remember { mutableStateOf(Offset.Zero) }; var area by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    fun move(o: Offset) { val mx = area.width * (z - 1) / 2; val my = area.height * (z - 1) / 2; off = Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my)) }
    val ts = rememberTransformableState { k, pan, _ -> z = (z * k).coerceIn(1f, 6f); move(off + pan) }
    Box(Modifier.fillMaxSize().background(Color(0xFF20282A)).systemBarsPadding().clip(androidx.compose.ui.graphics.RectangleShape).pointerInput(Unit) { detectTapGestures(onDoubleTap = { z = if (z > 1f) 1f else 2.5f; move(Offset.Zero) }) }.transformable(ts), Alignment.Center) {
        val x = b; if (x == null) CircularProgressIndicator() else Image(x.asImageBitmap(), tr("الصفحة ${i + 1}"), Modifier.aspectRatio(a.w / a.h.toFloat()).onSizeChanged { area = it }.graphicsLayer { scaleX = z; scaleY = z; translationX = off.x; translationY = off.y })
        IconButton(close, Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape)) { Icon(Icons.Outlined.Close, "إغلاق", tint = Color.White) }
    }
}

// ---------- مشاركة الحمولة ----------
/** ما يُشارك: نص الرسالة نفسه في الموقع، ومكان صور الحمولة (الشحنة أو WH للمستودع) */
class CargoInfo(val name: String, val text: String, val ship: String, val cid: String)
fun cargoInfo(d: Data, sh: Doc, c: Doc) = CargoInfo(c.str("wcode").ifEmpty { sh.str("code") }, cargoMessage(sh, c, d.loads, d.ships, d.customers, ::tr), sh.str("code"), c.str("id"))
fun loadInfo(d: Data, r: Doc): CargoInfo { val sh = loadedIn(r, d.ships)?.let(d.ships::get); val c = sh?.let { s -> cargoOf(s).firstOrNull { it.str("wid") == r.str("id") } }
    return CargoInfo(r.str("code"), loadMessage(r, d.ships, d.customers, null, ::tr), if (c == null) "WH" else sh.str("code"), c?.str("id") ?: r.str("id")) }

private suspend fun AppModel.photoFiles(ctx: Context, list: List<Photo>, name: String): List<Uri> {
    val dir = File(papers(ctx), "photos"); withContext(Dispatchers.IO) { dir.deleteRecursively(); dir.mkdirs() }; val n = name.replace(Regex("[^\\p{L}\\p{N}_-]"), "-")
    return list.withIndex().chunked(4).flatMap { g -> coroutineScope { g.map { (i, x) -> async(Dispatchers.IO) { File(dir, "$n-${i + 1}.jpg").also { it.writeBytes(Base64.decode(api.photo(x.id, false), Base64.DEFAULT)) } } }.awaitAll() } }.map(ctx::out)
}

/** يعرض الرسالة قبل إرسالها، ويتيح إرفاق صور البضاعة إن وُجدت (عشر على الأكثر كما في الموقع) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CargoShare(model: AppModel, x: CargoInfo, close: () -> Unit) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var list by remember { mutableStateOf<List<Photo>?>(null) }; var fail by remember { mutableStateOf(false) }; var with by remember { mutableStateOf(true) }; var parcel by remember { mutableStateOf<Parcel0?>(null) }
    LaunchedEffect(x) { model.act { list = try { model.api.photos(x.ship).filter { it.cid == x.cid }.take(10) } catch (e: SessionExpired) { throw e } catch (_: ApiException) { fail = true; emptyList() } } }
    fun go(then: (Parcel0) -> Unit) = model.act(busy) { val l = if (with) list.orEmpty() else emptyList(); then(Parcel0(if (l.isEmpty()) emptyList() else model.photoFiles(ctx, l, x.name), "image/jpeg", x.text)) }
    parcel?.let { ToWhatsApp(model, it) { parcel = null; close() }; return }
    ModalBottomSheet({ if (!busy.value) close() }, sheetState = rememberModalBottomSheetState(true)) { Tray { Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
        Text("مشاركة معلومات الحمولة", style = MaterialTheme.typography.titleLarge); Panel { Text(AnnotatedString(x.text), style = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content)) }
        val l = list
        if (l == null) Row(Modifier.height(48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Muted("جارٍ البحث عن صور الحمولة…") }
        else if (l.isEmpty()) Muted(if (fail) "تعذر جلب الصور. تُرسل المعلومات وحدها" else "لا صور لهذه الحمولة. تُرسل المعلومات وحدها")
        else { Toggle("إرفاق الصور", with, { with = it }, if (with) counted(l.size, "تُرسل صورة واحدة مع المعلومات", "تُرسل صورتان مع المعلومات", "صور تُرسل مع المعلومات", "صورة تُرسل مع المعلومات") else "تُرسل المعلومات وحدها", !busy.value)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { l.forEach { f -> val b by produceState<Bitmap?>(null, f.id) { value = model.image(f.id, true) }; Box(Modifier.size(72.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant)) { b?.let { Image(it.asImageBitmap(), tr("صورة البضاعة"), Modifier.fillMaxSize().graphicsLayer { alpha = if (with) 1f else .3f }, contentScale = androidx.compose.ui.layout.ContentScale.Crop) } } } } }
        val on = l != null && !busy.value
        Pair2 { Button({ go { parcel = it } }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = on, shape = MaterialTheme.shapes.medium) { Text(if (busy.value) "جارٍ التجهيز…" else "إرسال عبر واتساب", maxLines = 1) }
            OutlinedButton({ go { if (!send(ctx, it.files, it.mime, it.text, "")) model.say("لا يوجد تطبيق للمشاركة"); close() } }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = on, shape = MaterialTheme.shapes.medium) { Text("تطبيق آخر", maxLines = 1) } }
    } } }
}
