package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Dns
import okhttp3.Protocol
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** شبكات واي فاي لا تصل إلى كل عناوين الخادم: التطبيق يصل من العنوان الذي يعمل، ولا يُرسل حفظاً مرتين */
class RoadTest {
    private val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    private val own = HeldCertificate.Builder().commonName("portist").addSubjectAlternativeName("portist.test").addSubjectAlternativeName("localhost").build()
    private val phone = HandshakeCertificates.Builder().addTrustedCertificate(own.certificate).build()
    private val open = ArrayList<AutoCloseable>()
    @AfterTest fun shut() = open.asReversed().forEach { runCatching { it.close() } }

    /** خادم على عنوان محلي: يعدّ ما وصله، وعند العمليات في cut يقطع الاتصال بعد تنفيذ الطلب وفي منتصف الرد. mum: يصله الطلب ولا يردّ */
    private inner class Office(ip: String, cert: HeldCertificate = own, h2: Boolean = true, val cut: Set<String> = emptySet(), val say: String = """{"ok":1}""", val code: Int = 200, val mum: Boolean = false) {
        /** ما وصله من طلبات التطبيق، وasked: كم مرة سُئل هل يردّ */
        val got: MutableList<String> = Collections.synchronizedList(ArrayList()); val asked = AtomicInteger(); private val gate = CountDownLatch(1)
        init { MockWebServer().also { open += it; open += AutoCloseable(gate::countDown) }.run {
            useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory()); protocols = if (h2) listOf(Protocol.HTTP_2, Protocol.HTTP_1_1) else listOf(Protocol.HTTP_1_1)
            dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "GET") return MockResponse.Builder().code(204).build()
                val a = Regex("\"a\":\"(\\w+)\"").find(request.body!!.utf8())!!.groupValues[1]; if (a == "usalt") asked.incrementAndGet() else got += a; if (mum) gate.await()
                return MockResponse.Builder().code(code).body(say).apply { if (a in cut) onResponseBody(SocketEffect.CloseSocket()) }.build()
            } }
            start(InetAddress.getByName(ip), this@RoadTest.port)
        } }
    }
    /** عنوان لا يردّ على طلب الاتصال أصلاً */
    private fun hole(ip: String) { val s = ServerSocket(port, 1, InetAddress.getByName(ip)); open += s; repeat(4) { open += Socket().also { k -> try { k.connect(InetSocketAddress(ip, port), 200) } catch (_: Exception) {} } } }
    /** عنوان يقبل الاتصال ثم يصمت */
    private fun mute(ip: String) { open += ServerSocket(port, 50, InetAddress.getByName(ip)) }

    /** خدمة أسماء تعطي هذه العناوين لاسم الخادم. وlocalhost موقع آخر يعمل */
    private fun names(vararg ip: String) = Dns { h -> (if (h == "localhost") listOf("127.0.0.1") else ip.toList()).map(InetAddress::getByName) }
    private val lost = Dns { throw UnknownHostException(it) }
    private fun api(names: Dns, spare: List<String> = emptyList(), known: String = "", keep: (String) -> Unit = {}, greet: Int = 700) = Api("https://portist.test:$port/api", 1) { "t" }.also {
        it.road = Road("portist.test", known, keep, names, spare, greet) { sslSocketFactory(phone.sslSocketFactory(), phone.trustManager).proxy(Proxy.NO_PROXY) }
    }
    private fun Api.order() = road.lookup("portist.test").map { it.hostAddress }
    /** الاتصال الخامل يُغلق بعد 3 ثوانٍ، وهنا نغلقه فوراً */
    private fun Api.idle() = road.http.connectionPool.evictAll()
    private fun within(ms: Long, b: suspend () -> Unit) { val t = System.currentTimeMillis(); runBlocking { b() }; val d = System.currentTimeMillis() - t; assertTrue(d < ms, "استغرق $d") }

    @Test fun `an address that never answers does not stop the app`() {
        hole("127.0.0.2"); val o = Office("127.0.0.1"); val a = api(names("127.0.0.2", "127.0.0.1"))
        within(4_000) { a.call("kvput") }; assertEquals(listOf("kvput"), o.got)
        assertEquals("127.0.0.1", a.order().first(), "بعدها يبدأ بما عمل")
    }

    @Test fun `an address that accepts and stays silent is given up in seconds, then avoided`() {
        mute("127.0.0.2"); val o = Office("127.0.0.1"); val a = api(names("127.0.0.2", "127.0.0.1"))
        within(4_000) { a.call("kvput") }; assertEquals(listOf("kvput"), o.got); assertEquals(listOf("127.0.0.1"), a.order())
        a.idle(); within(600) { a.call("sig") }
        assertEquals(7_000, Road::class.java.getDeclaredField("greet").apply { isAccessible = true }.get(Api("https://portist.test/api") { null }.road), "مهلة التطبيق نفسه")
    }

    @Test fun `many silent addresses are asked together, not one after another`() {
        listOf("127.0.0.2", "127.0.0.3", "127.0.0.4", "127.0.0.5", "127.0.0.6").forEach(::mute); val o = Office("127.0.0.1"); var kept = ""
        val a = api(names("127.0.0.2", "127.0.0.3"), listOf("127.0.0.4", "127.0.0.5", "127.0.0.6", "127.0.0.1"), keep = { kept = it }, greet = 1_500)
        within(3_000) { a.call("kvput") }; assertEquals(listOf("kvput"), o.got); assertEquals("127.0.0.1", kept); a.idle(); within(600) { a.call("sig") }
        // لا طريق أبداً: يقول ذلك بعد مهلة واحدة وبحث واحد، ولا يبحث كل طلب وحده
        val b = api(names("127.0.0.2", "127.0.0.3"), listOf("127.0.0.4", "127.0.0.5", "127.0.0.6"), greet = 1_500); o.asked.set(0)
        within(9_000) { kotlinx.coroutines.coroutineScope { (1..4).map { async { assertFailsWith<NetworkException> { b.call("kvput") } } }.awaitAll() } }
    }

    @Test fun `a stranger in the place of the server gets nothing`() {
        // شبكة تحجب الموقع فتعطي عنوان صفحة الحجب، أو خادم آخر على عنوان قديم
        val fake = HeldCertificate.Builder().commonName("portist").addSubjectAlternativeName("portist.test").build(); val other = HeldCertificate.Builder().addSubjectAlternativeName("block.test").build()
        val x = Office("127.0.0.2", fake); val y = Office("127.0.0.3", other); val o = Office("127.0.0.1")
        runBlocking { api(names("127.0.0.2"), listOf("127.0.0.3", "127.0.0.1")).call("login", "h" to "secret") }
        assertEquals(listOf("login"), o.got)
        runBlocking { assertFailsWith<NetworkException> { api(names("127.0.0.2")).call("login", "h" to "secret") } }; for (z in listOf(x, y)) assertEquals(0, z.got.size + z.asked.get())
    }

    @Test fun `a network that does not know the server's name`() {
        val o = Office("127.0.0.1"); runBlocking {
            api(lost, known = "127.0.0.1").call("kvput"); api(lost, spare = listOf("127.0.0.1")).call("kvput"); assertEquals(2, o.got.size)
            assertFailsWith<NetworkException> { api(lost).call("sig") }
        }
        // خدمة أسماء لا تجيب: ينتظرها مرة واحدة، ثم يستخدم ما عمل
        val a = api(Dns { Thread.sleep(60_000); emptyList() }, known = "127.0.0.1"); within(4_000) { a.call("sig") }; a.idle(); within(600) { a.call("sig") }
    }

    @Test fun `what worked is kept for a network that gives only dead addresses`() {
        Office("127.0.0.1"); var kept = ""; runBlocking { api(names("127.0.0.1"), keep = { kept = it }).call("sig") }; assertEquals("127.0.0.1", kept)
        // بعد إعادة التشغيل يبدأ بما عمل، ولو أعطت الشبكة غيره: لا ينتظر عنواناً صامتاً من جديد
        mute("127.0.0.2"); mute("127.0.0.3"); var writes = 0; val a = api(names("127.0.0.2", "127.0.0.3"), known = kept, keep = { writes++ }, greet = 3_000)
        within(2_000) { a.call("kvput") }; assertEquals(listOf("127.0.0.1", "127.0.0.2", "127.0.0.3"), a.order()); assertEquals(0, writes, "لا يُكتب ما لم يتغيّر")
        // وإن لم يعد يعمل، كأن انتقل الخادم عنه، تبع التطبيق ما تعطيه الشبكة
        hole("127.0.0.4"); val b = api(names("127.0.0.1"), known = "127.0.0.4", keep = { kept = it }); within(2_000) { b.call("kvput") }; assertEquals("127.0.0.1 127.0.0.4", kept)
        // العناوين الأخرى المعروفة لا تُجرَّب ما دام للشبكة عنوان لم يتعذّر
        assertEquals(listOf("127.0.0.5"), api(names("127.0.0.5"), listOf("127.0.0.9")).order())
    }

    @Test fun `a save is sent once whatever breaks, and a read finds another way`() {
        for (h2 in listOf(true, false)) {
            val all = setOf("rsave", "rlist"); val x = Office("127.0.0.2", h2 = h2, cut = all); val o = Office("127.0.0.1", h2 = h2); val dns = names("127.0.0.2", "127.0.0.1")
            runBlocking {
                assertFailsWith<NetworkException> { api(dns).call("rsave") }; assertEquals(listOf("rsave") to emptyList<String>(), x.got.toList() to o.got.toList(), "h2=$h2")
                val a = api(dns); a.call("rlist"); assertEquals(listOf("rsave", "rlist") to listOf("rlist"), x.got.toList() to o.got.toList(), "h2=$h2"); a.call("rsave"); assertEquals("rsave", o.got.last())
            }
            shut(); open.clear()
        }
    }

    @Test fun `an answer that is not the server's leads to another address`() {
        val x = Office("127.0.0.2", say = "<html>Security Checkpoint</html>", code = 403); val o = Office("127.0.0.1"); val dns = names("127.0.0.2", "127.0.0.1")
        runBlocking {
            val a = api(dns); a.call("list"); assertEquals(listOf("list") to listOf("list"), x.got.toList() to o.got.toList()); assertEquals(listOf("127.0.0.1"), a.order())
            assertEquals("الخادم لا يستجيب الآن (403)", assertFailsWith<NetworkException> { api(dns).call("save") }.message)
        }
    }

    @Test fun `after a full outage the app starts over`() {
        val a = api(names("127.0.0.2", "127.0.0.3"), listOf("127.0.0.4")); runBlocking { repeat(2) { assertFailsWith<NetworkException> { a.call("sig") }; assertFailsWith<NetworkException> { a.call("kvput") } } }
        val o = Office("127.0.0.3"); within(4_000) { a.call("sig"); a.idle(); a.call("kvput") }; assertEquals(listOf("sig", "kvput"), o.got)
    }

    @Test fun `many requests at once`() {
        hole("127.0.0.2"); val o = Office("127.0.0.1"); val a = api(names("127.0.0.2", "127.0.0.1"))
        within(5_000) { kotlinx.coroutines.coroutineScope { (1..8).map { async { a.call("list") } }.awaitAll() } }; assertEquals(8, o.got.size)
    }

    @Test fun `the check says what stops each address`() {
        hole("127.0.0.2"); mute("127.0.0.3"); val x = Office("127.0.0.4", HeldCertificate.Builder().addSubjectAlternativeName("block.test").build()); Office("127.0.0.5", say = "<html>", code = 403); val o = Office("127.0.0.1", say = "<html>"); val there = "https://elsewhere.test:$port/"
        val c = runBlocking { api(names("127.0.0.2", "127.0.0.3"), listOf("127.0.0.4", "127.0.0.5", "127.0.0.6", "127.0.0.1")).checkup(there) }
        assertEquals(listOf(Reach.SILENT, Reach.SILENT, Reach.INSECURE, Reach.ERROR, Reach.REFUSED, Reach.ERROR), c.probes.map { it.reach }, c.report(emptyList())); assertFalse(c.outside || c.ok); assertEquals(0, x.asked.get()); assertTrue(o.got.isEmpty())
        val t = c.report(listOf("Portist 1.0.6")); assertTrue(t.startsWith("Portist 1.0.6\nserver: portist.test\nrequest: failed after ") && "dns: 127.0.0.2, 127.0.0.3" in t && "127.0.0.5: HTTP 403 (" in t && "127.0.0.2: connect SocketTimeoutException" in t && "127.0.0.3: tls SocketTimeoutException" in t, t); assertFalse("\"t\"" in t)
        // موقع آخر يعمل من الشبكة نفسها، والخادم يردّ من عنوان لم تعطه خدمة الأسماء
        shut(); open.clear(); Office("127.0.0.1", say = """{"salt":"x"}"""); val ok = runBlocking { api(names("127.0.0.2"), listOf("127.0.0.1")).checkup("https://localhost:$port/") }
        assertTrue(ok.ok && ok.outside, ok.report(emptyList())); assertEquals(listOf(Reach.REFUSED, Reach.OK), ok.probes.map { it.reach }); assertEquals("هذه الشبكة لا تصل إلى بعض عناوين الخادم، فيستخدم التطبيق ما يردّ منها.", ok.verdict(NetState.FINE).second)
    }

    @Test fun `a server that never answers is not blamed on the network`() {
        val o = Office("127.0.0.1", mum = true); val t = System.currentTimeMillis(); val c = runBlocking { api(names("127.0.0.1")).checkup("https://localhost:$port/", 3) }; val ms = System.currentTimeMillis() - t
        assertTrue(!c.ok && c.outside && o.asked.get() > 0 && ms < 6_000, "$ms ms\n" + c.report(emptyList())); assertEquals(listOf(Reach.ERROR), c.probes.map { it.reach }, c.report(emptyList()))
        assertEquals("الخادم لا يردّ كما يجب", c.verdict(NetState.FINE).first)
    }

    @Test fun `the verdict says who has to act`() {
        fun say(net: NetState, outside: Boolean, ok: Boolean, vararg r: Reach, why: String = "") = Checkup("h", ok, 1, listOf("0"), r.mapIndexed { i, x -> Probe("$i", x, 1, why) }, outside).verdict(net)
        val sick = arrayOf(Reach.SILENT, Reach.REFUSED, Reach.INSECURE)
        assertEquals("الخادم يردّ من هذه الشبكة.", say(NetState.FINE, true, true, Reach.OK, Reach.SILENT).second); assertEquals("هذه الشبكة لا تصل إلى بعض عناوين الخادم، فيستخدم التطبيق ما يردّ منها.", say(NetState.DEAD, false, true, Reach.SILENT, Reach.OK).second)
        for ((want, got) in listOf(
            "الاتصال بالخادم يعمل" to say(NetState.NONE, false, true, *sick),
            "الهاتف غير متصل بالإنترنت" to say(NetState.NONE, false, false, *sick), "هذه الشبكة تطلب تسجيل الدخول" to say(NetState.PORTAL, false, false, *sick),
            "الاتصال بالخادم متقطع" to say(NetState.FINE, true, false, Reach.OK, *sick), "الخادم لا يردّ كما يجب" to say(NetState.FINE, true, false, Reach.ERROR, *sick),
            "تاريخ الهاتف أو ساعته غير صحيح" to say(NetState.FINE, false, false, Reach.INSECURE, why = "tls SSLHandshakeException: x < CertificateNotYetValidException: Certificate not valid until 2026"),
            "الهاتف يمنع التطبيق من هذه الشبكة" to say(NetState.FINE, true, false, Reach.BLOCKED), "الهاتف يمنع التطبيق من هذه الشبكة" to say(NetState.BLOCKED, false, false, *sick),
            "هذه الشبكة لا تصل إلى خادم النظام" to say(NetState.FINE, true, false, *sick), "هذه الشبكة لا تصل إلى خادم النظام" to say(NetState.DEAD, true, false, *sick),
            "التطبيق لا يصل إلى أي موقع من هذه الشبكة" to say(NetState.FINE, false, false, *sick), "هذه الشبكة بلا إنترنت" to say(NetState.DEAD, false, false, *sick),
        )) assertEquals(want, got.first)
    }

    @Test fun `spare addresses belong to the real site only`() {
        assertTrue(Road.SPARE.size == 9 && Road.SPARE.all { it.matches(Regex("\\d+(\\.\\d+){3}")) })
        fun spare(u: String) = Road::class.java.getDeclaredField("spare").apply { isAccessible = true }.get(Api(u) { null }.road)
        assertEquals(Road.SPARE, spare("https://x.vercel.app/api")); assertEquals(emptyList<String>(), spare("https://x.example.com/api")); assertEquals(emptyList<String>(), spare("http://localhost:8791/api"))
    }
}
