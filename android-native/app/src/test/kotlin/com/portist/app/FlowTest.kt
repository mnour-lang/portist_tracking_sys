package com.portist.app

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.portist.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.*
import kotlinx.coroutines.CoroutineDispatcher

/**
 * كما على الجوال: ما ينتهي على خيط خلفي (رد من الشبكة أو قراءة ملف) تكمله الواجهة على الخيط الرئيسي، إن بقيت صفحته مفتوحة.
 * بيئة اختبار Compose 1.8 تكمله على خيطه هو، فيعمل محرّك الواجهة على خيطين معاً، ومرة كل مئات المرات يضيع تغيير أو يتداخل قياسان
 */
private fun phoneThreads(rule: Any) {
    fun find(o: Any, n: String) = generateSequence<Class<*>>(o.javaClass) { it.superclass }.firstNotNullOf { c -> c.declaredFields.firstOrNull { it.name == n } }.apply { isAccessible = true }
    val env = find(rule, "environment").get(rule)!!; val effects = find(env, "recomposerContinuationInterceptor").get(env)!!; val inner = find(effects, "delegate"); val main = Handler(Looper.getMainLooper())
    val phone = object : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext) = Looper.myLooper() != main.looper
        override fun dispatch(context: CoroutineContext, block: Runnable) { main.post(block) }
    }
    // يبقى داخله ما يؤجل العمل إلى ما بعد رسم الإطار
    val frames = inner.get(effects) as ContinuationInterceptor
    inner.set(effects, object : AbstractCoroutineContextElement(ContinuationInterceptor), ContinuationInterceptor {
        override fun <T> interceptContinuation(continuation: Continuation<T>) = phone.interceptContinuation(frames.interceptContinuation(continuation))
    })
}

