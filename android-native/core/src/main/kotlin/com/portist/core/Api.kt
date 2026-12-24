package com.portist.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

open class ApiException(message: String) : Exception(message)
/** انقطاع أو مهلة: لا يُعرف إن كان الخادم نفّذ الطلب */
class NetworkException(message: String) : ApiException(message)
class SessionExpired : ApiException("انتهت الجلسة. سجّل الدخول من جديد")
class ConflictException(val server: Doc, val ver: Long) : ApiException("لم يُحفظ: عُدّل هذا السجل من جهاز آخر. ارجع وافتحه من جديد ثم أعد التعديل")
class ExistsException : ApiException("الرقم مستخدم لسجل آخر")

fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

class Api(private val url: String, internal val pause: Long = 800, private val token: () -> String?) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
        // لا إعادة تلقائية: إعادة طلب حفظ قد تُنشئ وصلاً أو تسليماً مكرراً
        .retryOnConnectionFailure(false)
        .eventListenerFactory { c -> object : EventListener() { override fun requestHeadersStart(call: Call) { c.request().tag(Trip::class.java)?.sent = true } } }.build()
    /** sent: خرج شيء من الطلب نحو الخادم، فقد يكون نفّذه */
    private class Trip { @Volatile var sent = false }
    @Volatile private var alive = 0L
    private val json = Json { ignoreUnknownKeys = true }
    private val text = "text/plain;charset=utf-8".toMediaType()

    suspend fun call(action: String, vararg p: Pair<String, Any?>): Doc = send(token(), action, *p)
    /** بلا رمز الجلسة: الخادم يقبل الرمز بدل كلمة السر، فلا تُفحص الكلمة إلا من دونه */
    suspend fun anonymous(action: String, vararg p: Pair<String, Any?>): Doc = send(null, action, *p)

    private suspend fun send(t: String?, action: String, vararg p: Pair<String, Any?>): Doc = withContext(Dispatchers.IO) {
        var body = doc(*p).with("a" to action)
        if (t != null) body = body.with("tok" to t)
        val start = System.currentTimeMillis(); var i = 0
        while (true) {
            val trip = Trip()
            try { return@withContext once(body, t != null, trip) } catch (e: NetworkException) {
                // القراءة تُعاد. والحفظ لا يُعاد إلا إن لم يخرج من الجوال أصلاً، ولم يطل انتظار الموظف
                if (++i == 3 || action !in READS && (trip.sent || System.currentTimeMillis() - start > 5_000)) throw e
            }
            kotlinx.coroutines.delay(if (i == 1) pause else pause * 3)
        }
        @Suppress("UNREACHABLE_CODE") EMPTY
    }

    private fun once(body: Doc, authed: Boolean, trip: Trip): Doc {
        // الخادم يغلق الاتصال الخامل بعد ثوانٍ، والجوال يقطعه إن نام أو بدّل شبكته: طلب يخرج عليه يضيع. فبعد 3 ثوانٍ يُفتح اتصال جديد
        if (System.currentTimeMillis() - alive !in 0..3_000) http.connectionPool.evictAll()
        val raw = try {
            http.newCall(Request.Builder().url(url).tag(Trip::class.java, trip).post(body.toString().toRequestBody(text)).build()).execute().use { r ->
                val s = r.body?.string().orEmpty(); alive = System.currentTimeMillis()
                if (r.code == 413) throw ApiException("الملف أكبر من الحد المسموح")
                if (!r.isSuccessful && !s.trimStart().startsWith("{")) throw NetworkException("الخادم لا يستجيب الآن (${r.code})")
                s
            }
        } catch (e: IOException) { throw NetworkException("لا يوجد اتصال بالخادم. تحقق من الإنترنت") }
        val j = try { json.parseToJsonElement(raw) as? JsonObject } catch (e: Exception) { null } ?: throw NetworkException("رد غير مفهوم من الخادم")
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
        val READS = setOf("list", "rlist", "get", "rget", "shlist", "kvget", "sig", "inbox", "phlist", "phget", "tklist", "chlist", "cmlist", "tkstaff", "usalt", "ulist", "snaplist", "snapget", "syslog", "blobstat", "next")
    }
}
