package com.portist.core

import okhttp3.Call
import okhttp3.Connection
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/** رحلة طلب واحد. sent: خرج شيء منه نحو الخادم، فقد يكون نفّذه. via: العنوان الذي سلكه */
internal class Trip { @Volatile var sent = false; @Volatile var via: InetAddress? = null }

/** عمل لا يمكن قطعه، كسؤال خدمة الأسماء: لا يُنتظر أكثر من المهلة. وإن فشل أو تأخر فالنتيجة none */
internal fun <T> inTime(seconds: Long, none: T, run: () -> T): T {
    val f = FutureTask(run); thread(isDaemon = true) { f.run() }
    return try { f.get(seconds, TimeUnit.SECONDS) } catch (_: TimeoutException) { none } catch (_: ExecutionException) { none }
}

/**
 * الطريق إلى الخادم. له عناوين كثيرة، وبعض شبكات الواي فاي لا تصل إلا إلى بعضها: عنوان لا يردّ، أو يقبل الاتصال ثم يصمت، أو شبكة لا تعرف اسم الخادم.
 * يبدأ التطبيق بالعنوان الذي عمل، ويجرّب بقية ما أعطته الشبكة، وإن تعذّرت سأل كل العناوين المعروفة معاً وسلك أول ما يردّ.
 * شهادة الخادم تُفحص باسمه مهما كان العنوان، فلا يحلّ خادم آخر محله ولا يصله شيء من الطلب.
 * known وkeep: ما عمل من قبل، يُقرأ عند التشغيل ويُحفظ كلما تغيّر. greet: مهلة أول رد بعد فتح الاتصال، بالمللي ثانية.
 */
