package com.portist.app

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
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
    private fun jpeg(b: Bitmap, max: Int, q: Int): String {
        val k = minOf(1f, max.toFloat() / maxOf(b.width, b.height)); val w = maxOf(1, (b.width * k).toInt()); val h = maxOf(1, (b.height * k).toInt())
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(b, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG)) }
        return Base64.encodeToString(ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray(), Base64.NO_WRAP)
    }
}

@Composable fun PhotosScreen(model: AppModel, d: Data, u: User, ship: String, cid: String, title: String, back: () -> Unit) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var list by remember { mutableStateOf<List<Photo>?>(null) }; var open by remember { mutableStateOf<Photo?>(null) }; var del by remember { mutableStateOf<Photo?>(null) }; var sent by remember { mutableStateOf<FieldOp?>(null) }
    var shot by rememberSaveable { mutableStateOf("") }; val edit = if (ship == "WH") u.can("wh") else u.can("ship", "deliver", "wh")
    // ما لم يصل إلى الخادم: صور صُوّرت دون شبكة، وقد تكون الحمولة نفسها لم تصل بعد
    val mine = d.ops.filter { it.kind == FieldOp.Kind.PHOTO && it.on(ship, cid) }; val unsent = d.ops.any { it.kind == FieldOp.Kind.LOAD && it.id == cid }
    suspend fun load() { if (!unsent) list = model.api.photos(ship).filter { it.cid == cid } }
    LaunchedEffect(ship, cid) { model.act(busy) { load() } }; val n = mine.count { it.waiting }; var before by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) { if (n < before) model.act { load() }; before = n }
    val prep = remember { mutableStateOf(false) }; val idle = !busy.value && !prep.value
    fun upload(uris: List<Uri>) { if (uris.isNotEmpty()) model.act(prep) { uris.forEach { x -> model.outbox.add(FieldOp.photo(u, ship, cid, title), withContext(Dispatchers.IO) { Shrink.run(ctx, x) }) } } }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it && shot.isNotEmpty()) upload(listOf(Uri.parse(shot))) }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { upload(it) }
    // كل صورة ملف باسم الحمولة أو العميل وتاريخ التصوير
    val saver = rememberSaver(model); fun save(x: Photo) = model.act(prep) {
        val f = File(File(papers(ctx), "out"), "${title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "-").trim('-')}-${java.time.Instant.ofEpochMilli(x.ts).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}-${x.id.filter(Char::isLetterOrDigit).takeLast(4)}.jpg"); val s = model.api.photo(x.id, false)
        withContext(Dispatchers.IO) { f.parentFile!!.run { deleteRecursively(); mkdirs() }; f.writeBytes(Base64.decode(s, Base64.DEFAULT)) }; open = null; saver(listOf(f), "image/jpeg")
    }
    Page("صور ${own(title)}", back, busy = busy.value, bottom = { if (edit) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
        Button({
            val dir = File(ctx.cacheDir, "camera").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(dir, "${System.currentTimeMillis()}.jpg")); shot = uri.toString()
            try { cam.launch(uri) } catch (e: android.content.ActivityNotFoundException) { model.say("لا يوجد تطبيق كاميرا على هذا الجهاز") }
        }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = idle, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("التقاط صورة") }
        OutlinedButton({ gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = idle, shape = MaterialTheme.shapes.medium) { Text("من المعرض") }
    } } }) { p ->
        if (mine.isEmpty() && (list?.isEmpty() == true || unsent)) Box(Modifier.padding(p)) { if (u.customer) Empty("لا صور بعد", "تظهر صور بضاعتك هنا فور إضافتها") else Empty("لا صور لهذه الحمولة", "صوّر البضاعة لتوثيق حالتها. لا تظهر الصور في الفواتير، ويراها العميل في حسابه إن كان له حساب دخول") }
        LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(mine, { it.id }) { o -> val b by produceState<Bitmap?>(null, o.id) { value = model.outbox.thumb(o.id) }
                Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant).clickable { sent = o }) { b?.let { Image(it.asImageBitmap(), tr("صورة لم تُرسل بعد"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { if (o.waiting) Tag("لم تُرسل بعد", Tone.WAIT) else Tag("لم تُقبل", Tone.BAD) } }
            }
            items(list.orEmpty(), { it.id }) { x ->
            val b by produceState<Bitmap?>(null, x.id) { value = model.image(x.id, true) }
            Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClickLabel = tr("فتح الصورة")) { open = x }) { b?.let { Image(it.asImageBitmap(), tr(if (x.by.isEmpty()) "صورة البضاعة" else "صورة من ${own(x.by)}"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        } }
    }
    open?.let { x -> Dialog({ open = null }, DialogProperties(usePlatformDefaultWidth = false)) {
        val b by produceState<Bitmap?>(null, x.id) { value = model.image(x.id, true); model.image(x.id, false)?.let { value = it } }; var z by remember { mutableFloatStateOf(1f) }; var off by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val ts = rememberTransformableState { k, pan, _ -> z = (z * k).coerceIn(1f, 5f); off = if (z == 1f) androidx.compose.ui.geometry.Offset.Zero else off + pan }
        Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) { val w = androidx.compose.ui.graphics.Color.White; IconButton({ open = null }) { Icon(Icons.Outlined.Close, "إغلاق", tint = w) }; Text("${own(x.by)}  ${clock(x.ts)}", Modifier.weight(1f), color = w); IconButton({ save(x) }, enabled = !prep.value) { Icon(Icons.Outlined.Download, "حفظ على الجوال", tint = w) }; if (edit) IconButton({ del = x }) { Icon(Icons.Outlined.Delete, "حذف الصورة", tint = w) } }
            Box(Modifier.weight(1f).fillMaxWidth().clip(androidx.compose.ui.graphics.RectangleShape).transformable(ts), Alignment.Center) { val i = b; if (i == null) CircularProgressIndicator() else Image(i.asImageBitmap(), tr("صورة البضاعة"), Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z; translationX = off.x; translationY = off.y }) }
        }
    } }
    sent?.let { o -> Confirm("صورة لم تصل إلى الخادم", if (o.waiting) "تُرسل وحدها عند عودة الشبكة. إن حذفتها الآن فلن تُرسل." else "لم يقبلها الخادم: ${term(o.note)}", "حذف", true, { sent = null }) { model.act(busy) { model.outbox.discard(o.id) } } }
    del?.let { x -> Confirm("حذف الصورة؟", "تُحذف نهائياً من الخادم.", "حذف", true, { del = null }) { open = null; model.act(busy) { model.api.deletePhoto(x.id); load(); model.say("حُذفت الصورة") } } }
}
