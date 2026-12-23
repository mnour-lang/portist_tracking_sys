package com.portist.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assume
import org.junit.Before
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
    @Before fun localOnly() = Assume.assumeTrue("لا يعمل إلا على خادم محلي", BuildConfig.API_URL.startsWith("http://localhost"))

    protected fun shot(n: String) { r.waitForIdle(); captureScreenRoboImage("build/shots/$n.png") }
    protected fun see(t: String, sub: Boolean = true) = try { r.waitUntilAtLeastOneExists(hasText(t, sub), 15_000) } catch (e: ComposeTimeoutException) {
        val now = r.onAllNodes(SemanticsMatcher("نص") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) }).fetchSemanticsNodes().joinToString(" | ") { n -> n.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") }
        throw AssertionError("لم يظهر «$t». الظاهر الآن: $now", e)
    }
    protected fun tap(t: String, sub: Boolean = false) { see(t, sub); r.onAllNodes(hasText(t, sub) and hasClickAction()).onFirst().performClick() }
    protected fun scrollTo(t: String) = r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t, true))
    protected fun back() { r.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; r.waitForIdle() }
    protected fun type(label: String, v: String, nth: Int = 0) { r.waitForIdle(); val n = r.onAllNodes(hasText(label) and hasSetTextAction())[nth]; try { n.performScrollTo() } catch (_: AssertionError) {}; n.performTextReplacement(v); r.waitForIdle() }
    protected fun icon(d: String) { r.waitUntilAtLeastOneExists(hasContentDescription(d), 15_000); r.onAllNodesWithContentDescription(d).onFirst().performClick(); r.waitForIdle() }
    protected fun yes(t: String) { see(t); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    protected fun login(who: String = "demo", land: String = "متأخرة عن موعد الوصول") {
        see("اسم الدخول")
        r.onNodeWithText("اسم الدخول").performTextInput(who); r.onNodeWithText("كلمة السر").performTextInput("test1234")
        r.onNodeWithText("دخول").performClick(); see(land)
    }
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
    @Test fun dark() { login(); shot("17-dark-home"); tap("المالية"); tap("التكاليف"); see("صافي ربح"); scrollTo("SH-0004"); tap("SH-0004", true); see("بنود التكاليف"); shot("60-dark-costs"); back(); tap("الفواتير"); icon("فاتورة جديدة"); see("حفظ وإصدار"); shot("61-dark-invoice"); back(); tap("المزيد"); tap("المستخدمون", true); icon("مستخدم جديد"); see("الصلاحيات"); shot("62-dark-user") }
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