/** يستخدم التطبيق كما يستخدمه الموظف، على خادم محلي ببيانات وهمية (app/src/test/seed.js) */
@OptIn(ExperimentalTestApi::class, com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
abstract class Flow {
    @get:Rule val r = createAndroidComposeRule<MainActivity>().also(::phoneThreads)

    protected fun shot(n: String) { r.waitForIdle(); Cut.look(r.onAllNodes(SemanticsMatcher("الكل") { true }, useUnmergedTree = true).fetchSemanticsNodes(), n); captureScreenRoboImage("build/shots${if (Said.lang.isEmpty()) "" else "-" + Said.lang}/$n.png") }
    /** ينتظر ظهور النص. وعند الفشل يذكر ما ظهر أثناء الانتظار ثم اختفى، كرسالة رفض */
    protected fun see(t: String, sub: Boolean = true) {
        val m = hasText(t, sub); val all = SemanticsMatcher("الكل") { true }; val passed = LinkedHashSet<String>(); var now = emptyList<String>()
        try { r.waitUntil(25_000) { val l = r.onAllNodes(all).fetchSemanticsNodes(); now = l.flatMap { it.texts() }; passed += now; l.any(m::matches) }; Said.look(r.onAllNodes(all).fetchSemanticsNodes()) }
        catch (e: ComposeTimeoutException) { runCatching { shot("fail-${javaClass.simpleName}") }; throw AssertionError("لم يظهر «$t». الظاهر الآن: ${now.joinToString(" | ")}. وظهر ثم اختفى: ${(passed - now.toSet()).joinToString(" | ")}", e) }
    }
    protected fun tap(t: String, sub: Boolean = false) { see(t, sub); r.onAllNodes(hasText(t, sub) and hasClickAction()).onFirst().performClick() }
    /** يمرّر حتى يظهر العنصر ثم يضغطه. رسالة سفلية قد تغطي آخر الصفحة، فتُخفى أولاً كما يخفيها المستخدم */
    protected fun find(t: String) { see(t); clear(); r.onAllNodes(hasText(t, true) and hasClickAction()).onFirst().performScrollTo().performClick() }
    /** يخفي الرسالة السفلية بلمسها. وعند الفشل يذكر ما بقي ظاهراً وسبب فشل اللمس، فلا يُبتلع خطأ حقيقي */
    protected fun clear() {
        val m = SemanticsMatcher("رسالة سفلية") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == tr("إخفاء الرسالة") }; val why = LinkedHashSet<String>(); var left = emptyList<String>()
        try { r.waitUntil(15_000) { val l = r.onAllNodes(m).fetchSemanticsNodes(); left = l.map { "${it.texts()} ${it.boundsInWindow} نافذة ${System.identityHashCode(it.root)}" }; if (l.isEmpty()) true else { try { r.onAllNodes(m).onFirst().performClick() } catch (e: AssertionError) { why += e.toString().take(600) }; false } } }
        catch (e: ComposeTimeoutException) { runCatching { shot("fail-${javaClass.simpleName}") }; throw AssertionError("لم تختفِ الرسالة: $left. أسباب فشل اللمس: $why", e) }
    }
    /** يمرّر القائمة إلى العنصر، وينتظره إن كان يظهر بعد وصول بياناته */
    protected fun scrollTo(t: String) { var why: AssertionError? = null; try { r.waitUntil(15_000) { try { r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t, true)); true } catch (e: AssertionError) { why = e; false } } } catch (e: ComposeTimeoutException) { throw why ?: e } }
    protected fun back() { r.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; r.waitForIdle() }
    protected fun type(label: String, v: String, nth: Int = 0) { r.waitForIdle(); val n = r.onAllNodes(hasText(label) and hasSetTextAction())[nth]; try { n.performScrollTo() } catch (_: AssertionError) {}; n.performTextReplacement(v); r.waitForIdle() }
    protected fun icon(d: String) { try { r.waitUntilAtLeastOneExists(hasContentDescription(d), 15_000) } catch (e: ComposeTimeoutException) { shot("fail"); throw e }; r.onAllNodesWithContentDescription(d).onFirst().performClick(); r.waitForIdle() }
    /** ينتظر عنصراً بأي وصف */
    protected fun await(m: SemanticsMatcher) = r.waitUntilAtLeastOneExists(m, 15_000)
    /** ينتظر اختفاء الرسالة السفلية: تغطي زر الإضافة ما دامت ظاهرة */
    protected fun gone(t: String) = r.waitUntil(15_000) { r.onAllNodesWithText(t, true).fetchSemanticsNodes().isEmpty() }
    /** ينتظر انتهاء الحفظ والمزامنة: الرجوع معطّل أثناءهما */
    protected fun idle() = r.waitUntil(15_000) { r.onAllNodes(hasContentDescription("رجوع") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    /** العنصر الأعلى: ما في النموذج المفتوح فوق الصفحة */
    protected fun top(t: String) { see(t); r.onAllNodes(hasText(t, true) and hasClickAction()).onLast().performClick() }
    protected fun yes(t: String) { see(t); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    /** ما أُرسل فعلاً إلى قائمة المشاركة */
    protected fun sent(): android.content.Intent {
        val app = org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()); var i: android.content.Intent? = null
        val end = System.currentTimeMillis() + 15_000; while (i == null) { r.waitForIdle(); app.nextStartedActivity?.let { if (it.action != "android.content.pm.action.REQUEST_PERMISSIONS") i = it }; if (System.currentTimeMillis() > end) throw AssertionError("لم تُفتح المشاركة"); Thread.sleep(50) }
        return i!!.let { it.getParcelableExtra(android.content.Intent.EXTRA_INTENT) ?: it }
    }
    /** يردّ على نافذة اختيار الملف أو الصورة بهذا الملف، أو بهذه الملفات معاً */
    protected fun choose(vararg f: java.io.File) {
        r.waitForIdle(); val a = org.robolectric.Shadows.shadowOf(r.activity); val end = System.currentTimeMillis() + 15_000; var x = a.nextStartedActivityForResult
        while (x == null) { check(System.currentTimeMillis() < end) { "لم تُفتح نافذة الاختيار" }; Thread.sleep(50); r.waitForIdle(); x = a.nextStartedActivityForResult }
        r.runOnUiThread { a.receiveResult(x.intent, android.app.Activity.RESULT_OK, f.map(android.net.Uri::fromFile).let { l -> if (l.size == 1) android.content.Intent().setData(l[0]) else android.content.Intent().apply { clipData = android.content.ClipData.newRawUri("", l[0]).apply { l.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } } } }) }; r.waitForIdle()
    }
    protected fun login(who: String = "demo", land: String = "مسار الشحنات") {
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
        r.onAllNodesWithText("الصور").onFirst().performScrollTo().performClick(); see("التقاط صور"); Thread.sleep(1500); shot("06-photos"); back()
        back(); tap("المستودع"); see("RY-01-001"); shot("07-warehouse"); r.onNodeWithContentDescription("استلام حمولة").performClick(); see("سطر 1"); shot("08-load"); back()
        tap("المالية"); see("PST-0001"); shot("09-money"); tap("المزيد"); see("الدردشة"); shot("10-more")
        tap("الدردشة"); see("عام"); tap("عام"); see("سأبدأ بالتسليم"); shot("11-chat")
    }
}

