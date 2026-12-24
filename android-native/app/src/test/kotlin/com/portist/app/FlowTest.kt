package com.portist.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** يستخدم التطبيق كما يستخدمه الموظف، على خادم محلي ببيانات وهمية (app/src/test/seed.js) */
@OptIn(ExperimentalTestApi::class, com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
abstract class Flow {
    @get:Rule val r = createAndroidComposeRule<MainActivity>()

    protected fun shot(n: String) { r.waitForIdle(); captureScreenRoboImage("build/shots/$n.png") }
    protected fun see(t: String, sub: Boolean = true) = try { r.waitUntilAtLeastOneExists(hasText(t, sub), 15_000) } catch (e: ComposeTimeoutException) {
        val now = r.onAllNodes(SemanticsMatcher("نص") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) }).fetchSemanticsNodes().joinToString(" | ") { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") }
        throw AssertionError("لم يظهر «$t». الظاهر الآن: $now", e)
    }
    protected fun tap(t: String, sub: Boolean = false) { see(t, sub); r.onAllNodes(hasText(t, sub) and hasClickAction()).onFirst().performClick() }
    protected fun scrollTo(t: String) = r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t, true))
    protected fun back() { r.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; r.waitForIdle() }
    protected fun type(label: String, v: String, nth: Int = 0) { r.waitForIdle(); val n = r.onAllNodes(hasText(label) and hasSetTextAction())[nth]; try { n.performScrollTo() } catch (_: AssertionError) {}; n.performTextReplacement(v); r.waitForIdle() }
    protected fun icon(d: String) { try { r.waitUntilAtLeastOneExists(hasContentDescription(d), 15_000) } catch (e: ComposeTimeoutException) { shot("fail"); throw e }; r.onAllNodesWithContentDescription(d).onFirst().performClick(); r.waitForIdle() }
    /** ينتظر اختفاء الرسالة السفلية: تغطي زر الإضافة ما دامت ظاهرة */
    protected fun gone(t: String) = r.waitUntil(15_000) { r.onAllNodesWithText(t, true).fetchSemanticsNodes().isEmpty() }
    /** ينتظر انتهاء الحفظ والمزامنة: الرجوع معطّل أثناءهما */
    protected fun idle() = r.waitUntil(15_000) { r.onAllNodes(hasContentDescription("رجوع") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    protected fun yes(t: String) { see(t); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    /** ما أُرسل فعلاً إلى قائمة المشاركة */
    protected fun sent(): android.content.Intent {
        val app = org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()); var i: android.content.Intent? = null
        val end = System.currentTimeMillis() + 15_000; while (i == null) { r.waitForIdle(); app.nextStartedActivity?.let { if (it.action != "android.content.pm.action.REQUEST_PERMISSIONS") i = it }; if (System.currentTimeMillis() > end) throw AssertionError("لم تُفتح المشاركة"); Thread.sleep(50) }
        return i!!.let { it.getParcelableExtra(android.content.Intent.EXTRA_INTENT) ?: it }
    }
    protected fun login(who: String = "demo", land: String = "متأخرة عن موعد الوصول") {
        see("اسم الدخول")
        r.onNodeWithText("اسم الدخول").performTextInput(who); r.onNodeWithText("كلمة السر").performTextInput("test1234")
        r.onNodeWithText("دخول").performClick(); see(land)
    }
}

/** «التنزيلات» في الاختبار: يحفظ الملفات في مجلد مؤقت لتُقرأ بعدها */
class FakeMedia : android.content.ContentProvider() {
    override fun onCreate() = true
    override fun insert(u: android.net.Uri, v: android.content.ContentValues?) = android.net.Uri.withAppendedPath(u, v!!.getAsString("_display_name")).also { files[it.lastPathSegment!!] = java.io.File.createTempFile("download", "") }
    override fun openFile(u: android.net.Uri, mode: String) = android.os.ParcelFileDescriptor.open(files.getValue(u.lastPathSegment!!), android.os.ParcelFileDescriptor.MODE_READ_WRITE or android.os.ParcelFileDescriptor.MODE_TRUNCATE)
    override fun query(u: android.net.Uri, a: Array<out String>?, b: String?, c: Array<out String>?, d: String?) = null
    override fun getType(u: android.net.Uri) = null
    override fun delete(u: android.net.Uri, a: String?, b: Array<out String>?) = 0
    override fun update(u: android.net.Uri, v: android.content.ContentValues?, a: String?, b: Array<out String>?) = 0
    companion object { val files = HashMap<String, java.io.File>() }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TourTest : Flow() {
    @Test fun tour() {
        see("اسم الدخول"); shot("01-login"); login(); shot("02-home")
        tap("الشحنات"); see("SH-0003"); shot("03-ships")
        r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى"); shot("04-ship")
        scrollTo("استلمها"); shot("05-cargo")
        r.onAllNodesWithText("الصور").onFirst().performScrollTo().performClick(); see("التقاط صورة"); Thread.sleep(1500); shot("06-photos"); back()
        back(); tap("المستودع"); see("RY-01-001"); shot("07-warehouse"); r.onNodeWithContentDescription("استلام حمولة").performClick(); see("سطر 1"); shot("08-load"); back()
        tap("المالية"); see("PST-0001"); shot("09-money"); tap("المزيد"); see("الدردشة"); shot("10-more")
        tap("الدردشة"); see("عام"); tap("عام"); see("سأبدأ بالتسليم"); shot("11-chat")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PayTest : Flow() {
    @Test fun deliverAndPay() {
        login(); tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى")
        scrollTo("تسليم جزئي"); r.onAllNodes(hasText("تسليم") and hasClickAction()).onFirst().performScrollTo().performClick(); see("المتبقي للتسليم 15")
        r.onNodeWithText("الطرود المسلَّمة الآن").performTextReplacement("99"); see("أكبر من المتبقي"); r.onNodeWithText("تسجيل التسليم").assertIsNotEnabled()
        r.onNodeWithText("الطرود المسلَّمة الآن").performTextReplacement("5"); shot("12-deliver")
        r.onNodeWithText("تسجيل التسليم").performClick(); see("يبقى على العميل"); shot("13-confirm"); tap("تسليم رغم ذلك"); see("سُجّل التسليم"); back()
        tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); shot("14-invoice"); tap("تسجيل دفعة"); see("طريقة الدفع"); shot("15-pay")
        r.onNode(hasText("المبلغ") and hasSetTextAction()).performTextReplacement("850"); r.onNodeWithText("حفظ الوصل").performScrollTo().performClick()
        see("حُفظ الوصل"); see("مدفوعة جزئياً"); shot("16-paid")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkTest : Flow() {
    @Config(qualifiers = "ar-w400dp-h860dp-night-xhdpi")
    @Test fun dark() { login(); shot("17-dark-home"); tap("لوحة المؤشرات"); see("إيرادات الفترة"); idle(); shot("a3-dark-dash"); back(); tap("المالية"); tap("التكاليف"); see("صافي ربح"); scrollTo("SH-0004"); tap("SH-0004", true); see("بنود التكاليف"); shot("60-dark-costs"); back(); tap("الفواتير"); icon("فاتورة جديدة"); see("حفظ وإصدار"); shot("61-dark-invoice"); back(); tap("المزيد"); tap("المستخدمون", true); icon("مستخدم جديد"); see("الصلاحيات"); shot("62-dark-user") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionTest : Flow() {
    @Test fun recreateAndSignOut() {
        login(); r.activityRule.scenario.recreate(); see("متأخرة عن موعد الوصول")
        tap("المزيد"); tap("تسجيل الخروج"); see("تُمسح البيانات"); tap("خروج"); see("اسم الدخول"); login()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LimitedStaffTest : Flow() {
    @Test fun noMoneyShown() {
        login("layla"); r.onAllNodesWithText("المالية").assertCountEquals(0); r.onAllNodesWithText("المتبقي للتحصيل").assertCountEquals(0)
        tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى")
        r.onAllNodesWithText("920", substring = true).assertCountEquals(0); r.onAllNodesWithText("صافي الربح").assertCountEquals(0); shot("18-limited"); back(); tap("المزيد"); see("الإعدادات"); r.onAllNodesWithText("المستخدمون").assertCountEquals(0)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InvoiceTest : Flow() {
    @Test fun createIssueEdit() {
        login(); tap("المالية"); icon("فاتورة جديدة"); see("فاتورة جديدة"); r.onNodeWithText("حفظ وإصدار").assertIsNotEnabled()
        type("العميل", "البيان"); see("شركة البيان"); tap("شركة البيان", true); see("BN-02"); shot("20-invoice-new")
        type("الوصف", "شحن مصابيح"); type("أجور الشحن", "1,250"); type("الجمارك", "75.5"); see("1,325.50"); type("الخصم", "25.5"); see("1,300.00"); shot("21-invoice-row")
        r.onNodeWithText("الأعمدة").performScrollTo().performClick(); see("أعمدة الفاتورة"); shot("22-columns"); tap("كمية وسعر"); yes("تم"); see("فيها أرقام لكنها مخفية"); type("الكمية", "4"); type("سعر الوحدة", "50"); see("200.00")
        r.onNodeWithText("حفظ كمسودة").performClick(); see("حُفظت المسودة"); see("إصدار الفاتورة"); shot("23-draft")
        icon("تعديل الفاتورة"); see("حفظ وإصدار"); type("الكمية", "5"); see("250.00"); tap("حفظ وإصدار"); see("صدرت الفاتورة"); see("تسجيل دفعة"); shot("24-issued")
        icon("تعديل الفاتورة"); see("فك قفل الفاتورة؟"); yes("فك القفل والتعديل"); see("حفظ التعديل"); type("الكمية", "6"); tap("حفظ التعديل"); see("حُفظ التعديل"); see("300.00")
        icon("خيارات الفاتورة"); tap("إلغاء الفاتورة"); see("لا يمكن التراجع"); yes("إلغاء الفاتورة"); see("ملغاة")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuoteTest : Flow() {
    @Test fun quoteToInvoice() {
        login(); tap("المالية"); tap("العروض"); see("QT-0001"); shot("30-quotes"); icon("عرض جديد"); type("العميل", "معرض السلام"); type("الموضوع أو المرجع", "شحن مفروشات")
        type("الوصف", "شحن"); type("الكمية", "3"); type("السعر", "100"); type("الضريبة", "10"); see("330.00"); shot("31-quote-new"); tap("حفظ العرض"); see("تحويل إلى فاتورة"); shot("32-quote")
        tap("تحويل إلى فاتورة"); see("تُنشأ فاتورة مسودة"); yes("تحويل"); see("أُنشئت الفاتورة"); see("إصدار الفاتورة"); see("330.00"); back(); see("تحوّل إلى الفاتورة")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CostTest : Flow() {
    @Test fun costsAndPosting() {
        login(); tap("المالية"); tap("التكاليف"); see("صافي ربح"); shot("40-costs"); tap("الموردون", true); see("مكتب الميناء"); shot("41-suppliers"); tap("الأرباح"); scrollTo("SH-0004"); tap("SH-0004", true); see("بنود التكاليف"); shot("42-shipfin")
        icon("إضافة تكلفة"); see("تكلفة جديدة"); tap("النوع"); tap("أجرة الشحن الدولي"); see("يحل محل أجرة الشحنة"); tap("أجرة الشحن الدولي"); r.onAllNodes(hasText("تخليص جمركي") and hasClickAction()).onLast().performClick(); type("المبلغ", "200"); type("المورد", "مكتب الميناء"); shot("43-cost-new"); tap("حفظ التكلفة"); see("حُفظت التكلفة"); see("بنود التكاليف (3)", true)
        scrollTo("النقل السريع"); r.onAllNodesWithContentDescription("خيارات التكلفة")[0].performClick(); tap("تسجيل دفعة"); see("المتبقي"); shot("44-cost-pay"); yes("حفظ الدفعة"); see("سُجّلت الدفعة"); back(); back()
        tap("الشحنات"); scrollTo("SH-0004"); r.onAllNodes(hasText("SH-0004", true) and hasClickAction()).onFirst().performClick(); see("تخليص الذمم والترحيل"); shot("45-ship-money"); tap("تخليص الذمم والترحيل", true); see("للمراجعة"); shot("46-settle")
        tap("تثبيت القيم وترحيل الشحنة"); see("تُثبَّت الفواتير"); yes("ترحيل"); see("القيم المالية مثبتة"); see("إعادة فتح الشحنة"); shot("47-posted")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfficeUiTest : Flow() {
    @Test fun usersAndSettings() {
        login(); tap("المزيد"); shot("50-more"); tap("المستخدمون", true); see("ليلى"); shot("51-users"); icon("مستخدم جديد"); type("الاسم", "نور"); type("اسم الدخول", "noor"); tap("توليد"); see("نسخ بيانات الدخول"); shot("52-user-new")
        r.onNodeWithText("محاسب").performScrollTo().performClick(); see("الصلاحيات (11)"); shot("53-perms"); tap("حفظ"); see("11 صلاحية"); back()
        tap("الإعدادات", true); see("متى يُحسب الإيراد"); shot("54-settings"); tap("العملات وأسعار الصرف", true); see("ليرة تركية"); shot("55-currencies"); tap("ليرة تركية", true); type("قيمة 1 ₺ بالدولار", "0,025"); see("1 دولار = \u206640\u2069"); shot("56-currency"); yes("حفظ العملة"); see("حُفظت العملة"); back()
        tap("النسخ الاحتياطية", true); icon("نسخة الآن"); see("يدوية"); back(); tap("سجل العمليات", true); see("إضافة مستخدم"); shot("57-activity"); back()
        tap("تغيير كلمة السر", true); see("كلمة السر الحالية"); shot("58-password")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PaperTest : Flow() {
    private fun page(t: String) { r.waitUntilAtLeastOneExists(hasContentDescription(t), 20_000); Thread.sleep(900); r.waitForIdle() }
    @Test fun previewAndShare() {
        login(); tap("المالية"); tap("الكل  ", true); scrollTo("PST-0005"); tap("PST-0005", true); icon("طباعة ومشاركة"); see("إرسال عبر واتساب"); page("الصفحة 1 من 1"); shot("70-paper-invoice")
        icon("لغة المستند"); yes("الإنجليزية"); page("الصفحة 1 من 1"); shot("71-paper-en"); r.onAllNodesWithContentDescription("الصفحة 1 من 1").onFirst().performClick(); icon("إغلاق"); back(); back()
        tap("المزيد"); tap("العملاء", true); tap("شركة البيان", true); see("كشف حساب"); shot("72-customer"); tap("كشف حساب"); page("الصفحة 1 من 1"); shot("73-statement"); back(); back(); back()
        tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى"); scrollTo("استلمها"); shot("74-cargo"); icon("طباعة وصل التسليم DL-0001"); page("الصفحة 1 من 1"); shot("75-delivery"); back()
        icon("خيارات الحمولة"); tap("ورقة حالة الشحنة"); page("الصفحة 1 من 1"); back(); icon("خيارات الحمولة"); tap("مشاركة المعلومات والصور"); see("تُرسل صورتان مع المعلومات"); Thread.sleep(800); shot("76-share"); yes("إرسال عبر واتساب")
        val x = sent(); assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, x.action); assertEquals(2, x.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!.size); assertTrue(x.getStringExtra(android.content.Intent.EXTRA_TEXT)!!.startsWith("حمولة شركة البيان\nالحالة: وصلت — الشحنة SH-0002 — سُلّمت جزئياً (10 / 25 طرد)"))
        icon("خيارات الحمولة"); tap("مشاركة المعلومات والصور"); see("إرفاق الصور"); r.onNodeWithText("إرفاق الصور").performClick(); see("تُرسل المعلومات وحدها"); yes("تطبيق آخر")
        sent().let { assertEquals("text/plain", it.type); assertFalse(it.hasExtra(android.content.Intent.EXTRA_STREAM)) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class WarehouseShareTest : Flow() {
    @Test fun shareFromWarehouse() {
        login(); tap("المستودع"); see("RY-01-001"); icon("مشاركة الحمولة RY-01-001"); see("الحالة: في المستودع"); see("لا صور لهذه الحمولة"); shot("77-share-wh"); yes("إرسال عبر واتساب")
        sent().let { assertEquals(android.content.Intent.ACTION_SEND, it.action); assertTrue(it.getStringExtra(android.content.Intent.EXTRA_TEXT)!!.contains("المستحقات: مدفوع جزء والمتبقي جزء")) }
        tap("RY-01-001", true); see("تحميل في شحنة"); shot("78-load"); type("وصف البضاعة", "سجاد يدوي"); see("احفظ التعديلات أولاً"); type("وصف البضاعة", "سجاد"); r.onNodeWithText("مشاركة المعلومات والصور").performScrollTo().performClick(); see("مشاركة معلومات الحمولة")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptFlowTest : Flow() {
    @Test fun allocateEditAndVoid() {
        login(); tap("المالية"); tap("الوصولات"); see("رقم الوصل أو العميل"); icon("وصل جديد"); see("نوع الوصل"); r.onNodeWithText("حفظ الوصل").assertIsNotEnabled()
        type("استلمنا من", "شركة البيان"); type("المبلغ", "1500"); see("الموزَّع"); shot("80-receipt")
        scrollField("PST-0005"); shot("81-auto"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("موزّع على الفواتير"); shot("82-saved")
        icon("تعديل الوصل"); see("تعديل الوصل"); see("توزيع المبلغ على الفواتير"); type("المبلغ الموزَّع", "100"); see("يُسجَّل رصيداً دائناً للعميل"); type("المبلغ الموزَّع", "99999"); see("أكبر من المبلغ المستلم"); shot("83-over"); r.onNodeWithText("حفظ الوصل").assertIsNotEnabled()
        type("المبلغ الموزَّع", "100"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("رصيد دائن للعميل"); shot("84-edited")
        icon("خيارات الوصل"); tap("إلغاء الوصل"); type("سبب الإلغاء", "سُجّل بالخطأ"); shot("85-void"); yes("إلغاء الوصل"); see("ملغى"); see("سُجّل بالخطأ"); idle(); shot("86-voided"); back(); gone("أُلغي الوصل")
        // عملة أخرى وبضاعة
        icon("وصل جديد"); see("نوع الوصل"); type("استلمنا من", "شركة البيان"); type("المبلغ", "500"); r.onNodeWithText("العملة").performScrollTo().performClick(); r.waitForIdle(); yes("€"); type("المبلغ من الوصل", "300"); see("قيمة 1 €"); type("قيمة 1 €", "1.1"); see("يُسدَّد من الفاتورة"); shot("87-foreign")
        r.onNodeWithText("نوع الوصل").performScrollTo().performClick(); r.waitForIdle(); yes("بضاعة ومبلغ"); type("الصنف", "كرتون عينات"); type("العدد", "4"); shot("88-goods"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("الأصناف المستلمة"); shot("89-both")
    }
    private fun scrollField(t: String) { r.onAllNodes(hasText(t, true)).onFirst().performScrollTo(); r.waitForIdle() }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollectTest : Flow() {
    @Test fun cashFromCarrierToOffice() {
        login(); tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى")
        scrollTo("تسليم جزئي"); r.onAllNodes(hasText("تسليم") and hasClickAction()).onFirst().performScrollTo().performClick(); see("المتبقي للتسليم"); r.onNodeWithText("الطرود المسلَّمة الآن").performTextReplacement("2")
        r.onAllNodes(isToggleable())[0].performScrollTo().performClick(); type("المبلغ", "400"); r.onAllNodes(isToggleable())[1].performScrollTo().performClick(); type("اسم الناقل", "أبو سعيد"); shot("90-cash")
        yes("تسجيل التسليم"); tap("تسليم رغم ذلك"); see("وأُنشئ الوصل"); back(); tap("المزيد"); tap("تحصيلات التسليم"); see("في ذمة أبو سعيد"); shot("91-cod")
        tap("استلمت المبلغ"); see("استلام من أبو سعيد"); type("أجرة الناقل المخصومة", "50"); see("يُغلق التحصيل بالكامل"); shot("92-remit"); type("المبلغ المستلم فعلياً", "360"); see("المجموع أكبر من"); type("المبلغ المستلم فعلياً", "350"); yes("حفظ التوريد"); see("حُفظ التوريد"); see("لا شيء للمتابعة"); tap("الكل", true); see("وُرِّد"); shot("93-done")
        tap("الشحنة", true); see("نقل إلى"); shot("94-ship")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashTest : Flow() {
    @Test fun dashboardAndNotes() {
        login(); tap("لوحة المؤشرات"); see("إيرادات الفترة"); idle(); shot("95-dash"); r.onNodeWithText("الكل").performClick(); r.waitUntil(15_000) { r.onAllNodesWithText("الكل").fetchSemanticsNodes().size == 3 }; shot("98-dash-all"); r.onNodeWithText("أعمار الديون").performScrollTo(); shot("96-dash"); r.onNodeWithText("مسار الشحنات").performScrollTo(); shot("97-dash")
        back()
        tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); icon("خيارات الفاتورة"); tap("إشعار دائن أو مدين"); see("والحد الأقصى"); type("المبلغ", "99999"); see("أكبر من"); type("المبلغ", "150"); type("سبب الإشعار", "نقص في البضاعة"); shot("99-note")
        yes("إصدار الإشعار"); see("صدر الإشعار"); see("الفاتورة الأصلية"); idle(); shot("a0-cn"); tap("الفاتورة الأصلية", true); see("إشعارات دائنة"); idle(); shot("a1-inv")
        back(); icon("خيارات الفاتورة"); tap("إلغاء الإشعار"); see("إلغاء الإشعار؟"); yes("إلغاء الإشعار"); see("أُلغي الإشعار"); idle(); see("ملغاة"); shot("a2-void")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuditTest : Flow() {
    @Test fun auditAndExport() {
        login(); tap("المزيد"); r.onNodeWithText("فحص التطابق المحاسبي").performScrollTo(); shot("80-more"); tap("فحص التطابق المحاسبي"); see("دفعة يدوية بدون وصل"); see("لا أخطاء في الحسابات"); shot("81-audit")
        tap("PST-0004", true); see("أجور شحن بحري"); back(); see("فجوات التسلسل"); back()
        r.onNodeWithText("ملفات للمحاسب").performScrollTo(); tap("ملفات للمحاسب"); see("أرصدة العملاء"); tap("الشهر الماضي"); shot("82-export"); tap("كل الفترات"); tap("مشاركة")
        val files = sent().getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!; assertEquals(4, files.size)
        val inv = r.activity.contentResolver.openInputStream(files[0])!!.bufferedReader().readText(); assertTrue(inv, inv.startsWith("\uFEFF\"Invoice No\"") && "\"PST-0004\"" in inv && inv.lines().size == 6)
        idle(); tap("تكاليف الشحنات"); org.robolectric.Robolectric.buildContentProvider(FakeMedia::class.java).create("media"); tap("حفظ على الجوال"); see("ملفات حُفظت في التنزيلات")
        assertEquals(setOf("invoices", "receipts", "customer-balances"), FakeMedia.files.keys.map { it.removePrefix("portist-").substringBefore("-20") }.toSet()); assertTrue(FakeMedia.files.values.all { it.length() > 50 })
    }
}
