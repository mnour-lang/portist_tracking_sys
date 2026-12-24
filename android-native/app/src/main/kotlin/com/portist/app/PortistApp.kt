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
    open val rateSources: List<RateSource> get() = RATE_SOURCES
    val api by lazy { Api(server) { sessions.current?.token } }
    val portist by lazy { Portist(api) { sessions.current?.user } }
    val cache by lazy { Cache(File(filesDir, "cache")) }

    /** عطل أغلق التطبيق: يُحفظ هنا، ثم يذهب إلى سجل الأخطاء في خادم الشركة عند أول اتصال */
    private val crash by lazy { File(filesDir, "crash.txt") }
    private fun watchCrashes() { val old = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { crash.writeText(e.stackTraceToString().take(1500)) }; old?.uncaughtException(t, e) } }
    suspend fun sendCrash() { val s = runCatching { crash.takeIf { it.exists() }?.readText() }.getOrNull() ?: return; try { portist.reportCrash("تطبيق أندرويد ${BuildConfig.VERSION_NAME}: ${s.lineSequence().first()}", s); crash.delete() } catch (_: ApiException) {} }

    override fun onCreate() {
        super.onCreate(); watchCrashes()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(InboxWorker.CHANNEL, "المهام والرسائل", NotificationManager.IMPORTANCE_DEFAULT))
    }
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
        val i = try { app.portist.inbox() } catch (e: NetworkException) { return Result.retry() } catch (e: ApiException) { return Result.success() }
        val prefs = app.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        val now = listOf("ch" to i.long("ch"), "men" to i.long("men"), "tk" to i.obj("tk").long("open"))
        val texts = mapOf("ch" to "رسائل غير مقروءة", "men" to "إشارات إليك في التعليقات", "tk" to "مهام مفتوحة")
        val up = now.filter { (k, v) -> v > prefs.getLong(k, 0) }
        prefs.edit().apply { now.forEach { (k, v) -> putLong(k, v) } }.apply()
        if (up.isNotEmpty() && !MainActivity.visible) notify(app, up.joinToString(" · ") { (k, v) -> "$v ${texts[k]}" })
        return Result.success()
    }
    private fun notify(app: PortistApp, text: String) {
        val pi = android.app.PendingIntent.getActivity(app, 0, android.content.Intent(app, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = androidx.core.app.NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notify).setContentTitle("Portist").setContentText(text).setContentIntent(pi).setAutoCancel(true).build()
        val nm = app.getSystemService(NotificationManager::class.java)
        if (nm.areNotificationsEnabled()) nm.notify(1, n)
    }
    companion object {
        const val CHANNEL = "inbox"
        fun start(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("inbox", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<InboxWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build())
        fun stop(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("inbox"); c.getSharedPreferences("inbox", Context.MODE_PRIVATE).edit().clear().apply() }
    }
}
