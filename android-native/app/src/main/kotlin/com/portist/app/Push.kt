package com.portist.app

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.portist.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/*
 * التنبيهات الفورية. لحظة صدور الخبر يرسل الخادم رسالة عبر Google توقظ التطبيق ولو كان مغلقاً. لا تحمل إلا نوع الخبر ورقم الإشعار،
 * والتطبيق يجلب التفاصيل من خادم الشركة بالفحص نفسه الذي يعمل كل 15 دقيقة (InboxWorker). ذلك الفحص باقٍ، وعليه وحده يعتمد جوال بلا خدمات Google.
 */

/** ما يلزم من خدمات Google على الجوال. الاختبارات تضع مكانها بديلاً */
interface Google {
    /** بُنيت النسخة بإعدادات Firebase، وعلى الجوال خدمات Google */
    fun ready(c: Context): Boolean
    /** يسجّل الجوال، ثم يصل رقمه إلى Push.named. يرمي إن رفض Google أو لم يردّ */
    suspend fun register()
    /** لم يعد لهذا الجوال صاحب في النظام: يتوقف وصول الرسائل إليه */
    fun forget()
}
object PhoneGoogle : Google {
    override fun ready(c: Context) = FirebaseApp.getApps(c).isNotEmpty() && GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(c) == ConnectionResult.SUCCESS
    override suspend fun register() { FirebaseMessaging.getInstance().register().await() }
    override fun forget() { FirebaseMessaging.getInstance().unregister() }
}

/** يستدعيها أندرويد عند وصول رسالة من Google، ولو كان التطبيق مغلقاً، وفي خيط خلفي */
class PushService : FirebaseMessagingService() {
    private val app get() = application as PortistApp
    override fun onRegistered(installationId: String) = Push.named(app, installationId)
    override fun onMessageReceived(message: RemoteMessage) = Push.arrived(app, message.data)
    /** تراكمت رسائل كثيرة والجوال مغلق فحُذفت قبل تسليمها */
    override fun onDeletedMessages() = InboxWorker.now(app)
}

/** هل يصل التنبيه إلى هذا الجوال فوراً، وما المانع إن لم يصل */
enum class Bell { ON, NO_KEY, NO_GOOGLE, REFUSED, OFFLINE }
/** why: رمز رفض Google، أو سبب الخادم حين لا مفتاح صالحاً عنده. muted: الإشعارات موقوفة في إعدادات الجوال. held: الجوال يمنع التطبيق من العمل في الخلفية */
class Alerts(val bell: Bell, val why: String, val muted: Boolean, val held: Boolean)

object Push {
    private const val DAY = 86_400_000L; private const val HOUR = 3_600_000L
    /** ينتهي عمل الرسالة قبل أن يوقفه أندرويد (20 ثانية) */
    private const val PATIENCE = 10_000L
    /** رقم إشعار التسليم كما يصدره الخادم. ما عداه لا يُعرض ولا يُفتح */
    private val NO = Regex("[A-Z]+-\\d+")
    private fun prefs(c: Context) = c.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val line = Mutex()
    private val answer = MutableStateFlow<Pair<Bell, String>?>(null)
    private val _tested = MutableStateFlow(0L)
    /** وقت وصول آخر تنبيه تجريبي */
    val tested: StateFlow<Long> = _tested
    /** آخر ما عُرف: يرسل الخادم إلى هذا الجوال فوراً */
    fun on(c: Context) = prefs(c).getBoolean("on", false)

