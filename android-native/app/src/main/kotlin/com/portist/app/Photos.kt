package com.portist.app

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** تصغير الصورة وتصحيح دورانها بالمقاسات نفسها المستخدمة في الموقع: 1280 بكسل وأقل من 700 ألف حرف */
object Shrink {
    fun run(ctx: Context, uri: Uri): Pair<String, String> {
        val b = load(ctx, uri, 1280)
        var full = jpeg(b, 1280, 80); if (full.length > 700_000) full = jpeg(b, 1280, 60); if (full.length > 700_000) full = jpeg(b, 1000, 50)
        return full to jpeg(b, 240, 70)
    }
    /** صورة الختم كما يحفظها الموقع: أطول ضلع 300 بكسل، وتبقى شفافيتها */
    fun stamp(ctx: Context, uri: Uri): Bitmap { val b = load(ctx, uri, 300); val k = minOf(1f, 300f / maxOf(b.width, b.height)); return if (k == 1f) b else Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) }
    fun png(b: Bitmap): String = Base64.encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Base64.NO_WRAP)

    fun load(ctx: Context, uri: Uri, max: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) throw ApiException("تعذر قراءة الصورة")
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
        val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: throw ApiException("تعذر قراءة الصورة")
        val deg = try { ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0 } catch (e: Exception) { 0 }
        return if (deg == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
    }
    /** صفحة مستند: مقاس الموقع نفسه (2200 بكسل)، فتبقى الأرقام الصغيرة على الورقة مقروءة */
    fun page(ctx: Context, uri: Uri, to: File) = to.writeBytes(bytes(load(ctx, uri, 2200), 2200, 75))
    private fun jpeg(b: Bitmap, max: Int, q: Int): String = Base64.encodeToString(bytes(b, max, q), Base64.NO_WRAP)
    private fun bytes(b: Bitmap, max: Int, q: Int): ByteArray {
        val k = minOf(1f, max.toFloat() / maxOf(b.width, b.height)); val w = maxOf(1, (b.width * k).toInt()); val h = maxOf(1, (b.height * k).toInt())
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(out).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(b, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG)) }
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
    }
}

