package com.portist.app

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** التطبيق كما هو، متصلاً بخادم محلي بدل الموقع */
open class TestApp : PortistApp() {
    override fun onCreate() { if (Said.lang.isNotEmpty()) { getSharedPreferences("ui", 0).edit().putString("lang", Said.lang).commit(); Said.start() }; org.robolectric.Shadows.shadowOf(this).grantPermissions(android.Manifest.permission.CAMERA); super.onCreate() }
    override val lens get() = FakeLens
    override val pdf get() = FakePdf
    override val google get() = FakePhone
    override val server get() = LocalServer.url; override val outside get() = Elsewhere.url; override val rateSources get() = listOf(com.portist.core.RateSource("open.er-api.com", FakeRates.url, "", ""))
}

/** خدمات Google على جوال الاختبار، وهي غائبة ما لم يطلبها. والرسالة تصل إلى الخدمة كما يوصلها أندرويد: في خيط خلفي */
object FakePhone : Google {
    const val ID = "cAbCdEfGhIjKlMnOpQrS01"
    @Volatile var here = false; @Volatile var fail: Exception? = null; @Volatile var forgotten = 0; lateinit var service: PushService
    /** جوال فيه خدمات Google */
    fun turnOn() { service = org.robolectric.Robolectric.setupService(PushService::class.java); here = true }
    override fun ready(c: android.content.Context) = here
    /** يردّ بعد قليل كما يردّ Google، للسبب نفسه المذكور في Elsewhere */
    override suspend fun register() { kotlinx.coroutines.delay(200); fail?.let { throw it }; kotlin.concurrent.thread { Thread.sleep(200); service.onRegistered(ID) } }
    override fun forget() { forgotten++ }
    fun receive(m: Map<String, String>) = kotlin.concurrent.thread { service.onMessageReceived(com.google.firebase.messaging.RemoteMessage.Builder(ID).setData(m).build()) }.join()
}
/** بديل Google عند الخادم المحلي (tests/fake-google.js): ما أرسله الخادم إلى الجوالات، ويُضبط ردّه */
object FakeGoogle {
    fun ask(set: String = ""): List<com.portist.core.Doc> = java.net.URI(LocalServer.url.replace("/api", "/google")).toURL().openConnection().run { if (set.isNotEmpty()) { doOutput = true; getOutputStream().use { it.write(set.toByteArray()) } }; kotlinx.serialization.json.Json.parseToJsonElement(getInputStream().bufferedReader().readText()).let { l -> (l as kotlinx.serialization.json.JsonArray).map { it as com.portist.core.Doc } } }
}

/** كاميرا الاختبار: كل ضغطة تكتب صورة بلون جديد، أو next إن وُضعت */
object FakeLens : Lens {
    @Volatile var next: Bitmap? = null; @Volatile var broken = false; private var n = 0
    override fun has(c: android.content.Context) = true; override fun lamp(c: android.content.Context) = true
    @Composable override fun View(s: Shutter, fine: Boolean, modifier: Modifier) {
        DisposableEffect(s) { s.shoot = { f, done -> if (broken) done(false) else { val b = next ?: Bitmap.createBitmap(1920, 1440, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf(n++ * 67f % 360, .5f, .7f))) }; f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }; done(true) } }; s.ready = true; onDispose { s.ready = false } }
        Box(modifier.background(Color(0xFF4A5558)))
    }
}

