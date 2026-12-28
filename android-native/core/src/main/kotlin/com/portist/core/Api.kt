package com.portist.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.security.MessageDigest

open class ApiException(message: String) : Exception(message)
/** انقطاع أو مهلة: لا يُعرف إن كان الخادم نفّذ الطلب */
class NetworkException(message: String) : ApiException(message)
class SessionExpired : ApiException("انتهت الجلسة. سجّل الدخول من جديد")
class ConflictException(val server: Doc, val ver: Long) : ApiException("لم يُحفظ: عُدّل هذا السجل من جهاز آخر. ارجع وافتحه من جديد ثم أعد التعديل")
class ExistsException : ApiException("الرقم مستخدم لسجل آخر")

fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** known وkeep: عناوين الخادم التي عملت من قبل، يحفظها التطبيق على الجوال بين تشغيل وآخر */
class Api(private val url: String, internal val pause: Long = 800, known: String = "", keep: (String) -> Unit = {}, private val token: () -> String?) {
    internal var road = Road(URI(url).host, known, keep)
    @Volatile private var alive = 0L
    private val json = Json { ignoreUnknownKeys = true }
    private val text = "text/plain;charset=utf-8".toMediaType()

    suspend fun call(action: String, vararg p: Pair<String, Any?>): Doc = send(token(), action, *p)
    /** بلا رمز الجلسة: الخادم يقبل الرمز بدل كلمة السر، فلا تُفحص الكلمة إلا من دونه */
    suspend fun anonymous(action: String, vararg p: Pair<String, Any?>): Doc = send(null, action, *p)

    private suspend fun send(t: String?, action: String, vararg p: Pair<String, Any?>): Doc = withContext(Dispatchers.IO) {
        var body = doc(*p).with("a" to action)
        if (t != null) body = body.with("tok" to t)
        val start = System.currentTimeMillis(); var i = 0; fun late(s: Int) = System.currentTimeMillis() - start > s * 1000
        while (true) {
            val trip = Trip()
            try { return@withContext once(body, t != null, trip) } catch (e: NetworkException) {
                road.failed(trip.via); alive = 0   // فالمحاولة التالية على اتصال جديد
                // القراءة تُعاد، وقد تصل من عنوان آخر. والحفظ لا يُعاد إلا إن لم يخرج من الجوال أصلاً. ولا تبدأ محاولة بعد 20 ثانية: الموظف ينتظر
                if (++i == 3 || action !in READS && trip.sent || late(20)) throw e
                kotlinx.coroutines.delay(if (i == 1) pause else pause * 3)
                // لم يُفتح اتصال أصلاً: يُبحث عن طريق آخر. وإن لم يوجد وقد طال الانتظار فلا فائدة من المحاولة
                if ((!trip.sent || i == 2) && !road.search(ask()) && late(5)) throw e
            }
        }
        @Suppress("UNREACHABLE_CODE") EMPTY
    }

    private fun post(body: Doc) = Request.Builder().url(url).post(body.toString().toRequestBody(text))
    /** طلب لا يغيّر شيئاً ولا يحمل رمز الدخول: للسؤال هل يردّ الخادم */
    internal fun ask() = post(doc("a" to "usalt", "user" to "")).build()
    private fun once(body: Doc, authed: Boolean, trip: Trip): Doc {
        // الخادم يغلق الاتصال الخامل بعد ثوانٍ، والجوال يقطعه إن نام أو بدّل شبكته: طلب يخرج عليه يضيع. فبعد 3 ثوانٍ يُفتح اتصال جديد
        if (System.currentTimeMillis() - alive !in 0..3_000) road.http.connectionPool.evictAll()
        val raw = try {
            road.http.newCall(post(body).tag(Trip::class.java, trip).build()).execute().use { r ->
                val s = r.body.string(); alive = System.currentTimeMillis()
                if (r.code == 413) throw ApiException("الملف أكبر من الحد المسموح")
                if (!r.isSuccessful && !s.trimStart().startsWith("{")) throw NetworkException("الخادم لا يستجيب الآن (${r.code})")
                s
            }
        } catch (e: IOException) { throw NetworkException("لا يوجد اتصال بالخادم. تحقق من الإنترنت")
        } catch (e: SecurityException) { throw NetworkException("لا يوجد اتصال بالخادم. تحقق من الإنترنت") }   // هاتف يمنع التطبيق من الشبكة
        val j = try { json.parseToJsonElement(raw) as? JsonObject } catch (e: Exception) { null } ?: throw NetworkException("رد غير مفهوم من الخادم")
        road.worked(trip.via)
        val err = j.str("err").ifEmpty { j.str("error") }
        if (err.isNotEmpty()) throw when {
            err == "conflict" -> ConflictException(j.obj("d"), j.long("ver"))
            err == "exists" -> ExistsException()
            err == "deleted" -> ApiException("حُذف هذا السجل من جهاز آخر")
            authed && err.contains("غير مصرّح") -> SessionExpired()
            else -> ApiException(err)
        }
        return j
    }

    private companion object {
        val READS = setOf("list", "rlist", "get", "rget", "shlist", "kvget", "sig", "inbox", "phlist", "phget", "tklist", "chlist", "cmlist", "tkstaff", "usalt", "ulist", "snaplist", "snapget", "syslog", "blobstat", "next", "dlvlist", "dlvprep",
            // ما بعد dcget يكتب، وإعادته لا تكرر شيئاً: الجزء برقمه، والباقي يضع القيمة نفسها مرة ثانية
            "dclist", "dcmiss", "dcget", "dcadd", "dcset", "dcneed", "dcdel")
    }
}
