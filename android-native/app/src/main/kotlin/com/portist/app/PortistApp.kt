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
    val portist by lazy { Portist(api) { sessions.current?.user } }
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
    /** اسم قناة الإشعارات في إعدادات الجوال، بلغة الواجهة */
    fun nameChannel() = getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(InboxWorker.CHANNEL, tr("المهام والرسائل"), NotificationManager.IMPORTANCE_DEFAULT))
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

/** فحص دوري للرسائل والمهام في الخلفية. أقصر فترة يسمح بها أندرويد 15 دقيقة */
class InboxWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PortistApp
        if (app.sessions.current == null) return Result.success()
        if (app.sessions.current?.user?.customer == true) return shipments(app)
        if (app.outbox.ready().isNotEmpty()) app.outbox.flush()
        val i = try { app.portist.inbox() } catch (e: NetworkException) { return Result.retry() } catch (e: ApiException) { return Result.success() }
        val prefs = app.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        val now = listOf("ch" to i.long("ch"), "men" to i.long("men"), "tk" to i.obj("tk").long("open"))
        val texts = mapOf("ch" to "رسائل غير مقروءة", "men" to "إشارات إليك في التعليقات", "tk" to "مهام مفتوحة")
        val up = now.filter { (k, v) -> v > prefs.getLong(k, 0) }
        prefs.edit().apply { now.forEach { (k, v) -> putLong(k, v) } }.apply()
        if (up.isNotEmpty() && !MainActivity.visible) notify(app, 1, "Portist", up.joinToString(" · ") { (k, v) -> "$v ${texts[k]}" })
        deliveries(app); return Result.success()
    }
    /** لكل إشعار تسليم تنبيهه، ولمسه يفتحه. وما زاد عن ثلاثة معاً يُجمع في تنبيه واحد */
    private suspend fun deliveries(app: PortistApp) { val u = app.sessions.current?.user ?: return; if (!u.can("ship", "deliver")) return
        val l = try { news(app, u, app.portist.notices()) } catch (_: ApiException) { return }; if (l.isEmpty() || MainActivity.visible) return
        if (l.size > 3) notify(app, 3, "إشعارات التسليم", newsText(l.size), "notices") else l.forEach { notify(app, noticeId(it.no), it.title, it.text, "notice/${it.no}") }
    }
    /** لحساب العميل: إشعار عند انتقال شحنته إلى مرحلة جديدة، كإشعار الموقع. أول فحص يحفظ الحالة ولا يُشعر */
    private suspend fun shipments(app: PortistApp): Result {
        val now = try { Portal(app.portist.portal()).stages() } catch (e: NetworkException) { return Result.retry() } catch (e: ApiException) { return Result.success() }
        val old = last(app); val up = if (old == null) emptyList() else Portal.changes(old, now); seen(app, now)
        if (up.isNotEmpty() && !MainActivity.visible) notify(app, 1, "Portist", up.joinToString(" · "))
        return Result.success()
    }
    companion object {
        const val CHANNEL = "inbox"
        /** open: الصفحة التي يفتحها لمسه */
        fun notify(app: PortistApp, id: Int, title: String, text: String, open: String = "") {
            val to = android.content.Intent(app, MainActivity::class.java); if (open.isNotEmpty()) to.putExtra(MainActivity.OPEN, open).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // رقم لكل تنبيه: أندرويد يعدّ طلبين مختلفي الصفحة واحداً إن تساوى رقمهما
            val pi = android.app.PendingIntent.getActivity(app, if (open.isEmpty()) 0 else id, to, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            val n = androidx.core.app.NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notify).setContentTitle(show(title).text).setContentText(show(text).text).setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(show(text).text)).setContentIntent(pi).setAutoCancel(true).build()
            val nm = app.getSystemService(NotificationManager::class.java); if (nm.areNotificationsEnabled()) nm.notify(id, n)
        }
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
        fun start(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("inbox", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<InboxWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build())
        fun stop(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("inbox"); c.getSharedPreferences("inbox", Context.MODE_PRIVATE).edit().clear().apply() }
    }
}
