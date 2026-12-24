package com.portist.app

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** التطبيق كما هو، متصلاً بخادم محلي بدل الموقع */
class TestApp : PortistApp() { override val server get() = LocalServer.url }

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