@Composable fun PhotosScreen(model: AppModel, d: Data, u: User, ship: String, cid: String, title: String, back: () -> Unit, docs: (() -> Unit)? = null) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var list by remember { mutableStateOf<List<Photo>?>(null) }; var open by remember { mutableStateOf<Photo?>(null) }; var del by remember { mutableStateOf<Photo?>(null) }; var sent by remember { mutableStateOf<FieldOp?>(null) }
    var shooting by rememberSaveable { mutableStateOf(false) }; var direct by rememberSaveable { mutableStateOf(false) }; val edit = if (ship == "WH") u.can("wh") else u.can("ship", "deliver", "wh")
    // ما لم يصل إلى الخادم: صور صُوّرت دون شبكة، وقد تكون الحمولة نفسها لم تصل بعد
    val mine = d.ops.filter { it.kind == FieldOp.Kind.PHOTO && it.on(ship, cid) }; val unsent = d.ops.any { it.kind == FieldOp.Kind.LOAD && it.id == cid }
    suspend fun load() { list = model.api.photos(ship).filter { it.cid == cid } }
    LaunchedEffect(ship, cid) { if (!unsent) model.act(busy) { load() } }
    // due: كم صورة ستظهر في النهاية. ما لم يصل منها له مكانه من لحظة التقاطه، فلا تقفز القائمة أثناء التجهيز والإرسال
    val prep = remember { mutableStateOf(false) }; var due by remember { mutableIntStateOf(0) }; val coming = (due - mine.size - list.orEmpty().size).coerceAtLeast(0); val grid = rememberLazyGridState()
    LaunchedEffect(ship, cid) { model.outbox.sent.filter { it.on(ship, cid) || it.id == cid }.conflate().collect {
        for (i in 0..2) try { load(); break } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: ApiException) { delay(1000L shl i) }
        // وصل كل ما صُوّر: لا مكان ينتظر، ولو حذف زميل صورة أثناء الإرسال
        if (!prep.value && model.outbox.of(u.id).first().none { it.kind == FieldOp.Kind.PHOTO && it.on(ship, cid) }) due = 0
    } }
    // صورة لا تُقرأ لا تمنع حفظ التي بعدها
    fun upload(uris: List<Uri>) { if (uris.isNotEmpty()) model.act(prep) { var n = 0; var miss: Exception? = null; due = mine.size + list.orEmpty().size + uris.size
        uris.forEach { x -> try { model.outbox.add(FieldOp.photo(u, ship, cid, title), withContext(Dispatchers.IO) { Shrink.run(ctx, x) }); n++ } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { miss = e; due-- } }
        miss?.let { if (n == 0) throw it; model.say("لم تُحفظ كل الصور: $n من ${uris.size} فقط. ${term((it as? ApiException)?.message ?: "تعذر قراءة الصورة")}") } } }
    val cam = rememberCamera(model) { shooting = true }
    // جاء من «حفظ وتصوير البضاعة»: الكاميرا مباشرة، ومن أغلقها بلا صور عاد إلى حيث كان
    LaunchedEffect(Unit) { if (model.shoot == cid && cid.isNotEmpty()) { model.shoot = ""; direct = true; cam() } }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { upload(it) }
    // كل صورة ملف باسم الحمولة أو العميل وتاريخ التصوير
    val saver = rememberSaver(model); fun save(x: Photo) = model.act(prep) {
        val f = File(File(papers(ctx), "out"), "${title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-')}-${java.time.Instant.ofEpochMilli(x.ts).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}-${x.id.filter(Char::isLetterOrDigit).takeLast(4)}.jpg"); val s = model.api.photo(x.id, false)
        withContext(Dispatchers.IO) { f.parentFile!!.run { deleteRecursively(); mkdirs() }; f.writeBytes(Base64.decode(s, Base64.DEFAULT)) }; open = null; saver(listOf(f), "image/jpeg")
    }
    if (shooting) { Shots("صور ${own(title)}", false, { shooting = false; if (direct) back() }) { shooting = false; direct = false; upload(it) }; return }
    val full = open; if (full != null) Album(model, list.orEmpty(), full, !prep.value, { open = null }, ::save, if (edit) ({ del = it }) else null)
    else Page("صور ${own(title)}", back, busy = busy.value, actions = { if (docs != null) IconButton(docs) { Icon(Icons.Outlined.Description, "المستندات") } }, bottom = { if (edit) Dock { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button({ direct = false; cam() }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = !prep.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("التقاط صور") }
        OutlinedButton({ gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = !prep.value, shape = MaterialTheme.shapes.medium) { Text("من المعرض") }
    } } }) { p ->
        if (mine.isEmpty() && coming == 0 && (list?.isEmpty() == true || unsent)) Box(Modifier.padding(p)) { if (u.customer) Empty("لا صور بعد", "تظهر صور بضاعتك هنا فور إضافتها", Icons.Outlined.PhotoCamera) else Empty("لا صور لهذه الحمولة", "صوّر البضاعة لتوثيق حالتها. لا تظهر الصور في الفواتير، ويراها العميل في حسابه إن كان له حساب دخول", Icons.Outlined.PhotoCamera) }
        LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize().padding(p), grid, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(mine, { it.id }) { o -> val b by produceState<Bitmap?>(null, o.id) { value = model.outbox.thumb(o.id) }
                Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).clickable { sent = o }) { b?.let { Image(it.asImageBitmap(), tr("صورة لم تُرسل بعد"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { if (o.waiting) Tag("لم تُرسل بعد", Tone.WAIT) else Tag("لم تُقبل", Tone.BAD) } }
            }
            items(coming, { "coming$it" }) { Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).semanticsLabel("جارٍ التجهيز…"), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
            items(list.orEmpty(), { it.id }) { x ->
            val b by produceState<Bitmap?>(null, x.id) { value = model.image(x.id, true) }
            Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClickLabel = tr("فتح الصورة")) { open = x }) { b?.let { Image(it.asImageBitmap(), tr(if (x.by.isEmpty()) "صورة البضاعة" else "صورة من ${own(x.by)}"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        } }
    }
    sent?.let { o -> Confirm("صورة لم تصل إلى الخادم", if (o.waiting) "تُرسل وحدها عند عودة الشبكة. إن حذفتها الآن فلن تُرسل." else "لم يقبلها الخادم: ${term(o.note)}", "حذف", true, { sent = null }) { due = 0; model.act(busy) { model.outbox.discard(o.id) } } }
    del?.let { x -> Confirm("حذف الصورة؟", "تُحذف نهائياً من الخادم.", "حذف", true, { del = null }) { open = null; due = 0; model.act(busy) { model.api.deletePhoto(x.id); load(); model.say("حُذفت الصورة") } } }
}

/** الصور كاملة: السحب ينتقل بينها، واللمستان أو الإصبعان للتكبير */
@Composable private fun Album(model: AppModel, list: List<Photo>, first: Photo, idle: Boolean, close: () -> Unit, save: (Photo) -> Unit, remove: ((Photo) -> Unit)?) {
    BackHandler(onBack = close); OnBlack(false)
    val page = rememberPagerState(list.indexOfFirst { it.id == first.id }.coerceAtLeast(0)) { list.size }; val x = list.getOrNull(page.currentPage) ?: return LaunchedEffect(Unit) { close() }; var free by remember { mutableStateOf(true) }; val w = Color.White
    Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) { Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(close) { Icon(Icons.Outlined.Close, "إغلاق", tint = w) }; Text("${own(x.by)}  ${clock(x.ts)}", Modifier.weight(1f), color = w); IconButton({ save(x) }, enabled = idle) { Icon(Icons.Outlined.Download, "حفظ على الجوال", tint = w) }; if (remove != null) IconButton({ remove(x) }) { Icon(Icons.Outlined.Delete, "حذف الصورة", tint = w) } }
        HorizontalPager(page, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp, userScrollEnabled = free, key = { list[it].id }) { i -> val y = list[i]; val here = i == page.settledPage
            val b by produceState<Bitmap?>(null, y.id) { value = model.image(y.id, true); model.image(y.id, false)?.let { value = it } }; Zoomable(b, "الصورة ${i + 1} من ${list.size}", here) { free = it }
        }
        if (list.size > 1) Text("${page.currentPage + 1} من ${list.size}", Modifier.fillMaxWidth().padding(12.dp), color = w, textAlign = TextAlign.Center)
    }; Messages(Modifier.align(Alignment.BottomCenter)) }
}
/** صورة أو صفحة بعرض الشاشة: الإصبعان للتكبير، واللمستان تكبّران ما تحت الإصبع. here: هي المعروضة الآن. free: بحجمها فيُسمح بالانتقال عنها */
@Composable internal fun Zoomable(b: Bitmap?, label: String, here: Boolean, free: (Boolean) -> Unit) {
    var z by remember { mutableFloatStateOf(1f) }; var off by remember { mutableStateOf(Offset.Zero) }; var area by remember { mutableStateOf(IntSize.Zero) }
    fun zoom(k: Float, o: Offset) { z = k.coerceIn(1f, 5f); val mx = area.width * (z - 1) / 2; val my = area.height * (z - 1) / 2; off = Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my)); free(z == 1f) }
    // ما تُرك مكبَّراً يعود إلى حجمه عند الانتقال عنه
    LaunchedEffect(here) { if (!here && z != 1f) { z = 1f; off = Offset.Zero } }
    val ts = rememberTransformableState { k, pan, _ -> val n = (z * k).coerceIn(1f, 5f); zoom(n, off * (n / z) + pan) }
    Box(Modifier.fillMaxSize().clip(androidx.compose.ui.graphics.RectangleShape).onSizeChanged { area = it }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { at -> if (z > 1f) zoom(1f, Offset.Zero) else zoom(2.5f, (Offset(area.width / 2f, area.height / 2f) - at) * 1.5f) }) }.transformable(ts, canPan = { z > 1f }), Alignment.Center) { if (b == null) CircularProgressIndicator() else Image(b.asImageBitmap(), tr(label), Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z; translationX = off.x; translationY = off.y }) }
}