/** التطبيق متصلاً بالخادم عبر سلك يقطعه الاختبار ويعيده */
class WireApp : TestApp() { override val server get() = Wire.url }
object Wire {
    private val live = java.util.Collections.synchronizedSet(HashSet<java.net.Socket>()); @Volatile private var up = true; @Volatile private var still = false; private var door: ServerSocket? = null
    private fun open(port: Int): Int {
        val to = java.net.URI(LocalServer.url).port; val s = ServerSocket(port); val run = { b: () -> Unit -> kotlin.concurrent.thread(isDaemon = true) { try { b() } catch (_: java.io.IOException) {} } }
        run { while (true) { val c = s.accept(); if (!up) { c.close(); continue }; if (still) { live += c; continue }; val t = java.net.Socket("localhost", to); live += listOf(c, t); for ((a, b) in listOf(c to t, t to c)) run { try { pass(a, b, a === c) } finally { a.close(); b.close(); live -= setOf(a, b) } } } }
        door = s; return s.localPort
    }
    private fun pass(a: java.net.Socket, b: java.net.Socket, asks: Boolean) { val buf = ByteArray(65_536); while (true) { val n = a.getInputStream().read(buf); if (n < 0) break
        if (asks) String(buf, 0, n).let { x -> held.filter { it.word in x } }.forEach { it.asked = true; it.go.await() }; b.getOutputStream().write(buf, 0, n) } }
    private val port by lazy { open(0) }; val url get() = "http://localhost:$port/api"
    fun cut() { up = false; live.toList().forEach { it.close() } }
    /** يُفتح الاتصال ولا يأتي ردّ: كشبكة معلّقة */
    fun hang() { live.toList().forEach { it.close() }; still = true }
    /** طلب فيه word ينتظر في الطريق حتى release، وبقية الطلبات تمر */
    class Held(internal val word: String) { internal val go = java.util.concurrent.CountDownLatch(1); @Volatile var asked = false; internal set; fun release() { held -= this; go.countDown() } }
    private val held = java.util.concurrent.CopyOnWriteArraySet<Held>()
    fun hold(word: String) = Held(word).also { held += it }
    /** لا يجيب أحد أصلاً: كشبكة لا تصل إلى الخادم */
    fun shut() { check(port > 0); cut(); door!!.close() }
    fun mend() { up = true; held.toList().forEach { it.release() }; if (still) { still = false; live.toList().forEach { it.close() } }; if (door?.isClosed == true) open(port) }
}

/** موقع غير موقع الشركة، يعرف به فحص الاتصال هل في الشبكة إنترنت. يردّ بعد قليل كأي شبكة */
object Elsewhere {
    @Volatile var up = true
    val url: String by lazy {
        val web = ServerSocket(0); kotlin.concurrent.thread(isDaemon = true) { while (true) web.accept().use { c -> Thread.sleep(150); if (up) { val r = c.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit; c.getOutputStream().write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray()) } } }
        "http://localhost:${web.localPort}/"
    }
}

/** بديل محلي لمصدر أسعار الصرف */
object FakeRates {
    val url: String by lazy {
        val web = ServerSocket(0); val body = """{"result":"success","time_last_update_unix":1766534400,"rates":{"USD":1,"EUR":0.8,"TRY":40,"AED":3.6725,"GBP":0.75,"SYP":13000}}"""
        kotlin.concurrent.thread(isDaemon = true) { while (true) web.accept().use { c -> val r = c.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit; c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()) } }
        "http://localhost:${web.localPort}/"
    }
}
/** خادم المشروع نفسه ببيانات وهمية (app/src/test/seed.js)، مستقل لكل صنف اختبار فلا يغيّر اختبار بيانات غيره */
object LocalServer {
    val url: String by lazy {
        val port = ServerSocket(0).use { it.localPort }; val log = File("build/seed-$port.log").apply { parentFile.mkdirs() }
        val p = ProcessBuilder("node", "src/test/seed.js").apply { environment()["PORT"] = "$port" }.redirectErrorStream(true).redirectOutput(log).start()
        Runtime.getRuntime().addShutdownHook(Thread { p.destroy(); p.waitFor(5, TimeUnit.SECONDS); log.delete() })
        val end = System.currentTimeMillis() + 60_000
        while ("SEEDED" !in log.readText()) { check(p.isAlive && System.currentTimeMillis() < end) { "لم يعمل الخادم المحلي:\n${log.readText()}" }; Thread.sleep(100) }
        "http://localhost:$port/api"
    }
}

/** صفحات PDF يرسمها pdftoppm (حزمة poppler-utils)، فمحرك الاختبار بلا قارئ PDF. والقارئ الحقيقي يُجرَّب على جوال أو محاكٍ */
object FakePdf : PdfReader {
    override fun open(f: File): Book { val dir = kotlin.io.path.createTempDirectory("pdf").toFile(); val p = ProcessBuilder("pdftoppm", "-png", "-r", "110", f.path, "$dir/p").redirectErrorStream(true).start(); val said = p.inputStream.bufferedReader().readText()
        val l = dir.listFiles()!!.sortedBy { it.name }; if (p.waitFor() != 0 || l.isEmpty()) throw SecurityException(said)
        return object : Book { override val pages = l.size; override fun page(i: Int): Bitmap = android.graphics.BitmapFactory.decodeFile(l[i].path); override fun close() { dir.deleteRecursively() } } }
}
