package com.portist.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.*
import com.portist.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

open class PortistApp : Application(), Configuration.Provider {
    override val workManagerConfiguration get() = Configuration.Builder().build()
    val sessions by lazy { SessionStore(this) }
    /** الاختبارات توجّهه إلى خادم محلي */
    protected open val server: String get() = BuildConfig.API_URL
    val site get() = server.removeSuffix("/api")
    open val rateSources: List<RateSource> get() = RATE_SOURCES
    /** موقع غير موقع الشركة: يقول فحص الاتصال به هل في الشبكة إنترنت */
    open val outside: String get() = Checkup.OUTSIDE
    /** عناوين الخادم التي ردّت على هذا الجوال، فيبدأ بها بعد إعادة تشغيله */
    private val roads by lazy { getSharedPreferences("net", Context.MODE_PRIVATE) }
    val api by lazy { Api(server, known = roads.getString("ok", null).orEmpty(), keep = { roads.edit().putString("ok", it).apply() }) { sessions.current?.token } }
    /** الاختبارات تضع مكانها كاميرا تكتب صورة جاهزة */
    open val lens: Lens get() = PhoneLens
    /** محرك الاختبار لا يرسم ملفات PDF، فله بديل */
    open val pdf: PdfReader get() = PhonePdf
    val portist by lazy { Portist(api) { sessions.current?.user } }
    /** الخادم برمز جلسة أُغلقت على هذا الجوال، لما يلزم بعد تسجيل الخروج */
    fun aside(token: String) = Portist(Api(server, known = roads.getString("ok", null).orEmpty()) { token }) { null }
    /** الاختبارات تضع مكانها بديلاً */
    open val google: Google get() = PhoneGoogle
    /** عمل لا يرتبط بشاشة */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _nudges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** استجد خبر على الخادم والتطبيق مفتوح: يُحدَّث المعروض الآن */
    val nudges: SharedFlow<Unit> = _nudges
    fun nudge() { _nudges.tryEmit(Unit) }
    val cache by lazy { Cache(File(filesDir, "cache")) }
    val outbox by lazy { Outbox(this) }
    val drafts by lazy { Drafts(this) }

    /** عطل أغلق التطبيق: يُحفظ هنا، ثم يذهب إلى سجل الأخطاء في خادم الشركة عند أول اتصال */
    private val crash by lazy { File(filesDir, "crash.txt") }
    private fun watchCrashes() { val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { crash.writeText(e.stackTraceToString().take(1500)) }; old?.uncaughtException(t, e) } }
    suspend fun sendCrash() { val s = runCatching { crash.takeIf { it.exists() }?.readText() }.getOrNull() ?: return; try { portist.reportCrash("تطبيق أندرويد ${BuildConfig.VERSION_NAME}: ${s.lineSequence().first()}", s); crash.delete() } catch (_: ApiException) {} }

    override fun onCreate() {
        super.onCreate(); watchCrashes(); Ui.load(this); nameChannel()
    }
    /** أسماء قنوات الإشعارات في إعدادات الجوال، بلغة الواجهة. إشعارات التسليم وحدها تظهر فوق الشاشة لحظة وصولها */
    fun nameChannel() = getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(NotificationChannel(InboxWorker.NOTICES, tr("إشعارات التسليم"), NotificationManager.IMPORTANCE_HIGH), NotificationChannel(InboxWorker.CHANNEL, tr("المهام والرسائل"), NotificationManager.IMPORTANCE_DEFAULT)))
}

/** رمز الجلسة يُحفظ مشفّراً بمفتاح من Android Keystore؛ كلمة السر لا تُحفظ إطلاقاً */
class SessionStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("session", Context.MODE_PRIVATE)
    @Volatile var current: Session? = load(); private set

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun load(): Session? = try {
        prefs.getString("s", null)?.let { s ->
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance(TR).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
            val d = Json.parseToJsonElement(String(c.doFinal(b, 12, b.size - 12))).jsonObject
            Session(d.str("tok"), User.of(d.obj("user")), d.obj("user"))
        }
    } catch (e: Exception) { null }

    fun save(s: Session) {
        current = s
        try {
            val c = Cipher.getInstance(TR).apply { init(Cipher.ENCRYPT_MODE, key()) }
            val out = c.iv + c.doFinal(doc("tok" to s.token, "user" to s.raw).toString().toByteArray())
            prefs.edit().putString("s", Base64.encodeToString(out, Base64.NO_WRAP)).apply()
        } catch (e: Exception) { prefs.edit().clear().apply() }   // تبقى الجلسة صالحة حتى إغلاق التطبيق
    }
    fun clear() { current = null; prefs.edit().clear().apply() }
    private companion object { const val ALIAS = "portist_session"; const val TR = "AES/GCM/NoPadding" }
}

