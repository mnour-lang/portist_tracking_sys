package com.portist.app

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.portist.core.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** التنبيهات الفورية: الخادم يرسل إلى Google رقماً ونوعاً، والتطبيق يجلب التفاصيل من الخادم ويعرضها لحظة وصول الرسالة */
abstract class PushFlow : NoticeFlow() {
    protected val nm: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
    private var taken = 0
    @Before fun googleOnPhone() = FakePhone.turnOn()

    /** يدخل، وينتظر تسجيل الجوال لدى الخادم. ثم يغادر التطبيق */
    protected fun away(who: String, land: String = "مسار الشحنات") { login(who, land); until { Push.on(app) }; until { !app.sessions.current?.user?.id.isNullOrEmpty() }; r.waitForIdle(); MainActivity.visible = false }
    /** ما أرسله الخادم إلى هذا الجوال منذ آخر مرة، ويصل إليه */
    protected fun deliver(n: Int = 1): List<Map<String, String>> {
        until { FakeGoogle.ask().size >= taken + n }; val l = FakeGoogle.ask().drop(taken); taken += l.size; assertEquals(n, l.size); assertTrue(l.all { it.str("to") == FakePhone.ID })
        return l.map { m -> m.obj("data").let { d -> d.keys.associateWith { d.str(it) } }.also(FakePhone::receive) }
    }
    protected fun check() = runBlocking { TestListenableWorkerBuilder<InboxWorker>(app).build().doWork() }
    protected fun shown() = shadowOf(nm).allNotifications.map { plain(it.extras.getString("android.title")!!) to plain(it.extras.getString("android.text")!!) }
    protected fun one(title: String) = shadowOf(nm).allNotifications.single { plain(it.extras.getString("android.title")!!) == plain(tr(title)) }
    protected fun titled(vararg t: String) = assertEquals(t.map { plain(tr(it)) }.toSet(), shown().map { it.first }.toSet())
    protected fun said(t: String) = assertEquals(listOf(plain(tr(t))), shown().map { it.second })
    protected fun touch(title: String) { val i = shadowOf(one(title).contentIntent).savedIntent; MainActivity.visible = true; r.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(r.activity, i) }; r.waitForIdle() }
    protected fun of(no: String, t: String = "إشعار تسليم") = "$t ${ltr(no)}"
    protected fun down(t: String) { see(t); clear(); r.onAllNodes(hasText(t, true) and hasClickAction()).onFirst().performScrollTo(); r.waitForIdle() }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushNoticeTest : PushFlow() {
    @Test fun arrivesTheMomentItIsIssued() {
        val khaled = hire(); away("khaled"); give(khaled)
        assertEquals(mapOf("k" to "dlv", "no" to "DA-0001,DA-0002"), deliver().single()); titled(of("DA-0001"), of("DA-0002")); assertTrue(shown().any { "ماجد" in it.second && "عدن" in it.second }); assertTrue(shown().none { "920" in it.second })
        shadowOf(nm).allNotifications.forEach { assertEquals("dlv", it.channelId); assertEquals(0, it.flags and Notification.FLAG_ONLY_ALERT_ONCE) }; assertEquals(NotificationManager.IMPORTANCE_HIGH, nm.getNotificationChannel("dlv").importance)
        // الرسالة نفسها مرة ثانية ثم الفحص الدوري: خبر معروف لا يُعاد
        nm.cancelAll(); FakePhone.receive(mapOf("k" to "dlv", "no" to "DA-0001,DA-0002")); assertEquals(ListenableWorker.Result.success(), check()); assertEquals(emptyList<Any>(), shown())
        // الإلغاء خبر، ولمسه يفتح صفحته
        admin { cancelNotice("DA-0002", "تأجّل") }; assertEquals("DA-0002", deliver().single()["no"]); titled(of("DA-0002", "أُلغي إشعار التسليم")); touch(of("DA-0002", "أُلغي إشعار التسليم")); see("متابعة الإشعار"); see("هدى"); see("تأجّل")
        // التطبيق مفتوح: يظهر فيه الآن، لا في شريط التنبيهات
        back(); tap("اليوم"); nm.cancelAll(); give(khaled, listOf("k3")); deliver(); r.waitUntil(6_000) { r.onAllNodes(hasText(of("DA-0003"), true)).fetchSemanticsNodes().isNotEmpty() }; shot("440-arrives-in-open-app"); assertEquals(emptyList<Any>(), shown())
        // أُلغي بعد فتح التطبيق: يُقال فيه، ولا يبقى على الجوال تنبيه إشعار ملغى
        MainActivity.visible = false; give(khaled, listOf("k1"), "SH-0001"); deliver(); titled(of("DA-0004")); MainActivity.visible = true; admin { cancelNotice("DA-0004", "") }; deliver(); r.waitUntil(6_000) { r.onAllNodes(hasText(of("DA-0004", "أُلغي إشعار التسليم"), true)).fetchSemanticsNodes().isNotEmpty() }; assertEquals(emptyList<Any>(), shown())
        // خرج صاحبه: لا يُرسل الخادم إلى هذا الجوال بعدها. ورسالة سبقت الخروج لا تُعرض، ويُلغى تسجيل الجوال
        clear(); tap("المزيد"); find("تسجيل الخروج"); yes("خروج"); see("اسم الدخول"); assertFalse(Push.on(app)); val before = FakeGoogle.ask().size; until { runCatching { admin { phoneTest(FakePhone.ID) } }.exceptionOrNull()?.message.orEmpty().contains("غير مسجّل") }
        MainActivity.visible = false; give(khaled, listOf("k1"), "SH-0001"); assertEquals(before, FakeGoogle.ask().size); FakePhone.receive(mapOf("k" to "dlv", "no" to "DA-0005")); assertEquals(1, FakePhone.forgotten); assertEquals(emptyList<Any>(), shown())
    }
}

