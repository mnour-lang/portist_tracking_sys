package com.portist.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.portist.core.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* كاميرا داخل التطبيق: صور متتالية حتى «تم»، بدل فتح تطبيق الكاميرا وتأكيد كل صورة على حدة */

/** ما بين زر التصوير والكاميرا. fault: سبب يُعرض مكان الصورة */
class Shutter { var ready by mutableStateOf(false); var fault by mutableStateOf(""); var light by mutableStateOf(false); var shoot: (File, (Boolean) -> Unit) -> Unit = { _, f -> f(false) } }
/** كاميرا الجوال، ولها بديل في الاختبارات. fine: دقة أعلى لورقة عليها كتابة أو رمز صغير */
interface Lens { fun has(c: Context): Boolean; fun lamp(c: Context): Boolean; @Composable fun View(s: Shutter, fine: Boolean, modifier: Modifier) }
object PhoneLens : Lens {
    override fun has(c: Context) = c.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    override fun lamp(c: Context) = c.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
    @Composable override fun View(s: Shutter, fine: Boolean, modifier: Modifier) {
        val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val main = remember { ContextCompat.getMainExecutor(ctx) }
        val cam = remember { LifecycleCameraController(ctx).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE); imageCaptureMode = if (fine) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            // صورة البضاعة تُصغَّر إلى 1280 قبل حفظها، فلا حاجة إلى دقة تبطئ التصوير
            imageCaptureResolutionSelector = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(if (fine) Size(4000, 3000) else Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
        } }
        DisposableEffect(cam, owner) {
            var on = true
            cam.initializationFuture.addListener({ if (on) try {
                cam.cameraSelector = if (cam.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                cam.bindToLifecycle(owner); s.ready = true
            } catch (e: Exception) { android.util.Log.e("Portist", "camera", e); s.fault = "تعذر تشغيل الكاميرا. قد يكون تطبيق آخر يستعملها" } }, main)
            s.shoot = { f, done -> cam.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), main, object : ImageCapture.OnImageSavedCallback { override fun onImageSaved(r: ImageCapture.OutputFileResults) = done(true); override fun onError(e: ImageCaptureException) { android.util.Log.e("Portist", "shot", e); done(false) } }) }
            onDispose { on = false; s.ready = false; cam.unbind() }
        }
        LaunchedEffect(s.light, s.ready) { if (s.ready) runCatching { cam.enableTorch(s.light) } }
        AndroidView({ PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FIT_CENTER; controller = cam } }, modifier)
    }
}

fun shots(c: Context) = File(c.cacheDir, "camera")
/** يفتح الكاميرا بعد إذن أندرويد؛ ومن رفضه يُرشد إلى إعدادات التطبيق */
@Composable fun rememberCamera(model: AppModel, open: () -> Unit): () -> Unit {
    val ctx = LocalContext.current; var no by remember { mutableStateOf(false) }; val go by rememberUpdatedState(open)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) go() else no = true }
    if (no) Confirm("الكاميرا غير مسموحة للتطبيق", "اسمح بها من صفحة التطبيق في إعدادات الجوال، ضمن «الأذونات». ويمكنك اختيار صور محفوظة من المعرض.", "فتح الإعدادات", false, { no = false }) { try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) } catch (_: ActivityNotFoundException) {} }
    return { if (!(ctx.applicationContext as PortistApp).lens.has(ctx)) model.say("لا توجد كاميرا على هذا الجهاز") else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) go() else ask.launch(Manifest.permission.CAMERA) }
}