internal class Road(
    val host: String, known: String = "", private val keep: (String) -> Unit = {}, private val names: Dns = Dns.SYSTEM,
    private val spare: List<String> = if (host.endsWith(".vercel.app")) SPARE else emptyList(), private val greet: Int = 7_000, setup: OkHttpClient.Builder.() -> Unit = {},
) : Dns {
    /** ردّ منها الخادم فعلاً، الأحدث أولاً */
    private var good = known.split(' ').filter { it.matches(IP) }
    private val bad = HashSet<String>()
    /** آخر عنوان عمل منذ تشغيل التطبيق، وفارغ إن تعذّر بعدها */
    private var now: String? = null
    private var found = emptyList<InetAddress>(); private var asked = 0L

    val http: OkHttpClient = OkHttpClient.Builder().dns(this)
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
        // لا إعادة بعد خروج الطلب: إعادة طلب حفظ قد تُنشئ وصلاً أو تسليماً مكرراً. أما تجربة عنوان آخر قبل خروجه فآمنة، وتجري وحدها
        .retryOnConnectionFailure(false).eventListenerFactory { c -> c.request().let { if (it.url.host.equals(host, true)) Watch(it.tag(Trip::class.java)) else EventListener.NONE } }.apply(setup).build()
        // فحص الشهادة كما هو في الجوال، لا يتغيّر إلا مهلة المصافحة
        .let { it.newBuilder().sslSocketFactory(Greeting(it.sslSocketFactory, greet), it.x509TrustManager!!).build() }

    /** يُجرَّب كل عنوان بعد الذي قبله بربع ثانية، والأسرع يُستخدم */
    override fun lookup(hostname: String): List<InetAddress> {
        // وسيط (proxy) تضبطه الشبكة، لا الخادم
        if (!hostname.equals(host, true)) return names.lookup(hostname)
        val l = given(if (synchronized(this) { now } != null) 600_000 else 0)
        return synchronized(this) {
            val all = (l + good.map(InetAddress::getByName)).distinctBy { it.hostAddress }; if (all.isEmpty()) throw UnknownHostException(host)
            // آخر ما عمل أولاً ولو لم تعطه الشبكة: قد لا يعمل من هذا الواي فاي غيره
            val top = now ?: good.firstOrNull()
            // تعذّرت كلها: قد تكون الشبكة نفسها انقطعت، فيُبدأ من جديد
            all.filter { it.hostAddress !in bad }.ifEmpty { bad.clear(); all }.sortedBy { it.hostAddress != top }
        }
    }

    /** جواب خدمة الأسماء في الشبكة، ولا تُسأل من جديد إن كان عمره أقل من age. وإن فشلت أو صمتت فالجواب فارغ، ويمضي التطبيق بالعناوين التي يعرفها: ثانيتان إن كان منها ما عمل، وإلا خمس */
    private fun given(age: Long): List<InetAddress> {
        synchronized(this) { if (System.currentTimeMillis() - asked in 0 until age) return found }
        return inTime(if (synchronized(this) { good.isEmpty() }) 5 else 2, emptyList()) { names.lookup(host) }.also { synchronized(this) { found = it; asked = System.currentTimeMillis() } }
    }

    /** ردّ الخادم من هذا العنوان. IPv6 لا يُحفظ: بعض شبكات الجوال تولّده لنفسها فقط */
    fun worked(a: InetAddress?) {
        val s = a?.hostAddress ?: return
        val l = synchronized(this) { bad -= s; now = s; if (a !is Inet4Address || good.firstOrNull() == s) return; good = (listOf(s) + good).distinct().take(4); good.joinToString(" ") }
        keep(l)
    }
    fun failed(a: InetAddress?) { val s = a?.hostAddress ?: return; synchronized(this) { bad += s; if (now == s) now = null } }

    private val hunt = Any(); private var none = 0L
    /** تعذّر الطريق المعتاد: يُرسل r، وهو طلب لا يغيّر شيئاً، إلى كل العناوين المعروفة معاً، ويُسلك أول ما يردّ. بحث واحد لكل الطلبات المنتظرة. false: لا طريق الآن */
    fun search(r: Request): Boolean {
        synchronized(hunt) {
            if (synchronized(this) { now } != null) return true
            if (System.currentTimeMillis() - none in 0..3_000) return false
            val all = all(given(30_000)); if (spare.isEmpty() && all.size < 2) return false
            val calls = all.map { only(it, 12, EventListener.NONE).newCall(r) }; val done = LinkedBlockingQueue<Int>()
            calls.forEachIndexed { i, c -> thread(isDaemon = true) { done.put(try { c.execute().use { if (it.body.string().trimStart().startsWith("{")) i else -1 } } catch (_: Exception) { -1 }) } }
            var i = -1; for (c in calls) { i = done.take(); if (i >= 0) break }
            calls.forEach { it.cancel() }; if (i >= 0) worked(all[i]) else none = System.currentTimeMillis()
            return i >= 0
        }
    }
    private fun all(l: List<InetAddress>) = (l + (synchronized(this) { good } + spare).map(InetAddress::getByName)).distinctBy { it.hostAddress }
    private fun only(a: InetAddress, seconds: Long, l: EventListener) = http.newBuilder().dns { listOf(a) }.proxy(Proxy.NO_PROXY).connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS)).callTimeout(seconds, TimeUnit.SECONDS).eventListener(l).build()

    /** ما تعطيه خدمة الأسماء الآن، ثم كل العناوين المعروفة */
    fun addresses(): Pair<List<InetAddress>, List<InetAddress>> { val l = given(0); return l to all(l) }
    /** يجرّب عنواناً واحداً وحده بطلب حقيقي، ويعيد أين توقف. وما توقف بعد المصافحة فمن الخادم لا من الشبكة: شهادته وصلت سليمة */
    fun probe(a: InetAddress, r: Request, seconds: Long = 20): Probe {
        var step = "connect"; val t = System.nanoTime(); fun end(x: Reach, why: String) = Probe(a.hostAddress, x, (System.nanoTime() - t) / 1_000_000, why)
        val c = only(a, seconds, object : EventListener() { override fun secureConnectStart(call: Call) { step = "tls" }; override fun requestHeadersStart(call: Call) { step = "http" } })
        return try { c.newCall(r).execute().use { x ->
            if (x.body.string().trimStart().startsWith("{")) end(Reach.OK, "OK") else end(Reach.ERROR, listOfNotNull("HTTP ${x.code}", x.header("x-vercel-mitigated"), x.header("x-vercel-error"), x.header("server")).joinToString(" "))
        } } catch (e: Exception) {
            val why = generateSequence<Throwable>(e) { it.cause }.take(5).joinToString(" < ") { "${it.javaClass.simpleName}: ${it.message}" }
            end(when {
                listOf("EPERM", "EACCES", "not permitted", "Permission denied").any { it in why } -> Reach.BLOCKED
                step == "http" -> Reach.ERROR
                why.contains("timeout", true) || why.contains("timed out", true) -> Reach.SILENT
                step == "connect" -> Reach.REFUSED; else -> Reach.INSECURE
            }, "$step $why".take(260))
        }
    }

    private inner class Watch(private val trip: Trip?) : EventListener() {
        private val start = System.nanoTime()
        override fun requestHeadersStart(call: Call) { trip?.sent = true }
        override fun connectionAcquired(call: Call, connection: Connection) { trip?.via = connection.route().takeIf { it.proxy.type() == Proxy.Type.DIRECT }?.socketAddress?.address }
        override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?, ioe: IOException) {
            // «Socket closed» و«canceled»: سبقه عنوان آخر فأُلغي، ولم يتعذّر
            if (proxy.type() != Proxy.Type.DIRECT || ioe.message?.lowercase() in setOf("socket closed", "canceled")) return
            failed(inetSocketAddress.address)
            // استهلك عنوان صامت المهلة: البقية تُسأل معاً في search، لا واحداً بعد آخر
            if (trip != null && trip.via == null && System.nanoTime() - start >= greet * 1_000_000L) call.cancel()
        }
    }

    /** عنوان يقبل الاتصال ثم يصمت: لا يُنتظر رده على المصافحة إلا greet، لا دقيقة القراءة كاملة. وبعد المصافحة يضبط OkHttp مهلته. (أندرويد 8.0 يتجاهل المهلة إن ضُبطت على الاتصال قبل تشفيره) */
    private class Greeting(private val b: SSLSocketFactory, private val greet: Int) : SSLSocketFactory() {
        private fun Socket.brief() = apply { soTimeout = greet }
        override fun getDefaultCipherSuites(): Array<String> = b.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = b.supportedCipherSuites
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket = b.createSocket(s, host, port, autoClose).brief()
        override fun createSocket(host: String, port: Int): Socket = b.createSocket(host, port).brief()
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = b.createSocket(host, port, localHost, localPort).brief()
        override fun createSocket(host: InetAddress, port: Int): Socket = b.createSocket(host, port).brief()
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = b.createSocket(address, port, localAddress, localPort).brief()
    }

    companion object {
        private val IP = Regex("\\d+(\\.\\d+){3}")
        /** عناوين تخدم كل مواقع vercel.app: الأول قديم معروف، والبقية من بلاغات مستخدمي Vercel لا من وثائقها. لا تُسأل إلا بعد تعذّر ما أعطته الشبكة */
        val SPARE = listOf("76.76.21.21") + listOf(3, 67, 131, 195).flatMap { listOf("216.198.79.$it", "64.29.17.$it") }
    }
}