    /** عند الدخول وفتح التطبيق ومع كل فحص دوري. المسجَّل يُترك يوماً، ومن ينتظر مفتاح الخادم يُسأل عنه كل ساعة */
    fun start(app: PortistApp, now: Boolean = false) {
        val u = app.sessions.current?.user ?: return; val p = prefs(app); val age = System.currentTimeMillis() - p.getLong("at", 0)
        if (!now && p.getString("uid", "") == u.id && age in 0 until if (on(app)) DAY else HOUR) return
        if (app.google.ready(app)) app.scope.launch { try { app.google.register() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Portist", "push: ${reason(e)}") } }
    }
    /** قبل تسجيل الخروج: يتوقف الخادم عن تنبيه هذا الجوال. وإن لم يصله ذلك فأول رسالة تصل بعده تكفي (arrived) */
    fun stop(app: PortistApp) {
        val p = prefs(app); val id = p.getString("id", null); val token = app.sessions.current?.token; p.edit().clear().apply()
        if (id != null && token != null) app.scope.launch { line.withLock { try { app.aside(token).phoneOff(id) } catch (_: ApiException) {} } }
    }
    /** وصل رقم هذا الجوال لدى Google، جديداً أو كما كان: يُرسل إلى الخادم باسم من دخل */
    fun named(app: PortistApp, id: String) { prefs(app).edit().putString("id", id).apply(); hold(app) { answer.value = line.withLock { tell(app, id) } } }
    private suspend fun tell(app: PortistApp, id: String): Pair<Bell, String> {
        val off = Bell.OFFLINE to ""; val u = app.sessions.current?.user ?: return off
        fun keep(on: Boolean) { if (app.sessions.current?.user?.id == u.id) prefs(app).edit().putString("id", id).putString("uid", u.id).putLong("at", System.currentTimeMillis()).putBoolean("on", on).apply() }
        return try { val x = app.portist.phoneOn(id, BuildConfig.VERSION_NAME); keep(x.on); if (x.on) Bell.ON to "" else Bell.NO_KEY to x.why }
        catch (e: NetworkException) { off } catch (e: SessionExpired) { off } catch (e: ApiException) { keep(false); Bell.NO_KEY to "" }   // خادم أقدم لا يعرف العملية
    }

    /** يسجّل الجوال من جديد وينتظر ردّ Google ثم الخادم */
    suspend fun look(app: PortistApp): Alerts {
        val nm = app.getSystemService(NotificationManager::class.java); val muted = !nm.areNotificationsEnabled() || nm.getNotificationChannel(InboxWorker.NOTICES)?.importance == NotificationManager.IMPORTANCE_NONE
        val held = Build.VERSION.SDK_INT >= 28 && app.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        suspend fun ask(): Pair<Bell, String> {
            if (!app.google.ready(app)) return Bell.NO_GOOGLE to ""
            answer.value = null
            try { if (withTimeoutOrNull(20_000) { app.google.register(); true } == null) return Bell.REFUSED to "TIMEOUT" } catch (e: CancellationException) { throw e } catch (e: Exception) { return Bell.REFUSED to reason(e) }
            return withTimeoutOrNull(20_000) { answer.filterNotNull().first() } ?: (Bell.OFFLINE to "")
        }
        val (bell, why) = ask(); return Alerts(bell, why, muted, held)
    }
    private fun reason(e: Throwable) = generateSequence(e) { it.cause }.last().let { it.message ?: it.javaClass.simpleName }.lineSequence().first().take(120)
    /** يطلب تنبيهاً تجريبياً يمر بالطريق كله: الخادم، ثم Google، ثم هذا الجوال */
    suspend fun test(app: PortistApp) { val p = prefs(app)
        try { app.portist.phoneTest(p.getString("id", "").orEmpty()) }
        catch (e: ApiException) { if (e !is NetworkException && e !is SessionExpired) { p.edit().remove("at").apply(); if (e.message!!.contains("لم يعد هذا الجوال")) app.google.forget() }; throw e }   // فيُسجَّل من جديد عند فتح التطبيق
    }

    /** وصلت رسالة. يُجلب خبرها الآن، وإن تعذر قال التنبيه رقم الإشعار وحده، ثم يُعاد الفحص عند عودة الشبكة */
    fun arrived(app: PortistApp, data: Map<String, String>) {
        if (app.sessions.current == null) { if (app.google.ready(app)) app.google.forget(); return }
        val why = Ping.of(data["k"])
        if (why == Ping.TEST) { _tested.value = System.currentTimeMillis(); InboxWorker.notify(app, 4, "Portist", "التنبيهات الفورية تعمل على هذا الجوال", channel = InboxWorker.NOTICES); return }
        if (MainActivity.visible) { app.nudge(); return }
        val end = hold(app, true) { InboxWorker.check(app, why) }; if (end == InboxWorker.Checked.DONE) return
        val text = if (end == InboxWorker.Checked.EXPIRED) SessionExpired().message!! else "فيه جديد. المسه لعرض التفاصيل"
        if (why == Ping.NOTICE) InboxWorker.blind(app, data["no"].orEmpty().split(',').filter(NO::matches), text) else if (end == InboxWorker.Checked.EXPIRED) InboxWorker.notify(app, 1, "Portist", text)
        if (end != InboxWorker.Checked.EXPIRED) InboxWorker.now(app)
    }
    /**
     * أندرويد قد يغلق التطبيق فور انتهاء الخدمة، فتنتظر العمل في خيطها. وما طال يكمل وحده إن بقي التطبيق.
     * stop: يُلغى ما طال، فلا يأتي متأخراً فوق ما عُرض بدله. ومن تجاوز الشبكة قبل الإلغاء يُنتظر حتى يعرض ما عنده
     */
    private fun <T> hold(app: PortistApp, stop: Boolean = false, work: suspend () -> T): T? {
        var out: T? = null; val j = app.scope.launch { try { out = work() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.e("Portist", "push", e) } }
        runBlocking { withTimeoutOrNull(PATIENCE) { j.join() } ?: if (stop) { j.cancel(); withTimeoutOrNull(500) { j.join() } } else null }
        return if (j.isCompleted) out else null
    }
}
