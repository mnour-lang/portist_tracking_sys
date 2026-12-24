package com.portist.app

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** التطبيق كما هو، متصلاً بخادم محلي بدل الموقع */
class TestApp : PortistApp() { override val server get() = LocalServer.url; override val rateSources get() = listOf(com.portist.core.RateSource("open.er-api.com", FakeRates.url, "", "")) }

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