/** الرسالة وصلت عبر Google، والوصول إلى خادم الشركة متعذر */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class PushOfflineTest : PushFlow() {
    @After fun mend() = Wire.mend()
    private val short = "فيه جديد. المسه لعرض التفاصيل"
    private fun again() = WorkManager.getInstance(app).getWorkInfosForUniqueWork("inbox-now").get().map { it.state }

    @Test fun numberFirstThenDetails() {
        val khaled = hire(); away("khaled"); Wire.cut(); give(khaled); deliver(); titled(of("DA-0001", "إشعار التسليم"), of("DA-0002", "إشعار التسليم")); assertEquals(setOf(plain(tr(short))), shown().map { it.second }.toSet()); assertEquals(listOf(WorkInfo.State.ENQUEUED), again()); assertEquals(ListenableWorker.Result.retry(), check())
        // عادت الشبكة: التفاصيل مكان الرقم، بلا صوت ثانٍ
        Wire.mend(); assertEquals(ListenableWorker.Result.success(), check()); titled(of("DA-0001"), of("DA-0002")); assertTrue(shadowOf(nm).allNotifications.all { it.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 }); assertTrue(shown().any { "ماجد" in it.second })
        // اتصال يُفتح ولا يأتي ردّ: لا ينتظر الجوال أكثر من عشر ثوانٍ، وما تأخر لا يأتي فوق التنبيه
        nm.cancelAll(); Wire.hang(); admin { cancelNotice("DA-0002", "تأجّل") }; val t = System.currentTimeMillis(); deliver(); assertTrue(System.currentTimeMillis() - t in 9_000..13_000); titled(of("DA-0002", "إشعار التسليم")); Wire.mend(); Thread.sleep(3_000); titled(of("DA-0002", "إشعار التسليم"))
        touch(of("DA-0002", "إشعار التسليم")); see("متابعة الإشعار"); see("تأجّل"); assertEquals(emptyList<Any>(), shown())
        // أكثر من ثلاثة معاً: لا أرقام في الرسالة
        MainActivity.visible = false; Wire.cut(); FakePhone.receive(mapOf("k" to "dlv")); titled("إشعارات التسليم"); said(short); nm.cancelAll()
        // نص ليس رقم إشعار لا يُعرض
        FakePhone.receive(mapOf("k" to "dlv", "no" to "../users,DA-1/x")); titled("إشعارات التسليم"); said(short)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushSessionTest : PushFlow() {
    /** غيّر المدير كلمة السر: يعلم الموظف أن فيه جديداً وأن عليه الدخول */
    @Test fun expiredSession() {
        val khaled = hire(); away("khaled"); admin { saveUser(users().first { it.str("user") == "khaled" }, "other5678", UserRules(users(), User("u1", "سامر", "demo", true, "", emptySet()))) }; give(khaled, listOf("k2")); deliver()
        titled(of("DA-0001", "إشعار التسليم")); said("انتهت الجلسة. سجّل الدخول من جديد"); touch(of("DA-0001", "إشعار التسليم")); see("اسم الدخول")
    }
}

/** الدردشة والإشارات والمهام */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushTeamTest : PushFlow() {
    @Test fun messagesMentionsAndTasks() {
        away("layla"); admin { send("gen", "الحاوية وصلت") }; assertEquals(mapOf("k" to "ch"), deliver().single()); said("رسالة واحدة غير مقروءة"); assertEquals("inbox", one("Portist").channelId)
        admin { send("gen", "وينتظرنا السائق") }; deliver(); said("رسالتان غير مقروءتين"); touch("Portist"); see("الدردشة"); tap("عام", true); see("وينتظرنا السائق"); back(); see("عام"); back()
        // قُرئت، ثم وصلت واحدة: العدد أقل من السابق والخبر جديد
        until { ask { inbox() }.long("ch") == 0L }; MainActivity.visible = false; nm.cancelAll(); admin { send("gen", "تمام") }; deliver(); said("رسالة واحدة غير مقروءة"); nm.cancelAll(); check(); assertEquals(emptyList<Any>(), shown())
        admin { addComment("shipment", "SH-0002", "راجعيها @ليلى", mapOf("u2" to "ليلى")) }; assertEquals("men", deliver().single()["k"]); said("إشارة واحدة إليك في التعليقات")
        admin { saveTask(doc("title" to "اتصلي بالمستلم", "who" to "u2", "due" to "", "prio" to 1)) }; assertEquals("tk", deliver().single()["k"]); said("مهمة واحدة مفتوحة"); touch("Portist"); see("اتصلي بالمستلم"); shot("441-task-from-alert")
        // مهمة تأخرت: يذكّر بها الخادم مرة في اليوم
        MainActivity.visible = false; nm.cancelAll(); admin { saveTask(doc("title" to "أرسلي الصور", "who" to "u2", "due" to java.time.LocalDate.now().minusDays(1).toString(), "prio" to 1)) }; deliver(); said("مهمتان مفتوحتان"); FakePhone.receive(mapOf("k" to "over")); said("مهمة واحدة متأخرة")
        // خادم أحدث يرسل نوعاً لا يعرفه هذا الإصدار: فحص كامل
        MainActivity.visible = false; nm.cancelAll(); admin { send("gen", "رسالة أخيرة") }; FakePhone.receive(mapOf("k" to "جديد")); assertTrue(shown().single().second.contains(plain(tr("رسالتان غير مقروءتين"))))
    }
}

/** حساب العميل */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushCustomerTest : PushFlow() {
    @Test fun shipmentStage() {
        login("rayan", "شحنات جارية"); until { Push.on(app) }; tap("حسابي"); see("التنبيهات"); see("تصل إلى هذا الجوال فوراً"); shot("442-customer-account"); tap("التنبيهات", true); see("التنبيهات فورية"); shot("443-customer-alerts")
        MainActivity.visible = false; admin { moveStage(shipments().getValue("SH-0001"), Stage.ARRIVED, java.time.LocalDate.now().toString()) }; assertEquals(mapOf("k" to "sh"), deliver().single()); assertTrue(shown().single().second.let { "SH-0001" in it && plain(tr("وصلت")) in it }); nm.cancelAll(); check(); assertEquals(emptyList<Any>(), shown())
    }
}

/** نافذة «التنبيهات»: ما الذي يمنع التنبيه الفوري على هذا الجوال، وتجربة من الخادم إلى الجوال */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushPageTest : PushFlow() {
    private fun resume() { r.activityRule.scenario.moveToState(Lifecycle.State.STARTED); r.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); r.waitForIdle() }
    private fun opened() = generateSequence { shadowOf(app).nextStartedActivity }.last()

    @Test fun saysWhatIsMissingAndTests() {
        FakePhone.here = false; login(); tap("المزيد"); down("التنبيهات"); see("تصل إلى هذا الجوال خلال 15 دقيقة تقريباً"); shot("444-more"); find("التنبيهات"); see("التنبيهات تصل خلال 15 دقيقة تقريباً"); see("وهي غير متاحة على هذا الجوال"); shot("445-no-google")
        FakePhone.here = true; FakePhone.fail = java.util.concurrent.ExecutionException(java.io.IOException("SERVICE_NOT_AVAILABLE")); yes("إعادة المحاولة"); see("لم تسجّل خدمات Google هذا الجوال"); see("SERVICE_NOT_AVAILABLE"); shot("446-refused")
        // المدير يقرأ السبب: بلا مفتاح، ثم مفتاح رفضه Google
        FakePhone.fail = null; FakeGoogle.ask("""{"key":0}"""); yes("إعادة المحاولة"); see("لم يُضف مفتاح Firebase إلى إعدادات الخادم بعد"); assertFalse(Push.on(app)); shot("447-no-key")
        FakeGoogle.ask("""{"key":1,"loginSay":[{"code":400,"why":"invalid_grant","text":"Invalid JWT Signature."}]}"""); yes("إعادة المحاولة"); see("رفض Google مفتاح Firebase"); assertFalse(Push.on(app)); shot("447-bad-key")
        yes("إعادة المحاولة"); see("التنبيهات فورية"); assertTrue(Push.on(app)); shot("448-instant")
        // الطريق كله: التطبيق، فالخادم، فـ Google، فهذا الجوال
        yes("إرسال تنبيه تجريبي"); see("بانتظار وصول التنبيه…"); assertEquals(mapOf("k" to "test"), deliver().single()); see("وصل التنبيه التجريبي"); titled("Portist"); said("التنبيهات الفورية تعمل على هذا الجوال"); assertEquals("dlv", one("Portist").channelId); shot("449-arrived")
        // خرجت من الخادم ولم تصل
        yes("إرسال تنبيه تجريبي"); see("بانتظار وصول التنبيه…"); until { FakeGoogle.ask().size == 2 }; r.waitForIdle(); r.mainClock.advanceTimeBy(31_000); see("لم يصل التنبيه التجريبي بعد"); absent("التنبيهات فورية"); shot("44a-late")
        // Google متعطل
        FakeGoogle.ask("""{"say":[{"code":503,"why":"UNAVAILABLE"},{"code":503,"why":"UNAVAILABLE"}]}"""); yes("إرسال تنبيه تجريبي"); see("تعذر إرسال التنبيه التجريبي"); absent("التنبيهات فورية"); see("خدمة التنبيهات لدى Google لا تستجيب الآن"); shot("44b-google-busy")
        // نسي Google هذا الجوال: يُلغى تسجيله ليُسجَّل من جديد
        FakeGoogle.ask("""{"say":[{"code":404,"why":"UNREGISTERED"}]}"""); yes("إرسال تنبيه تجريبي"); see("لم يعد هذا الجوال مسجّلاً لدى Google"); assertEquals(1, FakePhone.forgotten)
        // الجوال نفسه يمنعها، ومن عاد من إعداداته يرى الأثر
        shadowOf(nm).setNotificationsEnabled(false); resume(); see("الإشعارات موقوفة في إعدادات الجوال"); shot("44c-muted"); opened(); yes("فتح الإعدادات"); assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened().action)
        shadowOf(nm).setNotificationsEnabled(true); shadowOf(app.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true); resume(); see("الجوال يمنع التطبيق من العمل في الخلفية"); shot("44d-held"); yes("فتح الإعدادات"); assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened().action)
        shadowOf(app.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(false); resume(); see("التنبيهات فورية"); yes("إعدادات الإشعارات في الجوال"); assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened().action)
    }
}

/** جوال ضيق وخط مكبّر ومظهر داكن */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-w360dp-h780dp-night-xhdpi", fontScale = 1.3f)
class PushLargeTextTest : PushFlow() {
    private fun outside() { r.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.TraversalIndex, 1f) and hasClickAction()).performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, 60f)) }; r.waitForIdle() }
    @Test fun narrowPhoneLargeText() {
        login("layla"); until { Push.on(app) }; tap("المزيد"); down("التنبيهات"); shot("450-more-large"); find("التنبيهات"); see("التنبيهات فورية"); yes("إرسال تنبيه تجريبي"); deliver(); see("وصل التنبيه التجريبي"); shot("451-arrived-large"); outside(); gone("التنبيهات على هذا الجوال")
        // موظف لا مدير: يعرف أنها ليست فورية، بلا تفاصيل المفتاح
        FakeGoogle.ask("""{"key":0}"""); find("التنبيهات"); see("التنبيهات الفورية غير مفعّلة على الخادم بعد"); absent("Firebase"); shot("452-not-instant-large")
    }
}
