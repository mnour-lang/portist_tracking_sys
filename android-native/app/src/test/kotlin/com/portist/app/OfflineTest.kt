package com.portist.app

import androidx.compose.ui.test.*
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

/** سائق وموظف مستودع بلا شبكة: ما سجّلاه يبقى على الجوال ثم يصل مرة واحدة */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class OfflineTest : RecordsFlow() {
    private val app get() = r.activity.application as PortistApp
    /** موظف آخر على جهاز متصل */
    private fun <T> office(f: suspend Portist.() -> T): T = runBlocking { Portist(Api(LocalServer.url) { app.sessions.current!!.token }) { app.sessions.current!!.user }.f() }
    private fun waiting() = runBlocking { Outbox(app).of(app.sessions.current!!.user.id).first() }
    private fun deliver() { clear(); scrollTo("معرض السلام"); r.onAllNodes(hasText("تسليم") and hasClickAction()).onLast().performScrollTo().performClick() }
    private fun tick(b: () -> Boolean) = r.waitUntil(25_000) { b() }
    @After fun mend() = Wire.mend()

    @Test fun workWithoutNetwork() {
        login(); tap("الشحنات"); see("SH-0002"); Wire.cut()
        // تسليم مع قبض، ثم نقل مرحلة شحنة أخرى
        open("SH-0002"); deliver(); see("المتبقي للتسليم 12 من 12"); type("الطرود المسلَّمة الآن", "5"); r.onAllNodes(isToggleable())[0].performScrollTo().performClick(); type("المبلغ", "75"); shot("190-deliver-offline"); yes("تسجيل التسليم"); see("حُفظت على الجوال"); see("تسليم 5 طرود بانتظار الإرسال"); shot("191-pending-delivery")
        deliver(); see("المتبقي للتسليم 7 من 12"); back(); back()
        see("عملية واحدة بانتظار الإرسال"); scrollTo("SH-0003"); open("SH-0003"); yes("نقل إلى «في الطريق»"); r.waitForIdle(); yes("نقل"); see("نقل إلى «في الطريق» بانتظار الإرسال"); shot("192-pending-stage"); back()
        // حمولة جديدة وصورها قبل أن يعرفها الخادم
        tap("المستودع"); icon("استلام حمولة"); see("سطر 1"); type("العميل المرسل", "شركة البيان"); type("العدد", "4"); type("اسم المستلم", "يوسف"); gone("حُفظت على الجوال"); yes("حفظ وتصوير البضاعة"); see("التقاط صورة"); see("صور شركة البيان")
        val pic = java.io.File.createTempFile("load", ".png").apply { outputStream().use { o -> android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(180, 120, 60)) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
        repeat(2) { r.waitForIdle(); r.onNodeWithText("من المعرض").performClick(); choose(pic); r.waitUntil(15_000) { r.onAllNodesWithText("لم تُرسل بعد").fetchSemanticsNodes().size == it + 1 } }; shot("193-pending-photos"); back()
        see("يُولَّد كودها عند الإرسال"); shot("194-pending-load"); see("5 عمليات بانتظار الإرسال"); open("5 عمليات بانتظار الإرسال"); see("تسليم 5 طرود لـمعرض السلام"); see("استلام 4 قطع من شركة البيان"); shot("195-queue")
        assertEquals("كل شيء مكتوب على الجوال، فلا يضيع بإغلاق التطبيق", listOf("DELIVER", "STAGE", "LOAD", "PHOTO", "PHOTO"), waiting().map { it.kind.name }); assertTrue(office { kv("pst_cod").getValue("pst_cod") }.isEmpty())
        tap("إرسال الآن"); see("لا يوجد اتصال بالخادم"); assertEquals(ListenableWorker.Result.retry(), runBlocking { TestListenableWorkerBuilder<OutboxWorker>(app).build().doWork() })

        // المكتب يعدّل الشحنة نفسها، ثم تعود الشبكة
        office { val s = shipments().getValue("SH-0002"); saveShipment(s.with("notes" to "ملاحظة المكتب")) }; Wire.mend(); r.waitForIdle(); tap("إرسال الآن"); see("وصل كل شيء إلى الخادم"); shot("196-empty-queue"); assertTrue(waiting().isEmpty())
        val sh = office { shipments() }; val k3 = cargoOf(sh.getValue("SH-0002")).first { it.str("id") == "k3" }; assertEquals(listOf(5.0), k3.docs("dl").map { it.num("pk") }); assertEquals("ملاحظة المكتب", sh.getValue("SH-0002").str("notes")); assertEquals("tr", rawStage(sh.getValue("SH-0003")))
        val cod = office { kv("pst_cod").getValue("pst_cod") }.values.single(); assertEquals(75.0, cod.num("amt"), 0.0); assertEquals(75.0, office { receipt(cod.str("rc")) }.num("t"), 0.0)
        val w = office { kv("pst_wh").getValue("pst_wh") }.values.single { it.str("rcN") == "يوسف" }; assertEquals("BN-02-001", w.str("code")); assertEquals(2, office { photos("WH") }.count { it.cid == w.str("id") }); idle(); back(); see("BN-02-001"); absent("بانتظار الإرسال")

        // رفض الخادم: سلّم موظف آخر الطرود نفسها أثناء الانقطاع
        Wire.cut(); tap("الشحنات"); scrollTo("SH-0002"); open("SH-0002"); deliver(); see("المتبقي للتسليم 7 من 12"); yes("تسجيل التسليم"); see("تسليم 7 طرود بانتظار الإرسال"); back()
        office { deliver("SH-0002", "k3", DeliveryInput(6.0, today(), "هدى", "", ""), "") }; Wire.mend(); val nm = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)); MainActivity.visible = false
        // أول من يرسل بعد عودة الشبكة: عامل الخلفية أو الفحص الدوري في التطبيق المفتوح
        assertEquals(ListenableWorker.Result.success(), runBlocking { TestListenableWorkerBuilder<OutboxWorker>(app).build().doWork() }); MainActivity.visible = true; see("عملية واحدة تحتاج مراجعتك"); shot("197-refused"); assertTrue(nm.size() <= 1)
        open("عملية واحدة تحتاج مراجعتك"); see("أكبر من المتبقي"); shot("198-refused-queue"); tap("إعادة الإرسال"); see("أكبر من المتبقي"); idle(); tap("حذف"); see("لن تصل إلى الخادم"); yes("حذف"); see("وصل كل شيء إلى الخادم"); idle(); back()

        // تسجيل الخروج لا يضيع ما لم يُرسل
        Wire.cut(); scrollTo("SH-0002"); open("SH-0002"); see("SH-0002"); deliver(); see("المتبقي للتسليم"); type("الطرود المسلَّمة الآن", "1"); yes("تسجيل التسليم"); see("تسليم طرد واحد بانتظار الإرسال"); back()
        tap("المزيد"); see("دون اتصال"); r.waitForIdle(); find("تسجيل الخروج"); see("على هذا الجوال عملية واحدة بانتظار الإرسال"); shot("199-sign-out"); yes("خروج"); see("اسم الدخول"); assertEquals(1, runBlocking { Outbox(app).of("u1").first() }.size); assertEquals("لا يراها غير صاحبها", 0, runBlocking { Outbox(app).of("u2").first() }.size)
        Wire.mend(); login(); tick { runBlocking { Outbox(app).of("u1").first() }.isEmpty() }; assertEquals(listOf(5.0, 6.0, 1.0), cargoOf(office { shipments() }.getValue("SH-0002")).first { it.str("id") == "k3" }.docs("dl").map { it.num("pk") })
    }
}
