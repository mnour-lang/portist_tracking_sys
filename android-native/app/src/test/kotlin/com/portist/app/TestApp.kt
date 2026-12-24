package com.portist.app

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** التطبيق كما هو، متصلاً بخادم محلي بدل الموقع */
open class TestApp : PortistApp() {
    override fun onCreate() { if (Said.lang.isNotEmpty()) { getSharedPreferences("ui", 0).edit().putString("lang", Said.lang).commit(); Said.start() }; super.onCreate() }
    override val server get() = LocalServer.url; override val outside get() = Elsewhere.url; override val rateSources get() = listOf(com.portist.core.RateSource("open.er-api.com", FakeRates.url, "", ""))
}

/** التطبيق متصلاً بالخادم عبر سلك يقطعه الاختبار ويعيده */
class WireApp : TestApp() { override val server get() = Wire.url }
object Wire {
    private val live = java.util.Collections.synchronizedSet(HashSet<java.net.Socket>()); @Volatile private var up = true; private var door: ServerSocket? = null
    private fun open(port: Int): Int {
        val to = java.net.URI(LocalServer.url).port; val s = ServerSocket(port); val run = { b: () -> Unit -> kotlin.concurrent.thread(isDaemon = true) { try { b() } catch (_: java.io.IOException) {} } }
        run { while (true) { val c = s.accept(); if (!up) { c.close(); continue }; val t = java.net.Socket("localhost", to); live += listOf(c, t); for ((a, b) in listOf(c to t, t to c)) run { try { a.getInputStream().copyTo(b.getOutputStream()) } finally { a.close(); b.close(); live -= setOf(a, b) } } } }
        door = s; return s.localPort
    }
    private val port by lazy { open(0) }; val url get() = "http://localhost:$port/api"
    fun cut() { up = false; live.toList().forEach { it.close() } }
    /** لا يجيب أحد أصلاً: كشبكة لا تصل إلى الخادم */
    fun shut() { check(port > 0); cut(); door!!.close() }
    fun mend() { up = true; if (door?.isClosed == true) open(port) }
}

/**
 * موقع غير موقع الشركة، يعرف به فحص الاتصال هل في الشبكة إنترنت.
 * يردّ بعد قليل كأي شبكة: محرك الاختبار يُكمل المؤثرات على خيط جانبي (وفي الجوال على خيط الواجهة)، فإن وصلت النتيجة أثناء أول رسم للنافذة فاتتها.
 */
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