/** آخر نسخة من القوائم لعرضها دون اتصال؛ تُمسح عند الخروج */
class Cache(private val dir: File) {
    fun read(k: String): Map<String, Doc> = try {
        Json.parseToJsonElement(File(dir, "$k.json").readText()).jsonObject.mapValues { it.value.jsonObject }
    } catch (e: Exception) { emptyMap() }
    fun write(k: String, m: Map<String, Doc>) {
        try { dir.mkdirs(); val t = File(dir, "$k.tmp"); t.writeText(JsonObject(m).toString()); t.renameTo(File(dir, "$k.json")) } catch (_: Exception) {}
    }
    var time: Long
        get() = File(dir, "time").let { if (it.exists()) it.lastModified() else 0 }
        set(_) { try { dir.mkdirs(); File(dir, "time").writeText("1") } catch (_: Exception) {} }
    fun clear() { dir.deleteRecursively() }
}

/**
 * يجلب ما استجد والتطبيق في الخلفية ويعرض تنبيهه: لحظة وصول رسالة من Google (Push)، وكل 15 دقيقة احتياطاً، وهي أقصر فترة يسمح بها أندرويد.
 * ما عُرض أو رآه صاحبه في التطبيق يُعدّ معروفاً، فلا يتكرر مهما تعددت الفحوص.
 */
class InboxWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { val app = applicationContext as PortistApp; Push.start(app); return if (check(app) == Checked.OFFLINE) Result.retry() else Result.success() }
    enum class Checked { DONE, OFFLINE, EXPIRED, REFUSED }
    companion object {
        const val CHANNEL = "inbox"
        const val NOTICES = "dlv"
        /** why: ما قالت الرسالة إنه استجد، فيُجلب وحده. والتطبيق المفتوح يحدّث نفسه */
        suspend fun check(app: PortistApp, why: Ping = Ping.ALL): Checked {
            val u = app.sessions.current?.user ?: return Checked.DONE
            return try {
                if (why == Ping.ALL && app.outbox.ready().isNotEmpty()) app.outbox.flush()
                if (MainActivity.visible) return Checked.DONE
                if (u.customer) stages(app) else { if (why != Ping.NOTICE) inbox(app, why); if (why == Ping.NOTICE || why == Ping.ALL) deliveries(app, u) }
                Checked.DONE
            } catch (e: NetworkException) { Checked.OFFLINE } catch (e: SessionExpired) { Checked.EXPIRED } catch (e: ApiException) { Checked.REFUSED }
        }
        /** الرسائل والإشارات والمهام في تنبيه واحد. لمسه يفتح صفحتها إن كان الخبر من نوع واحد */
        private suspend fun inbox(app: PortistApp, why: Ping) {
            val now = piles(app.portist.inbox()); if (MainActivity.visible) return
            val up = fresh(app, now, why); if (up.isEmpty()) return
            notify(app, 1, "Portist", up.joinToString(" · ") { said(it, now.getValue(it).count.toInt()) }, up.map { if (it == Ping.CHAT) "chats" else "tasks" }.distinct().singleOrNull().orEmpty())
        }
        private fun said(k: Ping, n: Int) = when (k) {
            Ping.CHAT -> counted(n, "رسالة واحدة غير مقروءة", "رسالتان غير مقروءتين", "رسائل غير مقروءة", "رسالة غير مقروءة")
            Ping.MENTION -> counted(n, "إشارة واحدة إليك في التعليقات", "إشارتان إليك في التعليقات", "إشارات إليك في التعليقات", "إشارة إليك في التعليقات")
            Ping.OVERDUE -> counted(n, "مهمة واحدة متأخرة", "مهمتان متأخرتان", "مهام متأخرة", "مهمة متأخرة")
            else -> counted(n, "مهمة واحدة مفتوحة", "مهمتان مفتوحتان", "مهام مفتوحة", "مهمة مفتوحة")
        }
        @Synchronized private fun fresh(c: Context, now: Map<Ping, Pile>, why: Ping): List<Ping> {
            if (why == Ping.OVERDUE) return listOf(why).filter { now.getValue(it).count > 0 }   // يرسله الخادم مرة في اليوم
            val p = prefs(c); val look = if (why in now) listOf(why) else listOf(Ping.CHAT, Ping.MENTION, Ping.TASK)
            return look.filter { k -> now.getValue(k).newer(Pile(p.getLong(k.key, 0), p.getLong(k.key + "At", 0)), k == why) }.also { p.edit().apply { look.forEach { k -> now.getValue(k).let { putLong(k.key, it.count); if (it.at > 0) putLong(k.key + "At", it.at) } } }.apply() }
        }
        /** أعداد رآها صاحبها في التطبيق وهو مفتوح */
        fun read(c: Context, inbox: Doc) { fresh(c, piles(inbox), Ping.ALL) }
        /** لكل إشعار تسليم تنبيهه، ولمسه يفتحه. وما زاد عن ثلاثة معاً يُجمع في تنبيه واحد */
        private suspend fun deliveries(app: PortistApp, u: User) { if (!u.can("ship", "deliver")) return
            val all = app.portist.notices(); if (MainActivity.visible) return; val l = news(app, u, all)
            if (l.size > 3) notify(app, 3, "إشعارات التسليم", newsText(l.size), "notices", NOTICES) else l.forEach { notify(app, noticeId(it.no), it.title, it.text, "notice/${it.no}", NOTICES) }
        }
        /** تعذر جلب التفاصيل: يُقال الرقم وحده، ثم يحلّ محله تنبيهه الكامل بلا صوت ثانٍ */
        fun blind(app: PortistApp, nos: List<String>, text: String) { val u = app.sessions.current?.user ?: return
            if (nos.isEmpty()) notify(app, 3, "إشعارات التسليم", text, "notices", NOTICES, true) else nos.take(3).forEach { notify(app, noticeId(it), "إشعار التسليم ${ltr(it)}", text, "notice/$it", NOTICES, true) }
        }
        /** لحساب العميل: إشعار عند انتقال شحنته إلى مرحلة جديدة، كإشعار الموقع. أول فحص يحفظ الحالة ولا يُشعر */
        private suspend fun stages(app: PortistApp) {
            val now = Portal(app.portist.portal()).stages(); if (MainActivity.visible) return
            val old = last(app); val up = if (old == null) emptyList() else Portal.changes(old, now); seen(app, now); if (up.isNotEmpty()) notify(app, 1, "Portist", up.joinToString(" · "))
        }
        /** open: الصفحة التي يفتحها لمسه. blind: بلا تفاصيل بعد */
        fun notify(app: PortistApp, id: Int, title: String, text: String, open: String = "", channel: String = CHANNEL, blind: Boolean = false) {
            val nm = app.getSystemService(NotificationManager::class.java); if (!nm.areNotificationsEnabled()) return
            val to = android.content.Intent(app, MainActivity::class.java); if (open.isNotEmpty()) to.putExtra(MainActivity.OPEN, open).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // رقم لكل تنبيه: أندرويد يعدّ طلبين مختلفي الصفحة واحداً إن تساوى رقمهما
            val pi = android.app.PendingIntent.getActivity(app, if (open.isEmpty()) 0 else id, to, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            val filled = !blind && nm.activeNotifications.any { it.id == id && it.notification.extras.getBoolean(BLIND) }
            nm.notify(id, androidx.core.app.NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.ic_notify).setContentTitle(show(title).text).setContentText(show(text).text).setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(show(text).text)).setContentIntent(pi).setAutoCancel(true)
                .setOnlyAlertOnce(filled).addExtras(android.os.Bundle().apply { putBoolean(BLIND, blind) }).build())
        }
        private const val BLIND = "portist.blind"
        private fun noticeId(no: String) = 1000 + (no.filter(Char::isDigit).toIntOrNull() ?: 0)
        /** ما استجد في إشعارات التسليم منذ آخر مرة رآها هذا الجوال، ويُعدّ معروفاً بعدها */
        @Synchronized fun news(c: Context, u: User, l: List<DeliveryNotice>): List<News> { val out = l.news(last(c, "dlv"), u); keep(c, "dlv", l.known(u)); return out }
        /** فُتح الإشعار في التطبيق، فلا داعي لتنبيهه */
        fun clear(c: Context, no: String) = c.getSystemService(NotificationManager::class.java).cancel(noticeId(no))
        private fun prefs(c: Context) = c.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        private fun keep(c: Context, k: String, now: Map<String, String>) = prefs(c).edit().putString(k, doc(*now.map { it.key to it.value }.toTypedArray()).toString()).apply()
        private fun last(c: Context, k: String = "ships"): Map<String, String>? = prefs(c).getString(k, null)?.let { s -> Json.parseToJsonElement(s).jsonObject.let { d -> d.keys.associateWith { d.str(it) } } }
        /** ما رآه العميل في التطبيق لا يُشعَر به بعدها */
        fun seen(c: Context, now: Map<String, String>) = keep(c, "ships", now)
        private val online = Constraints(requiredNetworkType = NetworkType.CONNECTED)
        fun start(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("inbox", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<InboxWorker>(15, TimeUnit.MINUTES).setConstraints(online).build())
        /** فحص كامل فور توفر الشبكة */
        fun now(c: Context) { WorkManager.getInstance(c).enqueueUniqueWork("inbox-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<InboxWorker>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()) }
        fun stop(c: Context) { WorkManager.getInstance(c).run { cancelUniqueWork("inbox"); cancelUniqueWork("inbox-now") }; c.getSharedPreferences("inbox", Context.MODE_PRIVATE).edit().clear().apply() }
    }
}
