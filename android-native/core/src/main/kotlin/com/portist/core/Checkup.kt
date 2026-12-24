package com.portist.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Request

/** ما حدث مع عنوان واحد من عناوين الخادم. ERROR: وصل الطلب إلى الخادم ولم يردّ رداً سليماً. BLOCKED: الهاتف نفسه منع التطبيق. INSECURE: انقطعت المصافحة المشفّرة أو لم تكن الشهادة شهادة الخادم */
enum class Reach { OK, SILENT, REFUSED, BLOCKED, INSECURE, ERROR }
class Probe(val address: String, val reach: Reach, val ms: Long, val detail: String)

/** الشبكة كما يعرفها الهاتف: لا شبكة، أو الهاتف يمنع التطبيق منها، أو تطلب تسجيل دخول، أو لا يرى فيها إنترنت، أو تعمل */
enum class NetState { NONE, BLOCKED, PORTAL, DEAD, FINE }

/** نتيجة فحص الاتصال. ok: وصل طلب عادي كما يرسله التطبيق. given: ما أعطته خدمة الأسماء. outside: يصل التطبيق من هذه الشبكة إلى موقع آخر */
class Checkup(val host: String, val ok: Boolean, val ms: Long, val given: List<String>, val probes: List<Probe>, val outside: Boolean) {
    private fun any(r: Reach) = probes.any { it.reach == r }

    /** الخلاصة وما يُفعل، بكلام يفهمه الموظف */
    fun verdict(net: NetState): Pair<String, String> = when {
        ok && probes.all { it.reach == Reach.OK || it.address !in given } -> "الاتصال بالخادم يعمل" to "الخادم يردّ من هذه الشبكة."
        ok -> "الاتصال بالخادم يعمل" to "هذه الشبكة لا تصل إلى بعض عناوين الخادم، فيستخدم التطبيق ما يردّ منها."
        net == NetState.NONE -> "الهاتف غير متصل بالإنترنت" to "شغّل الواي فاي أو بيانات الهاتف، ثم أعد الفحص."
        net == NetState.PORTAL -> "هذه الشبكة تطلب تسجيل الدخول" to "افتح المتصفح وأكمل الدخول إلى الشبكة، ثم أعد الفحص."
        any(Reach.OK) -> "الاتصال بالخادم متقطع" to "ردّ الخادم مرة ولم يردّ أخرى. أعد المحاولة، أو جرّب شبكة أخرى."
        any(Reach.ERROR) -> "الخادم لا يردّ كما يجب" to "وصل التطبيق إلى الخادم، لكنه لم يردّ رداً سليماً. أعد المحاولة بعد قليل، وإن تكرر فأرسل نتيجة الفحص إلى من يتابع النظام."
        probes.any { "NotYetValid" in it.detail || "CertificateExpired" in it.detail } -> "تاريخ الهاتف أو ساعته غير صحيح" to "اضبط التاريخ والوقت تلقائياً من إعدادات الهاتف، ثم أعد الفحص."
        net == NetState.BLOCKED || any(Reach.BLOCKED) -> "الهاتف يمنع التطبيق من هذه الشبكة" to "افتح إعدادات الهاتف، ثم التطبيقات، ثم Portist، ثم استخدام البيانات، واسمح له بالواي فاي وبيانات الهاتف."
        outside -> "هذه الشبكة لا تصل إلى خادم النظام" to "الإنترنت يعمل عليها، لكن الطريق إلى الخادم مقطوع في الراوتر أو عند مزوّد الإنترنت. استخدم بيانات الهاتف، وأرسل نتيجة الفحص إلى من يتابع النظام."
        net == NetState.FINE -> "التطبيق لا يصل إلى أي موقع من هذه الشبكة" to "الهاتف يقول إن فيها إنترنت، فقد يكون هو من يمنع التطبيق: افتح إعدادات الهاتف، ثم التطبيقات، ثم Portist، ثم استخدام البيانات، وتأكد أن الواي فاي وبيانات الهاتف مسموحان له."
        else -> "هذه الشبكة بلا إنترنت" to "الهاتف متصل بها، لكنها لا تصل إلى الإنترنت. جرّب شبكة أخرى أو بيانات الهاتف."
    }
    /** لمن يتابع النظام: سطور تقنية، بلا بيانات الشركة ولا رمز الدخول. about: التطبيق والهاتف والشبكة */
    fun report(about: List<String>) = (about + "server: $host" + "request: ${if (ok) "OK in" else "failed after"} $ms ms" + "other site: ${if (outside) "OK" else "no answer"}" + "dns: ${given.joinToString(", ").ifEmpty { "no answer" }}" + probes.map { "${it.address}: ${it.detail} (${it.ms} ms)" }).joinToString("\n")

    companion object {
        /** موقع يسأله أندرويد نفسه ليعرف إن كان في الشبكة إنترنت: لا يُرسل إليه شيء من التطبيق */
        const val OUTSIDE = "https://www.gstatic.com/generate_204"
    }
}

/** طلب عادي كما يرسله التطبيق، ومعه كل عنوان معروف للخادم وحده، وموقع آخر. كلها معاً، ولا يطول الانتظار أكثر من seconds */
suspend fun Api.checkup(outside: String = Checkup.OUTSIDE, seconds: Long = 30): Checkup = withContext(Dispatchers.IO) {
    val t = System.nanoTime(); val live = async { inTime(seconds, false) { runBlocking { try { anonymous("usalt", "user" to ""); true } catch (e: ApiException) { e !is NetworkException } } } to (System.nanoTime() - t) / 1_000_000 }
    val other = async { inTime(12, false) { road.http.newCall(Request.Builder().url(outside).build()).execute().use { it.code == 204 } } }
    val (given, all) = road.addresses(); val probes = all.map { a -> async { road.probe(a, ask(), minOf(20, seconds)) } }.awaitAll()
    val (ok, ms) = live.await(); Checkup(road.host, ok, ms, given.map { it.hostAddress }, probes, other.await())
}