/** الشريط العلوي: ما يحتاج إجراء خلف أيقونته لا في الرئيسية، والإنشاء والبحث، والسؤال قبل الإغلاق */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BarTest : Flow() {
    @Test fun shortcutsAndLeaving() {
        see("ادخل بحسابك"); back(); see("إغلاق التطبيق؟"); see("لم تسجّل دخولك بعد"); yes("تراجع")
        login(); r.onAllNodesWithText("ما يحتاج إجراء").assertCountEquals(0); r.onAllNodesWithText("فواتير متأخرة عن الاستحقاق").assertCountEquals(0)
        icon("ما يحتاج إجراء"); see("فواتير متأخرة عن الاستحقاق"); see("مهامك"); shot("70-todo"); scrollTo("تكاليف غير مدفوعة للموردين"); scrollTo("فواتير متأخرة عن الاستحقاق"); r.onAllNodes(hasText("PST-", true) and hasClickAction()).onFirst().performClick(); see("الإجمالي"); back(); see("فواتير متأخرة عن الاستحقاق"); back()
        icon("إنشاء جديد"); see("استلام حمولة"); shot("71-create"); tap("عميل جديد"); see("حفظ"); back(); see("مسار الشحنات")
        icon("بحث في كل السجلات"); see("ابحث في كل السجلات"); back(); r.onAllNodes(hasText("وصلت") and hasClickAction()).onFirst().performClick(); see("SH-0002"); r.onAllNodesWithText("SH-0003", true).assertCountEquals(0); r.onNode(isSelected() and hasText("وصلت")).assertIsDisplayed(); shot("72-ships-arrived")
        icon("الدردشة"); see("عام"); back(); see("SH-0002"); back(); see("مسار الشحنات")
        back(); see("إغلاق التطبيق؟"); shot("73-leave"); assertFalse(r.activity.isFinishing); yes("تراجع"); r.waitForIdle(); assertFalse(r.activity.isFinishing); see("مسار الشحنات")
        back(); see("إغلاق التطبيق؟"); yes("إغلاق"); r.waitUntil(15_000) { r.activity.isFinishing }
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
        r.onNodeWithText("تسجيل التسليم").performClick(); see("يبقى على العميل"); shot("13-confirm"); tap("تسليم رغم ذلك"); see("سُجّل التسليم"); yes("تم"); back()
        tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); clear(); shot("14-invoice"); tap("تسجيل دفعة"); see("طريقة الدفع"); shot("15-pay")
        r.onNode(hasText("المبلغ") and hasSetTextAction()).performTextReplacement("850"); r.onNodeWithText("حفظ الوصل").performScrollTo().performClick()
        see("حُفظ الوصل"); yes("تم"); see("مدفوعة جزئياً"); shot("16-paid")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkTest : Flow() {
    @Config(qualifiers = "ar-w400dp-h860dp-night-xhdpi")
    @Test fun dark() { login(); shot("17-dark-home"); tap("لوحة المؤشرات"); see("إيرادات الفترة"); idle(); shot("a3-dark-dash"); back(); tap("المالية"); tap("التكاليف"); see("الربح المُحقَّق"); scrollTo("SH-0004"); tap("SH-0004", true); see("بنود التكاليف"); shot("60-dark-costs"); back(); tap("الفواتير"); icon("فاتورة جديدة"); see("حفظ وإصدار"); shot("61-dark-invoice"); back(); tap("المزيد"); tap("المستخدمون", true); icon("مستخدم جديد"); see("الصلاحيات"); shot("62-dark-user") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionTest : Flow() {
    @Test fun recreateAndSignOut() {
        login(); r.activityRule.scenario.recreate(); see("مسار الشحنات")
        tap("المزيد"); find("تسجيل الخروج"); see("تُمسح نسخة بيانات الشركة"); yes("خروج"); see("اسم الدخول"); login()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LimitedStaffTest : Flow() {
    @Test fun noMoneyShown() {
        login("layla", "وصلت وتنتظر التسليم"); r.onAllNodesWithText("المالية").assertCountEquals(0); r.onAllNodesWithText("المتبقي للتحصيل").assertCountEquals(0)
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
        login(); tap("المالية"); tap("التكاليف"); see("الربح المُحقَّق"); shot("40-costs"); tap("الموردون", true); see("مكتب الميناء"); shot("41-suppliers"); tap("الأرباح"); scrollTo("SH-0004"); tap("SH-0004", true); see("بنود التكاليف"); shot("42-shipfin")
        icon("إضافة تكلفة"); see("تكلفة جديدة"); tap("النوع"); tap("أجرة الشحن الدولي"); see("يحل محل أجرة الشحنة"); tap("أجرة الشحن الدولي"); r.onAllNodes(hasText("تخليص جمركي") and hasClickAction()).onLast().performClick(); type("المبلغ", "200"); type("المورد", "مكتب الميناء"); shot("43-cost-new"); tap("حفظ التكلفة"); see("حُفظت التكلفة"); see("بنود التكاليف (3)", true)
        scrollTo("النقل السريع"); clear(); r.onAllNodesWithContentDescription("خيارات التكلفة")[0].performClick(); tap("تسجيل دفعة"); see("المتبقي"); shot("44-cost-pay"); yes("حفظ الدفعة"); see("سُجّلت الدفعة"); back(); back()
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
        find("الإعدادات"); see("متى يُحسب الإيراد"); shot("54-settings"); tap("العملات وأسعار الصرف", true); see("ليرة تركية"); shot("55-currencies"); tap("ليرة تركية", true); type("قيمة 1 ₺ بالدولار", "0,025"); see("1 دولار = \u206640\u2069"); shot("56-currency"); yes("حفظ العملة"); see("حُفظت العملة"); back()
        tap("النسخ الاحتياطية", true); icon("نسخة الآن"); see("يدوية"); idle(); back(); back(); find("سجل العمليات"); see("إضافة مستخدم"); shot("57-activity"); back()
        find("الإعدادات"); tap("تغيير كلمة السر", true); see("كلمة السر الحالية"); shot("58-password")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class PaperTest : Flow() {
    private fun page(t: String) { r.waitUntilAtLeastOneExists(hasContentDescription(t), 20_000); Thread.sleep(900); r.waitForIdle() }
    @Test fun previewAndShare() {
        login(); tap("المالية"); tap("الكل"); scrollTo("PST-0005"); tap("PST-0005", true); icon("طباعة ومشاركة"); see("إرسال عبر واتساب"); page("الصفحة 1 من 1"); shot("70-paper-invoice")
        icon("لغة المستند"); yes("الإنجليزية"); page("الصفحة 1 من 1"); shot("71-paper-en"); r.onAllNodesWithContentDescription("الصفحة 1 من 1").onFirst().performClick(); icon("إغلاق"); back(); back()
        tap("المزيد"); tap("العملاء", true); tap("شركة البيان", true); see("كشف حساب"); shot("72-customer"); tap("كشف حساب"); page("الصفحة 1 من 1"); shot("73-statement"); back(); back(); back()
        tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى"); scrollTo("استلمها"); shot("74-cargo"); icon("طباعة وصل التسليم DL-0001"); page("الصفحة 1 من 1"); shot("75-delivery"); back()
        icon("خيارات الحمولة"); tap("ورقة حالة الشحنة"); page("الصفحة 1 من 1"); back(); icon("خيارات الحمولة"); tap("مشاركة المعلومات والصور"); see("تُرسل صورتان مع المعلومات"); Thread.sleep(800); shot("76-share"); yes("إرسال عبر واتساب")
        val x = sent(); assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, x.action); assertEquals(2, x.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!.size); x.getStringExtra(android.content.Intent.EXTRA_TEXT)!!.let { m -> assertTrue(m, if (Ui.arabic) m.startsWith("حمولة شركة البيان\nالحالة: وصلت — الشحنة SH-0002 — سُلّمت جزئياً (10 / 25 طرد)") else "شركة البيان\n${tr("الحالة")}: ${tr("وصلت")} — " in m && "SH-0002" in m && "10 / 25" in m) }
        icon("خيارات الحمولة"); tap("مشاركة المعلومات والصور"); see("إرفاق الصور"); r.onNodeWithText("إرفاق الصور").performClick(); see("تُرسل المعلومات وحدها"); yes("تطبيق آخر")
        sent().let { assertEquals("text/plain", it.type); assertFalse(it.hasExtra(android.content.Intent.EXTRA_STREAM)) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class WarehouseShareTest : Flow() {
    @Test fun shareFromWarehouse() {
        login(); tap("المستودع"); see("RY-01-001"); icon("مشاركة الحمولة RY-01-001"); see("${tr("الحالة")}: ${tr("في المستودع")}"); see("لا صور لهذه الحمولة"); shot("77-share-wh"); yes("إرسال عبر واتساب")
        sent().let { assertEquals(android.content.Intent.ACTION_SEND, it.action); assertTrue(it.getStringExtra(android.content.Intent.EXTRA_TEXT)!!.contains("${tr("المستحقات")}: ${tr("مدفوع جزء والمتبقي جزء")}")) }
        tap("RY-01-001", true); see("تحميل في شحنة"); shot("78-load"); type("وصف البضاعة", "سجاد يدوي"); r.onNodeWithText("مشاركة").performScrollTo().performClick(); see("احفظ التعديلات أولاً"); clear(); type("وصف البضاعة", "سجاد"); r.onNodeWithText("مشاركة").performScrollTo().performClick(); see("مشاركة معلومات الحمولة")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptFlowTest : Flow() {
    @Test fun allocateEditAndVoid() {
        login(); tap("المالية"); tap("الوصولات"); see("رقم الوصل أو العميل"); icon("وصل جديد"); see("نوع الوصل"); r.onNodeWithText("حفظ الوصل").assertIsNotEnabled()
        type("استلمنا من", "شركة البيان"); type("المبلغ", "1500"); see("الموزَّع"); shot("80-receipt")
        scrollField("PST-0005"); shot("81-auto"); yes("حفظ الوصل"); see("حُفظ الوصل"); yes("تم"); see("موزّع على الفواتير"); shot("82-saved")
        icon("تعديل الوصل"); see("تعديل الوصل"); see("توزيع المبلغ على الفواتير"); type("المبلغ الموزَّع", "100"); see("يُسجَّل رصيداً دائناً للعميل"); type("المبلغ الموزَّع", "99999"); see("أكبر من المبلغ المستلم"); shot("83-over"); r.onNodeWithText("حفظ الوصل").assertIsNotEnabled()
        type("المبلغ الموزَّع", "100"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("رصيد دائن للعميل"); shot("84-edited")
        // النسخة وصل جديد بتاريخ اليوم وبلا توزيع من الأصل
        icon("خيارات الوصل"); tap("نسخ إلى وصل جديد"); see("نوع الوصل"); r.onNode(hasText("المبلغ") and hasSetTextAction()).assert(hasText("1500")); r.onNode(hasText("استلمنا من") and hasSetTextAction()).assert(hasText("شركة البيان")); shot("84-copy"); see("+905550000002"); type("استلمنا من", "مؤسسة الريان للتجارة"); see("+905550000001"); back(); tap("تجاهل ما كُتب"); see("موزّع على الفواتير")
        icon("خيارات الوصل"); tap("إلغاء الوصل"); type("سبب الإلغاء", "سُجّل بالخطأ"); shot("85-void"); yes("إلغاء الوصل"); see("ملغى"); see("سُجّل بالخطأ"); idle(); shot("86-voided"); back(); gone("أُلغي الوصل")
        // عملة أخرى وبضاعة
        icon("وصل جديد"); see("نوع الوصل"); type("استلمنا من", "شركة البيان"); type("المبلغ", "500"); r.onNodeWithText("العملة").performScrollTo().performClick(); r.waitForIdle(); yes("€"); type("المبلغ من الوصل", "300"); see("قيمة 1 €"); type("قيمة 1 €", "1.1"); see("يُسدَّد من الفاتورة"); shot("87-foreign")
        r.onNodeWithText("نوع الوصل").performScrollTo().performClick(); r.waitForIdle(); yes("بضاعة ومبلغ"); type("الصنف", "كرتون عينات"); type("العدد", "4"); shot("88-goods"); yes("حفظ الوصل"); see("حُفظ الوصل"); yes("تم"); see("الأصناف المستلمة"); shot("89-both")
    }
    private fun scrollField(t: String) { r.onAllNodes(hasText(t, true)).onFirst().performScrollTo(); r.waitForIdle() }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptOptionsTest : RecordsFlow() {
    /** خيارات الوصل في الموقع كلها: الرقم، والفاتورة المرتبطة، ومسح التوزيع، والإلغاء والعودة منه، والمعاينة، وحجم الملف */
    @Test fun everyOptionOfTheSite() {
        /** طول الصفحة إلى عرضها كما تظهر: 1.41 لورقة A4 */
        fun tall(v: ClosedRange<Double>) = r.waitUntil(15_000) { r.waitForIdle(); r.onAllNodes(hasContentDescription("الصفحة 1 من 1")).fetchSemanticsNodes().any { it.size.height / it.size.width.toDouble() in v } }
        login(); tap("المالية"); tap("الوصولات"); icon("وصل جديد"); val next = ask { nextReceipt() }; has("رقم الوصل", next)
        // فاتورة بلا عميل ولا مبلغ: تملأ ما بقي فارغاً
        type("الفاتورة المرتبطة", "5"); tap("PST-0005", true); see("شركة البيان"); find("تعبئة المبلغ بالمتبقي"); has("استلمنا من", "شركة البيان"); has("وذلك عن", "دفعة عن الفاتورة PST-0005"); has("الهاتف", "+905550000002"); absent("تعبئة المبلغ بالمتبقي"); shot("90-linked")
        find("مسح التوزيع"); see("غير موزَّع، يُسجَّل رصيداً دائناً"); r.onNodeWithText("مسح التوزيع").assertIsNotEnabled(); find("توزيع تلقائي"); r.waitUntil(15_000) { r.waitForIdle(); r.onAllNodesWithText("غير موزَّع", true).fetchSemanticsNodes().isEmpty() }
        // الرقم: يُكتب غيره، ومن يمسحه يعود إليه الرقم التالي
        type("رقم الوصل", ""); type("الهاتف", "+90 555"); has("رقم الوصل", next); type("رقم الوصل", "RC-0900"); type("المستلم من الشركة", ""); type("ملاحظات", "الباقي عند التسليم"); type("رقم الشيك / الحوالة / البنك", "TR-1")
        // ورقة A4 في النموذج هي نفسها في صفحة الطباعة
        r.onNodeWithText("معاينة الوصل").performScrollTo(); tap("ورقة A4 كاملة"); shot("91-options"); icon("معاينة الوصل"); await(hasContentDescription("الصفحة 1")); shot("92-preview"); icon("إغلاق")
        yes("حفظ الوصل"); see("حُفظ الوصل"); yes("طباعة"); see("حجم الملف عند الحفظ والمشاركة"); tall(1.40..1.43); assertTrue(Ui.fullSheet); shot("93-print"); find("بحجم الوصل نفسه"); assertFalse(Ui.fullSheet); tall(.6..1.0); shot("94-fit")
        // نظام الطباعة يرفض السياق المغلَّف بلغة التطبيق، فيؤخذ من السياق الأصلي: هو الشاشة على الجوال، والتطبيق في Robolectric
        val printer = r.activity.getSystemService(android.print.PrintManager::class.java); assertSame(r.activity.application, printer.javaClass.getDeclaredField("mContext").apply { isAccessible = true }.get(printer)); back()
        val d = ask { receipt("RC-0900") }; assertEquals(listOf("RC-0900", "PST-0005", "", "TR-1", "الباقي عند التسليم", "+90 555"), listOf("no", "inv", "emp", "ref", "notes", "phone").map(d::str)); assertEquals(d.num("t"), allocated(d).getValue("PST-0005"), 0.0)
        // الإلغاء من النموذج، ثم العودة منه بتوزيع جديد
        icon("تعديل الوصل"); see("تعديل الوصل"); see("توزيع المبلغ على الفواتير"); r.onNode(hasText("رقم الوصل") and hasText("RC-0900")).assertIsNotEnabled(); find("وصل ملغى"); type("سبب الإلغاء", "سُجّل بالخطأ"); absent("توزيع المبلغ على الفواتير"); shot("95-void"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("ملغى"); see("سُجّل بالخطأ"); clear(); assertTrue(allocated(ask { receipt("RC-0900") }).isEmpty())
        icon("تعديل الوصل"); see("سبب الإلغاء"); find("وصل ملغى"); see("غير موزَّع، يُسجَّل رصيداً دائناً"); find("توزيع تلقائي"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("موزّع على الفواتير"); clear(); assertEquals(d.num("t"), allocated(ask { receipt("RC-0900") }).getValue("PST-0005"), 0.0)
        // بضاعة: الحالة وملاحظتها حقلان معاً، والفاتورة تبقى مكتوبة وإن لم يوزَّع عليها شيء
        icon("رجوع"); icon("وصل جديد"); see("نوع الوصل"); r.onNodeWithText("نوع الوصل").performClick(); r.waitForIdle(); yes("استلام بضاعة"); type("استلمنا من", "شركة البيان"); type("الفاتورة المرتبطة", "PST-7777"); type("الصنف", "كرتون"); see("غير موجودة في الفواتير المحفوظة"); type("ملاحظة الحالة", "زاوية مبللة"); r.onNodeWithText("الحالة").performScrollTo().performClick(); r.waitForIdle(); yes("بها ملاحظة"); shot("96-goods"); yes("حفظ الوصل"); see("حُفظ الوصل"); yes("تم"); see("زاوية مبللة")
        ask { receipts() }.values.maxBy { it.long("ts") }.let { x -> val g = ask { receipt(x.str("code")) }; assertEquals("PST-7777", g.str("inv")); assertEquals("n", g.docs("items")[0].str("c")) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CargoReceiptTest : RecordsFlow() {
    /** دفعة من عميل حمولة: وصل باسمه وهاتفه عن الشحنة، ويُوزَّع على فواتير الحمولة قبل الأقدم منها */
    @Test fun fromTheConsignment() {
        login(); tap("الشحنات"); scrollTo("SH-0004"); open("SH-0004"); see("الحمولات ("); scrollTo("مصابيح"); r.onAllNodesWithContentDescription("خيارات الحمولة").onLast().performClick(); r.waitForIdle(); tap("وصل استلام من العميل")
        has("استلمنا من", "شركة البيان"); has("الهاتف", "+905550000002"); has("وذلك عن", "دفعة عن الشحنة SH-0004"); type("المبلغ", "1000"); see("1,000.00"); has("الفاتورة المرتبطة", "PST-0005"); shot("97-cargo")
        // اسم آخر يتبعه هاتفه، وما كُتب باليد يبقى
        type("استلمنا من", "مؤسسة الريان للتجارة"); has("الهاتف", "+905550000001"); type("استلمنا من", "شركة"); has("الهاتف", ""); type("الهاتف", "+90 555"); type("استلمنا من", "شركة البيان"); has("الهاتف", "+90 555"); has("الفاتورة المرتبطة", "PST-0005")
        yes("حفظ الوصل"); see("حُفظ الوصل"); val d = ask { receipts() }.values.maxBy { it.long("ts") }.let { x -> ask { receipt(x.str("code")) } }
        assertEquals(mapOf("PST-0005" to 1000.0), allocated(d)); assertEquals(Tongue.write("دفعة عن الشحنة SH-0004"), d.str("for"))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollectTest : Flow() {
    @Test fun cashFromCarrierToOffice() {
        login(); tap("الشحنات"); see("SH-0002"); r.onAllNodes(hasText("SH-0002", true) and hasClickAction()).onFirst().performClick(); see("نقل إلى")
        scrollTo("تسليم جزئي"); r.onAllNodes(hasText("تسليم") and hasClickAction()).onFirst().performScrollTo().performClick(); see("المتبقي للتسليم"); r.onNodeWithText("الطرود المسلَّمة الآن").performTextReplacement("2")
        r.onAllNodes(isToggleable())[0].performScrollTo().performClick(); type("المبلغ", "400"); r.onAllNodes(isToggleable())[1].performScrollTo().performClick(); type("اسم الناقل", "أبو سعيد"); shot("90-cash")
        yes("تسجيل التسليم"); tap("تسليم رغم ذلك"); see("أُنشئ وصل الاستلام"); see("إرسال وصل الاستلام"); shot("90-cash-saved"); yes("تم"); back(); tap("المزيد"); tap("تحصيلات التسليم"); see("في ذمة أبو سعيد"); shot("91-cod")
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupTest : Flow() {
    @Test fun stampAndRates() {
        login(); tap("المزيد"); r.onNodeWithText("الإعدادات").performScrollTo().performClick(); see("متى يُحسب الإيراد"); scrollTo("تغيير الصورة"); shot("90-settings"); r.onAllNodesWithText("إعادة الختم الأصلي").assertCountEquals(0)
        tap("تغيير الصورة"); choose(java.io.File.createTempFile("stamp", ".png").apply { outputStream().use { o -> android.graphics.Bitmap.createBitmap(900, 450, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.MAGENTA) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } })
        see("الختم الجديد"); shot("91-stamp"); yes("حفظ الختم"); see("تغيّر الختم"); scrollTo("إعادة الختم الأصلي"); idle(); clear(); tap("إعادة الختم الأصلي"); see("ختم الشركة الأصلي"); yes("إعادة"); see("عاد الختم الأصلي"); idle()
        scrollTo("العملات وأسعار الصرف"); tap("العملات وأسعار الصرف", true); see("لم تُحدَّث من هذا الجوال بعد"); shot("92-currencies"); tap("جلب الأسعار ومراجعتها"); see("مراجعة الأسعار الجديدة"); see("تطبيق على عملتين"); see("لا سعر لها في المصدر"); shot("93-rates")
        top("ليرة تركية"); see("تطبيق على عملة واحدة"); yes("تطبيق على عملة واحدة"); see("تحدّثت أسعار الصرف"); see("1 € = 1.25"); see("1 $ = 33.3333 ₺"); see("آخر تحديث من هذا الجوال")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColumnsTest : Flow() {
    @Test fun columns() {
        login(); tap("المالية"); tap("مسودات", true); tap("PST-0003", true); see("إصدار الفاتورة"); icon("تعديل الفاتورة"); see("حفظ وإصدار"); r.onNodeWithText("الأعمدة").performScrollTo().performClick(); see("أعمدة الفاتورة"); shot("94-columns")
        r.onNodeWithText("عمود جديد").performScrollTo().performClick(); see("نوع العمود"); type("الاسم", "رسوم المكتب"); r.onNodeWithText("نوع العمود").performClick(); yes("نسبة من عمود آخر"); see("تُكتب النسبة في كل بند"); r.onNodeWithText("أثره في الإجمالي").performScrollTo().performClick(); yes("يُجمع"); shot("95-column")
        yes("رجوع إلى الأعمدة"); see("نسبة من ${com.portist.core.term("الوزن (كغ)")}، يُجمع"); r.onNodeWithText("ترتيب").performScrollTo().performClick(); icon("نقل رسوم المكتب لأعلى"); shot("96-sort"); type("اسم القالب", "مع الرسوم"); tap("حفظ كقالب"); see("حُفظ القالب"); see("تطبيق"); shot("97-template")
        clear(); r.onAllNodes(hasText("تم") and hasClickAction()).onLast().performScrollTo().performClick(); gone("القوالب المحفوظة"); r.onNodeWithText("رسوم المكتب").performScrollTo().performTextReplacement("10"); see("رسوم المكتب"); shot("98-row")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupUiTest : Flow() {
    @Test fun saveResetImportRestore() {
        FakeMedia.files.clear(); org.robolectric.Robolectric.buildContentProvider(FakeMedia::class.java).create("media")
        java.io.File(r.activity.filesDir, "crash.txt").writeText("java.lang.IllegalStateException: عطل تجريبي\n\tat com.portist.app.X.y(X.kt:1)")
        login(); tap("المزيد"); find("الإعدادات"); tap("النسخ الاحتياطية", true); icon("نسخة الآن"); see("يدوية"); idle(); shot("100-backups"); tap("يدوية", true); see("استعادة هذه النسخة"); shot("101-snapshot"); yes("حفظ ملف على الجوال"); see("حُفظ الملف"); idle()
        val file = FakeMedia.files.entries.first { it.key.startsWith("portist-backup-") && it.key.endsWith(".json") }.value; check("PST-0001" in file.readText() && "pst_users" !in file.readText()); file.copyTo(java.io.File("build/shots/backup.json"), true)
        tap("تصفير البيانات", true); see("ولا تعيده أي نسخة"); r.onNodeWithText("تصفير البيانات نهائياً").assertIsNotEnabled(); type("اكتب كلمة تصفير للتأكيد", "تصفير"); shot("102-reset"); tap("تصفير البيانات نهائياً"); see("هذا آخر تأكيد"); yes("مسح كل شيء"); see("تم تصفير البيانات"); see("قبل تصفير"); idle()
        tap("استيراد ملف نسخة", true); choose(file); see("يُضاف 5 من 5"); shot("103-import"); top("إضافة الناقص"); see("اكتمل الاستيراد"); shot("104-imported"); yes("تم"); r.waitForIdle()
        tap("قبل تصفير", true); see("استعادة هذه النسخة"); yes("استعادة هذه النسخة"); see("كل ما سُجّل بعدها يختفي"); shot("105-restore"); yes("استعادة"); see("تمت الاستعادة"); idle(); see("قبل استعادة"); back(); back()
        find("سجل أخطاء النظام"); see("عطل تجريبي"); tap("عطل تجريبي", true); see("X.kt:1"); shot("106-syslog"); icon("مسح السجل"); see("تُحذف رسائل الأخطاء وحدها"); yes("مسح"); see("لا أخطاء مسجلة"); back(); tap("الشحنات"); see("SH-0001")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommentsTest : Flow() {
    @Test fun commentsAndTasksOnRecords() {
        login(); tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); icon("التعليقات"); see("اكتب ملاحظة يراها الفريق")
        // إشارة إلى زميل ثم إرسال
        icon("أشِر إلى زميل"); see("ليلى"); tap("ليلى"); r.waitForIdle(); val box = hasSetTextAction() and hasText("@ليلى", true); await(box); r.onNode(box).performTextInput("راجعي المبلغ"); icon("إرسال"); see("@ليلى راجعي المبلغ"); shot("110-comments")
        icon("خيارات الرسالة"); see("تثبيت"); shot("111-comment-menu"); tap("تثبيت"); await(hasContentDescription("مثبّت"))
        icon("خيارات الرسالة"); tap("تعديل"); see("تعديل تعليقك"); r.onNode(hasSetTextAction()).performTextReplacement("راجعي المبلغ والموعد"); icon("حفظ التعديل"); see("معدّل"); shot("112-pinned")
        // مهمة على السجل نفسه، ثم فتح السجل منها
        icon("مهام هذا السجل"); see("لا مهام على هذا السجل"); tap("مهمة جديدة"); type("عنوان المهمة", "تحصيل الدفعة"); shot("113-task-on-record"); tap("حفظ المهمة"); see("حُفظت المهمة"); see("راجعي المبلغ")
        idle(); icon("مهام هذا السجل"); see("تحصيل الدفعة"); shot("114-record-tasks"); top("تحصيل الدفعة"); see("المسؤول"); gone("حُفظت المهمة"); back(); see("راجعي المبلغ والموعد"); icon("خيارات الرسالة"); tap("حذف"); see("يختفي عند كل الفريق"); yes("حذف"); see("اكتب ملاحظة يراها الفريق")
        icon("مهام هذا السجل"); top("تحصيل الدفعة"); tap("PST-0001", true); see("تسجيل دفعة")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TasksTest : Flow() {
    @Test fun groupsAndRules() {
        login(); tap("المزيد"); find("المهام"); see("متأخرة (1)"); shot("115-tasks"); icon("المهام التلقائية"); see("وصول شحنة"); idle()
        tap("وصول شحنة", true); see("المدير الأعلى"); find("حمولة راكدة"); see("بعد كم يوماً"); shot("116-rules"); tap("حفظ وتشغيل الآن"); see("أُنشئت"); see("مهمة"); idle(); see("تلقائية"); see("شحنة"); shot("117-auto")
        r.onAllNodes(isToggleable()).onFirst().performClick(); see("المنجزة"); shot("118-done")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatUiTest : Flow() {
    @Test fun groupAndAttachment() {
        login(); tap("المزيد"); tap("الدردشة", true); see("عام"); shot("119-chats"); icon("محادثة جديدة"); tap("مجموعة"); type("اسم المجموعة", "فريق الميناء"); tap("ليلى"); shot("120-new-group"); tap("إنشاء المجموعة"); see("ابدأ المحادثة برسالة"); see("ليلى"); see("سامر")
        icon("إرفاق سجل"); see("شحنة"); r.onAllNodes(hasSetTextAction()).onLast().performTextInput("SH-0002"); r.waitUntil(10_000) { r.onAllNodes(hasText("SH-0003", true)).fetchSemanticsNodes().isEmpty() }; shot("121-pick-record"); top("SH-0002"); r.waitForIdle()
        r.onNode(hasSetTextAction() and hasText("اكتب رسالة")).performTextInput("وصلت، ابدأوا التخليص"); shot("122-attached"); icon("إرسال"); see("وصلت، ابدأوا التخليص"); shot("123-group")
        icon("خيارات الرسالة"); tap("حذف الرسالة"); see("تختفي عند كل من"); yes("حذف"); see("لا رسائل بعد")
        r.onNode(hasSetTextAction()).performTextInput("أهلاً"); icon("إرسال"); see("أهلاً"); back(); see("فريق الميناء"); shot("124-chats")
    }
}