/** single: صورة واحدة تكفي فتُسلَّم فور التقاطها. وإلا تتجمع الصور في الشريط حتى «تم». fine: ورقة عليها كتابة صغيرة */
@Composable fun Shots(title: String, single: Boolean, close: () -> Unit, hint: String = if (single) "اجعل الرمز واضحاً وفي وسط الصورة" else "التقط كل الصور ثم اضغط «تم»", fine: Boolean = single, done: (List<Uri>) -> Unit) {
    val ctx = LocalContext.current; val lens = remember { (ctx.applicationContext as PortistApp).lens }; val s = remember { Shutter() }; var list by rememberSaveable { mutableStateOf(emptyList<String>()) }; var ask by remember { mutableStateOf(false) }; var del by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; var bad by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope(); val touch = LocalHapticFeedback.current; val blink = remember { Animatable(0f) }; val strip = rememberLazyListState(); val white = Color.White
    // لا يبقى من مرة سابقة إلا ما في الشريط
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { val keep = list.toSet(); shots(ctx).apply { mkdirs() }.listFiles()?.forEach { if (Uri.fromFile(it).toString() !in keep) it.delete() } } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { l -> list = (list + l.map(Uri::toString)).distinct() }
    LaunchedEffect(list.size) { if (list.isNotEmpty()) strip.animateScrollToItem(list.size - 1) }
    fun leave() { if (list.isEmpty()) close() else ask = true }
    fun finish() { done(list.map(Uri::parse)) }
    fun shoot() { if (busy || !s.ready) return; busy = true; bad = false; touch.performHapticFeedback(HapticFeedbackType.LongPress); scope.launch { blink.snapTo(.8f); blink.animateTo(0f, tween(220)) }
        val f = File(shots(ctx).apply { mkdirs() }, "${System.currentTimeMillis()}.jpg"); s.shoot(f) { ok -> busy = false; if (!ok) bad = true else if (single) done(listOf(Uri.fromFile(f))) else list = list + Uri.fromFile(f).toString() } }
    BackHandler { leave() }; OnBlack(true)

    val bar: @Composable () -> Unit = { Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(::leave) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع", tint = white) }; Text(title, Modifier.weight(1f), color = white, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (lens.lamp(ctx)) IconButton({ s.light = !s.light }) { Icon(if (s.light) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff, if (s.light) "إطفاء الضوء" else "تشغيل الضوء", tint = white) } } }
    val scene: @Composable (Modifier) -> Unit = { m -> Box(m, Alignment.Center) { lens.View(s, fine, Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().alpha(blink.value).background(Color.Black)); (if (bad) "تعذر التقاط الصورة. أعد المحاولة" else s.fault).let { if (it.isNotEmpty()) Text(it, Modifier.padding(24.dp).background(Color(0xCC000000), MaterialTheme.shapes.medium).padding(16.dp, 12.dp), color = white, textAlign = TextAlign.Center) } } }
    val taken: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(80.dp), Alignment.Center) {
        if (list.isEmpty()) Text(hint, Modifier.padding(horizontal = 24.dp), color = white.copy(alpha = .8f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        else LazyRow(Modifier.fillMaxWidth(), strip, PaddingValues(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { itemsIndexed(list, { _, x -> x }) { i, x -> val b by produceState<Bitmap?>(null, x) { value = withContext(Dispatchers.IO) { runCatching { Shrink.load(ctx, Uri.parse(x), 160) }.getOrNull() } }
            Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.small).background(Color(0xFF2A3335)).clickable(onClickLabel = tr("حذف الصورة")) { del = x }) { b?.let { Image(it.asImageBitmap(), tr("الصورة ${i + 1}"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; Icon(Icons.Outlined.Close, null, Modifier.align(Alignment.TopEnd).padding(3.dp).size(18.dp).background(Color(0xB3000000), CircleShape).padding(2.dp), white) } } }
    } }
    val gal: @Composable () -> Unit = { if (!single) IconButton({ gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.size(56.dp)) { Icon(Icons.Outlined.PhotoLibrary, "من المعرض", Modifier.size(28.dp), white) } }
    val shutter: @Composable () -> Unit = { Box(Modifier.size(76.dp).border(4.dp, white.copy(alpha = if (s.ready) 1f else .4f), CircleShape).padding(9.dp).clip(CircleShape).background(white.copy(alpha = if (s.ready) 1f else .4f)).clickable(s.ready, tr("التقاط صورة"), Role.Button) { shoot() }.semanticsLabel("التقاط صورة")) }
    val end: @Composable () -> Unit = { if (!single && list.isNotEmpty()) Button(::finish, Modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("تم (${list.size})", maxLines = 1) } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) { scene(Modifier.weight(1f).fillMaxHeight()); Column(Modifier.width(220.dp).fillMaxHeight(), Arrangement.SpaceBetween, Alignment.CenterHorizontally) { bar(); taken(); shutter(); Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { gal(); end() } } }
        else Column(Modifier.fillMaxSize()) { bar(); scene(Modifier.weight(1f).fillMaxWidth()); taken(); Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 20.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { gal() }; shutter(); Box(Modifier.weight(1f), Alignment.CenterEnd) { end() } } }
    }
    if (ask) Question(counted(list.size, "صورة لم تُحفظ بعد", "صورتان لم تُحفظا بعد", "صور لم تُحفظ بعد", "صورة لم تُحفظ بعد"), "التقطت صوراً ولم تضغط «تم».", "حفظ الصور", "متابعة التصوير", "تجاهل الصور", { ask = false; finish() }, { ask = false }, { ask = false; close() })
    del?.let { x -> Confirm("حذف الصورة؟", "لم تُحفظ بعد، فلا يمكن استرجاعها.", "حذف", true, { del = null }) { list = list - x } }
}

/** صفحة سوداء: أيقونات النظام فوقها فاتحة. awake: الشاشة لا تنطفئ أثناء التصوير */
@Composable internal fun OnBlack(awake: Boolean) { val v = LocalView.current; val w = LocalContext.current.activity()?.window ?: return
    DisposableEffect(w) { val c = WindowCompat.getInsetsController(w, v); val a = c.isAppearanceLightStatusBars; val b = c.isAppearanceLightNavigationBars; val on = v.keepScreenOn
        c.isAppearanceLightStatusBars = false; c.isAppearanceLightNavigationBars = false; if (awake) v.keepScreenOn = true; onDispose { c.isAppearanceLightStatusBars = a; c.isAppearanceLightNavigationBars = b; v.keepScreenOn = on } }
}
