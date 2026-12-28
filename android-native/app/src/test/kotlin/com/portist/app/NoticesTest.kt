package com.portist.app

import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.portist.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** إشعارات التسليم: من يصدرها، ومن تُرسل إليه، وما يصل إلى الجوال */
abstract class NoticeFlow : FasterFlow() {
    protected fun all() = admin { notices() }.associateBy { it.no }
    /** موظف لا يملك إلا «تسجيل التسليم» */
    protected fun hire(): Agent = admin { saveUser(doc("name" to "خالد", "user" to "khaled", "perms" to listOf("deliver"), "admin" to false), "test1234", UserRules(users(), User("u1", "سامر", "demo", true, "", emptySet()))); noticeSetup("SH-0002").staff.first { it.name == "خالد" } }
    protected fun give(to: Agent, cargo: List<String> = listOf("k2", "k3"), ship: String = "SH-0002", amounts: Boolean = false, note: String = "") = admin { issueNotices(ship, cargo, to, amounts, note) }
    protected fun until(b: () -> Boolean) = r.waitUntil(25_000) { b() }
    protected fun switch(label: String) { r.onNode(hasText(label, true) and isToggleable()).performScrollTo().performClick(); r.waitForIdle() }
    protected fun plain(s: String) = s.filter { it !in '\u2066'..'\u2069' && it != '\u200E' }.replace('\u00A0', ' ')
    protected fun ticked(n: Int) = r.onAllNodes(isToggleable() and isOn()).assertCountEquals(n)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoticeIssueTest : NoticeFlow() {
    @Test fun oneForEachConsignment() {
        login(); install("com.whatsapp"); tap("الشحنات"); open("SH-0002"); find("إصدار إشعارات التسليم (2)"); see("يصدر لكل حمولة إشعار مستقل برقمه"); see("ينقص: العنوان التفصيلي"); ticked(2); r.onNode(hasText("إصدار الإشعارات (2)") and hasClickAction()).assertIsNotEnabled(); shot("400-issue")
        // ما ينقص المستلم يُكمل من النموذج نفسه، ويُحفظ في الحمولة
        r.onAllNodes(hasText("أكمل بيانات المستلم") and hasClickAction()).onFirst().performScrollTo().performClick(); see("بيانات المستلم"); type("عنوان المستلم", "كريتر، شارع أروى"); shot("401-receiver"); yes("حفظ"); see("حُفظت بيانات المستلم"); until { cargoOf(admin { shipments() }.getValue("SH-0002"))[0].str("rcA") == "كريتر، شارع أروى" }; clear()
        pick("إرسال إلى", "ليلى"); type("رقم واتساب مع رمز الدولة", "+90 555 000 11 22"); type("ملاحظة لموظف التسليم", "اتصل قبل الوصول"); switch("إظهار المبالغ في الإشعار"); shot("402-issue-filled"); yes("إصدار الإشعارات (2)"); see("صدر إشعاران"); see("ظهر في حساب الموظف"); shot("403-issued")
        all().let { l -> assertEquals(setOf("DA-0001", "DA-0002"), l.keys); l.values.forEach { assertEquals("ليلى", it.toName); assertTrue(it.d.bool("fin")); assertEquals("اتصل قبل الوصول", it.note) }; assertEquals("k2", l.getValue("DA-0001").cid); assertEquals("k3", l.getValue("DA-0002").cid) }
        icon("إرسال ${ltr("DA-0001")} عبر واتساب"); chat().let { (to, text) -> assertEquals("905550001122", to); assertEquals(plain(noticeMessage(all().getValue("DA-0001"), ::tr)), plain(text)); assertTrue(text, "920.50" in text) }
        yes("تم"); clear(); scrollTo("إشعار ${ltr("DA-0001")} مع ليلى"); see("لم يُفتح بعد"); absent("إصدار إشعارات التسليم ("); shot("404-ship-with-notices")
        // صفحة الإشعار عند من أصدره
        open("إشعار ${ltr("DA-0001")} مع ليلى"); see("متابعة الإشعار"); see("أُرسل إلى ليلى"); see("غير مدفوعة"); see("المتبقي للتحصيل"); absent("تم التواصل"); shot("405-notice-issuer"); tap("واتساب للموظف"); assertEquals("905550001122", chat().first)
        // موظف آخر: رقم جديد، والسابق يُلغى
        icon("خيارات الإشعار"); tap("تعديل أو تغيير الموظف"); see("تعديل إشعار ${ltr("DA-0001")}"); ticked(2); pick("إرسال إلى", "شخص آخر ليس له حساب"); see("يُلغى الإشعار السابق ويحل محله إشعار جديد"); r.onNode(hasText("إصدار إشعار التسليم") and hasClickAction()).assertIsNotEnabled(); type("اسم الشخص", "سائق خارجي"); switch("إظهار المبالغ في الإشعار"); shot("406-reassign"); yes("إصدار إشعار التسليم"); see("صدر إشعار التسليم ${ltr("DA-0003")}"); see("ليس لهذا الشخص حساب"); shot("407-issued-outsider")
        tap("عرض وطباعة"); page(); shot("408-paper"); back(); see("DA-0003"); see("أُرسل إلى سائق خارجي"); absent("المتبقي للتحصيل"); all().getValue("DA-0001").let { assertEquals(NoticeStep.VOID, it.reach); assertEquals("حلّ محله الإشعار DA-0003", it.why()) }
        // من لا حساب له يتابعه من أصدر الإشعار
        clear(); tap("تم التواصل"); type("الموعد المتفق عليه أو ملاحظة", "غداً 11"); yes("حفظ"); see("سُجّل التواصل مع المستلم"); see("غداً 11"); assertEquals(NoticeStep.CALLED, all().getValue("DA-0003").reach)
        icon("خيارات الإشعار"); tap("إلغاء إشعار التسليم"); see("تبقى الحمولة في شحنتها كما هي"); type("سبب الإلغاء", "تأجّل"); yes("إلغاء إشعار التسليم"); gone("واتساب للموظف"); see("تأجّل"); shot("409-void"); assertEquals("تأجّل", all().getValue("DA-0003").why()); idle(); back(); see("إصدار إشعارات التسليم (1)")
        // القائمة من الشاشة الأولى
        back(); tap("اليوم"); open("إشعارات التسليم"); see("DA-0002"); absent("DA-0003"); shot("410-list"); tap("ملغاة"); see("DA-0003"); see("DA-0001"); absent("DA-0002"); shot("411-list-void")
        // إصدار من القائمة: تُختار الشحنة أولاً
        icon("إشعار تسليم"); see("الشحنة"); r.onAllNodes(hasText("الشحنة") and hasClickAction()).onLast().performClick(); open("SH-0002"); see("الحمولات"); ticked(1); see("${ltr("DA-0002")} مع ليلى"); shot("412-pick-shipment"); back(); see("DA-0003")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoticeCourierTest : NoticeFlow() {
    @Test fun contactAndDeliver() {
        give(hire(), note = "اتصل قبل الوصول"); login("khaled", "المطلوب منك تسليمه"); install("com.whatsapp"); see("ماجد"); see("هدى"); absent("المالية"); shot("413-courier-home")
        tap("التسليم"); see("إشعاران بانتظار التسليم، لم يُفتح منهما 2"); see("DA-0001"); shot("414-courier-list"); open("ماجد"); see("متابعة الإشعار"); see("اتصل قبل الوصول"); see("غير مدفوعة"); absent("920"); absent("واتساب للموظف"); shot("415-courier-notice"); until { all().getValue("DA-0001").d.long("seen") > 0 }
        tap("اتصال"); sent().let { assertEquals(Intent.ACTION_DIAL, it.action); assertEquals("+967700000001", it.data!!.schemeSpecificPart) }
        tap("واتساب"); chat().let { (to, text) -> assertEquals("967700000001", to); assertEquals(plain(noticeHello(all().getValue("DA-0001"), "خالد", Ui.lang)), plain(text)) }
        tap("تم التواصل"); see("اختياري، ويصل إلى سامر."); type("الموعد المتفق عليه أو ملاحظة", "غداً 11"); shot("416-contact"); yes("حفظ"); see("سُجّل التواصل مع المستلم"); see("غداً 11"); r.onAllNodes(hasText("تم التواصل") and hasClickAction()).assertCountEquals(0); all().getValue("DA-0001").let { assertEquals(NoticeStep.CALLED, it.reach); assertEquals("غداً 11", it.d.obj("call").str("note")) }
        // التسليم من نموذجه المعتاد: الحالة المالية أمامه وسؤال إن بقي شيء، والإشعار يتحدّث وحده
        clear(); tap("تسجيل التسليم"); see("المتبقي للتسليم 15"); see("الحالة المالية النهائية"); type("الطرود المسلَّمة الآن", "5"); shot("417-courier-deliver"); yes("تسجيل التسليم"); see("الحالة المالية النهائية: غير مدفوعة."); shot("418-unpaid"); yes("تسليم رغم ذلك"); see("سُجّل التسليم"); yes("تم"); see("سُلّم 15 من 25 طرداً"); see("تسليم جزئي"); shot("419-part")
        clear(); tap("تسجيل التسليم"); see("المتبقي للتسليم 10"); yes("تسجيل التسليم"); yes("تسليم رغم ذلك"); see("سُجّل التسليم"); yes("تم"); see("سُلّمت الحمولة"); r.onAllNodes(hasText("تسجيل التسليم") and hasClickAction()).assertCountEquals(0); shot("420-done"); assertEquals(NoticeStep.DONE, all().getValue("DA-0001").reach)
        idle(); back(); see("هدى"); absent("ماجد"); tap("سُلّمت"); see("ماجد"); absent("هدى"); shot("421-list-done")
    }
}

/** تنبيه الجوال والتطبيق في الخلفية */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoticeAlertTest : NoticeFlow() {
    private val tray get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private fun check() = assertEquals(ListenableWorker.Result.success(), runBlocking { TestListenableWorkerBuilder<InboxWorker>(app).build().doWork() })
    private fun titles() = tray.allNotifications.map { plain(it.extras.getString("android.title")!!) }.toSet()
    /** يلمس التنبيه كما يلمسه صاحب الجوال والتطبيق مفتوح في الخلفية */
    private fun touch(title: String) { val i = shadowOf(tray.allNotifications.first { plain(it.extras.getString("android.title")!!) == plain(tr(title)) }.contentIntent).savedIntent; r.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(r.activity, i) }; r.waitForIdle() }
    private fun titled(vararg t: String) = assertEquals(t.map { plain(tr(it)) }.toSet(), titles())
    private fun of(no: String, t: String = "إشعار تسليم") = "$t ${ltr(no)}"

    @Test fun opensTheNotice() {
        val khaled = hire(); login("khaled", "مسار الشحنات"); MainActivity.visible = false; check(); assertEquals(0, tray.size())
        give(khaled); check(); titled(of("DA-0001"), of("DA-0002")); assertTrue(tray.allNotifications.any { n -> n.extras.getString("android.text")!!.let { "ماجد" in it && "عدن" in it && "920" !in it } }); check(); assertEquals("كل خبر مرة واحدة", 2, tray.size())
        // لمسه يفتح صفحته، ويزول التنبيه
        MainActivity.visible = true; touch(of("DA-0002")); see("متابعة الإشعار"); see("هدى"); titled(of("DA-0001")); until { all().getValue("DA-0002").d.long("seen") > 0 }
        // أُلغي وهو في الخلفية
        MainActivity.visible = false; admin { cancelNotice("DA-0002", "تأجّل") }; check(); titled(of("DA-0001"), of("DA-0002", "أُلغي إشعار التسليم"))
        // أكثر من ثلاثة معاً: تنبيه واحد يفتح القائمة
        tray.let { app.getSystemService(NotificationManager::class.java).cancelAll() }; give(khaled, listOf("k3")); give(khaled, listOf("k1"), "SH-0001"); give(khaled, listOf("k4"), "SH-0003"); give(khaled, listOf("k2")); check(); titled("إشعارات التسليم"); assertEquals(tr("4 تحديثات في إشعارات التسليم"), tray.allNotifications.single().extras.getString("android.text"))
        MainActivity.visible = true; touch("إشعارات التسليم"); see("4 إشعارات بانتظار التسليم"); shot("422-list-from-alert")
        // تنبيه إشعار لم يعد له
        give(admin { noticeSetup("SH-0003").staff.first { it.name == "ليلى" } }, listOf("k4"), "SH-0003"); val gone = Intent(app, MainActivity::class.java).putExtra(MainActivity.OPEN, "notice/DA-0099"); r.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(r.activity, gone) }; see("الإشعار غير موجود"); shot("423-not-found")
    }
}

/** موظف التسليم في مكان بلا شبكة */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class NoticeOfflineTest : NoticeFlow() {
    private fun waiting() = runBlocking { Outbox(app).of(app.sessions.current!!.user.id).first() }
    @After fun mend() = Wire.mend()

    @Test fun contactReachesLater() {
        give(hire(), amounts = true); login("khaled", "المطلوب منك تسليمه"); Wire.cut(); open("هدى"); see("متابعة الإشعار"); see("+967700000001"); see("لم تصدر فاتورة بعد"); icon("طباعة إشعار التسليم"); page(); shot("424-paper-offline"); back()
        tap("تم التواصل"); type("الموعد المتفق عليه أو ملاحظة", "غداً 11"); yes("حفظ"); see("حُفظت على الجوال"); see("التواصل مع المستلم بانتظار الإرسال"); r.onAllNodes(hasText("تم التواصل") and hasClickAction()).assertCountEquals(0); shot("425-contact-pending"); assertEquals(listOf("CALL"), waiting().map { it.kind.name }); assertEquals(NoticeStep.NEW, all().getValue("DA-0002").reach)
        // عادت الشبكة: يصل مرة واحدة، وتتحدّث الصفحة
        Wire.mend(); assertEquals(ListenableWorker.Result.success(), runBlocking { TestListenableWorkerBuilder<OutboxWorker>(app).build().doWork() }); until { waiting().isEmpty() }; see("غداً 11"); absent("التواصل مع المستلم بانتظار الإرسال"); all().getValue("DA-0002").let { assertEquals(NoticeStep.CALLED, it.reach); assertEquals("خالد", it.d.obj("call").str("by")) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class NoticeIssueOfflineTest : NoticeFlow() {
    @After fun mend() = Wire.mend()
    /** الإصدار يحتاج الخادم: يقول ذلك بدل نموذج فارغ، ويعيد المحاولة من مكانه */
    @Test fun needsTheServer() {
        login(); tap("الشحنات"); open("SH-0002"); Wire.cut(); find("إصدار إشعارات التسليم (2)"); see("تعذر تجهيز الإشعار"); shot("426-issue-offline"); Wire.mend(); clear(); yes("إعادة المحاولة"); see("موظف التسليم"); ticked(2)
        // ما كُتب ولم يصدر لا يضيع: سؤال قبل المغادرة، ومسودة تعود
        type("ملاحظة لموظف التسليم", "الباب الخلفي"); back(); see("الإشعار لم يصدر بعد"); yes("متابعة الكتابة"); r.onNode(hasText("الباب الخلفي") and hasSetTextAction()).assertExists(); assertTrue(admin { notices() }.isEmpty())
    }
}

/** جوال ضيق وخط مكبّر ومظهر داكن */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-w360dp-h780dp-night-xhdpi", fontScale = 1.3f)
class NoticeLargeTextTest : NoticeFlow() {
    @Test fun narrowPhoneLargeText() {
        val khaled = hire(); login(); tap("الشحنات"); open("SH-0002"); see("نقل إلى"); scrollTo("إصدار إشعارات التسليم (2)"); tap("إصدار إشعارات التسليم (2)"); see("الحمولات"); shot("427-issue-large"); pick("إرسال إلى", "خالد"); r.onNode(hasText("إظهار المبالغ في الإشعار", true) and isToggleable()).performScrollTo(); shot("428-issue-large-end"); yes("إصدار الإشعارات (2)"); see("صدر إشعاران"); shot("429-issued-large"); yes("تم"); clear()
        scrollTo("إشعار ${ltr("DA-0001")} مع خالد"); shot("432-card-large"); open("إشعار ${ltr("DA-0001")} مع خالد"); see("متابعة الإشعار"); shot("430-notice-large"); back(); back(); tap("اليوم"); open("إشعارات التسليم"); see("DA-0002"); shot("431-list-large"); assertEquals(khaled.id, all().getValue("DA-0001").toId)
    }
}
