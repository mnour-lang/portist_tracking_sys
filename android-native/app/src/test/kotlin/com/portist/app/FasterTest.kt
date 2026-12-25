package com.portist.app

import android.content.Intent
import android.content.pm.PackageInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.text.input.ImeAction
import com.portist.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** إدخال أسرع، وسؤال قبل ضياع ما كُتب، والمراسلة المباشرة، وما بعد الحفظ */
abstract class FasterFlow : RecordsFlow() {
    protected val app get() = r.activity.application as PortistApp
    private val here get() = hasSetTextAction() and isFocused()
    /** المؤشر الآن في هذا الحقل */
    protected fun on(label: String) = try { r.waitUntil(10_000) { r.onAllNodes(hasText(label) and here).fetchSemanticsNodes().isNotEmpty() } } catch (e: ComposeTimeoutException) { throw AssertionError("المؤشر ليس في «$label» بل في ${r.onAllNodes(here).fetchSemanticsNodes().map { it.texts() }}") }
    /** يكتب حيث المؤشر، كلوحة المفاتيح */
    protected fun keys(v: String) { r.onNode(here).performTextInput(v); r.waitForIdle() }
    /** زر لوحة المفاتيح: «التالي» أو «تم» */
    protected fun enter() { r.onNode(here).performImeAction(); r.waitForIdle() }
    protected fun action(a: ImeAction) = r.onNode(here).assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, a))
    protected fun box(label: String, nth: Int = 0) = r.onAllNodes(hasText(label) and hasSetTextAction())[nth]
    protected fun saved() = app.drafts.list.value
    /** ما كُتب فعلاً على الجوال، كما يقرؤه التطبيق بعد إغلاقه وفتحه */
    protected fun stored(): List<Kept> { Thread.sleep(700); return Drafts(app).list.value }
    protected fun drafts(n: Int) = try { r.waitUntil(10_000) { saved().size == n } } catch (e: ComposeTimeoutException) { throw AssertionError("المسودات ليست $n بل: ${saved().map { it.of to it.d }}") }
    protected fun install(vararg p: String) = p.forEach { n -> shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = n }) }
    /** المدير على جهاز آخر */
    protected fun <T> admin(f: suspend Portist.() -> T): T = kotlinx.coroutines.runBlocking { var s: Session? = null; val p = Portist(Api(LocalServer.url) { s?.token }) { s?.user }; s = p.login("demo", "test1234"); p.f() }
    protected fun loads() = ask { kv("pst_wh").getValue("pst_wh") }.values
    /** المحادثة التي فُتحت: الرقم والرسالة */
    protected fun chat(): Pair<String, String> { val i = sent(); assertEquals(Intent.ACTION_VIEW, i.action); assertEquals("com.whatsapp", i.`package`); val u = i.data!!; assertEquals("wa.me", u.host); return u.lastPathSegment!! to u.getQueryParameter("text")!! }
    protected fun form() { icon("استلام حمولة"); see("سطر 1") }
    protected fun deliver(to: String) { clear(); scrollTo(to); r.onAllNodes(hasText("تسليم") and hasClickAction()).onFirst().performScrollTo().performClick(); see("المتبقي للتسليم") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypingTest : FasterFlow() {
    /** النافذة بارتفاع ما يبقى فوق لوحة المفاتيح: كل زر يُضغط هنا ظاهر دون تمرير الصفحة */
    @org.robolectric.annotation.Config(qualifiers = "+h560dp")
    @Test fun receiveLoadsFromTheKeyboard() {
        login(); tap("المستودع"); form(); box("العميل المرسل").performClick(); keys("البيان"); action(ImeAction.Next); tap("شركة البيان")
        // هاتف العميل وعنوانه يُملآن من سجله، فتكمل الكتابة في أول فراغ
        on("العدد"); r.onAllNodes(hasText("نسخ السطر") and hasClickAction()).onLast().assertIsDisplayed(); keys("12"); action(ImeAction.Next); enter(); on("كغ"); keys("240"); enter(); on("طول"); keys("60"); enter(); on("عرض"); keys("40"); enter(); on("ارتفاع"); keys("50"); shot("260-typing")
        // السطر المنسوخ: قيمه كلها، والرقم الجديد يحل محل المنسوخ. والزر يبقى ظاهراً لنسخ الذي بعده
        yes("نسخ السطر"); see("سطر 2"); on("العدد"); box("كغ", 1).assert(hasText("240")); box("ارتفاع", 1).assert(hasText("50")); keys("7"); box("العدد", 1).assert(hasText("7")); box("العدد", 0).assert(hasText("12")); shot("261-copied")
        yes("سطر جديد"); see("سطر 3"); on("العدد"); box("كغ", 2).assert(hasText("")); keys("3"); enter(); on("كغ"); repeat(3) { enter() }; on("ارتفاع"); enter(); on("وصف البضاعة"); keys("أقمشة"); enter(); on("اسم المستلم"); enter(); on("هاتف المستلم")
        // المستلم مطلوب: الكتابة تعود إليه
        yes("حفظ واستلام أخرى"); see("اكتب اسم المستلم"); on("اسم المستلم"); keys("ماجد"); yes("حفظ واستلام أخرى"); see("حُفظت الحمولة"); on("العدد"); absent("سطر 2"); box("العميل المرسل").assert(hasText("شركة البيان")); box("وصف البضاعة").assert(hasText("")); box("اسم المستلم").assert(hasText("")); shot("262-another")
        keys("4"); type("اسم المستلم", "ماجد"); gone("حُفظت الحمولة"); yes("حفظ واستلام أخرى"); see("حُفظت الحمولة"); on("العدد"); idle(); assertTrue("لا مسودة لما حُفظ", saved().isEmpty())
        back(); see("BN-02-002"); see("BN-02-001"); absent("الحمولة لم تُحفظ بعد"); shot("263-two-loads")
        val l = loads().filter { it.str("cu") == "شركة البيان" }.sortedBy { it.str("code") }; assertEquals(listOf("BN-02-001", "BN-02-002"), l.map { it.str("code") }); assertEquals(listOf("12", "7", "3"), l[0].docs("lines").map { it.str("n") }); assertEquals("أقمشة", l[0].str("goods")); assertEquals(4.0, l[1].num("pk"), 0.0); assertEquals("+905550000002", l[1].str("snP"))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LastFieldTest : FasterFlow() {
    /** آخر حقل ينهي الكتابة بدل «التالي»، وزر الحفظ ظاهر تحته */
    @Test fun closesTheKeyboard() {
        login(); tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); clear(); tap("تسجيل دفعة"); see("طريقة الدفع"); box("المبلغ").performClick(); on("المبلغ"); action(ImeAction.Next); enter(); on("ملاحظات"); r.onNode(hasText("حفظ الوصل") and hasClickAction()).assertIsDisplayed(); action(ImeAction.Done); enter(); r.onAllNodes(hasSetTextAction() and isFocused()).assertCountEquals(0); back()
        // سطر جديد في الفاتورة تبدأ الكتابة فيه، وزر الإضافة يبقى ظاهراً تحت آخر حقوله
        icon("فاتورة جديدة"); see("حفظ وإصدار"); type("العميل", "شركة البيان"); r.onNodeWithText("إضافة بند").performScrollTo().performClick(); on("الوصف"); keys("تخليص"); r.onNodeWithText("إضافة بند").assertIsDisplayed(); shot("259-new-row"); back(); yes("تجاهل ما كُتب"); see("PST-0001"); assertTrue(saved().isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LeaveTest : FasterFlow() {
    @Test fun nothingWrittenIsLost() {
        login(); tap("المستودع"); form(); back(); see("RY-01-001"); assertTrue(saved().isEmpty())
        form(); type("العميل المرسل", "شركة البيان"); type("العدد", "9"); type("اسم المستلم", "ماجد"); back(); see("الحمولة لم تُحفظ بعد"); shot("264-leave"); yes("متابعة الكتابة"); box("العدد").assert(hasText("9"))
        icon("رجوع"); see("الحمولة لم تُحفظ بعد"); yes("حفظ كمسودة"); see("RY-01-001"); see("حُفظت المسودة على هذا الجوال"); gone("حُفظت المسودة على هذا الجوال")
        form(); see("مسودة لم تكتمل"); see("شركة البيان"); shot("265-draft"); yes("متابعة"); r.waitForIdle(); box("العدد").assert(hasText("9")); box("هاتف المرسل").assert(hasText("+905550000002")); absent("مسودة لم تكتمل"); back(); see("RY-01-001"); absent("الحمولة لم تُحفظ بعد")
        // نموذج جديد لا يمس المسودة، وتجاهله لا يحذفها
        form(); see("مسودة لم تكتمل"); type("العدد", "3"); absent("مسودة لم تكتمل"); back(); see("الحمولة لم تُحفظ بعد"); yes("تجاهل ما كُتب"); see("RY-01-001"); assertEquals(listOf("9"), saved().map { it.d.docs("lines")[0].str("n") })
        // إغلاق التطبيق فجأة: ما كُتب صار على الجوال دون أي ضغطة
        form(); type("العدد", "5"); r.mainClock.advanceTimeBy(1500); drafts(2); assertEquals(saved().map { it.d }, stored().map { it.d }); assertEquals(setOf("u1"), stored().map { it.by }.toSet()); back(); yes("تجاهل ما كُتب"); see("RY-01-001"); drafts(1)
        // الحفظ ينهي المسودة
        form(); yes("متابعة"); r.waitForIdle(); yes("حفظ واستلام أخرى"); see("حُفظت الحمولة"); idle(); drafts(0); assertEquals(1, loads().count { it.str("cu") == "شركة البيان" }); back(); see("BN-02-001")

        // تعديل سجل محفوظ: سؤال بلا مسودة، كي لا تُكتب نسخة قديمة فوق أحدث منها
        tap("المزيد"); find("العملاء"); open("معرض السلام"); icon("تعديل العميل"); see("حفظ العميل"); type("الهاتف", "+905551112233"); back(); see("بيانات العميل لم تُحفظ بعد"); absent("حفظ كمسودة"); shot("266-leave-edit"); yes("تجاهل ما كُتب"); see("آخر الشحنات"); assertTrue(saved().isEmpty()); back(); back()
        // الفاتورة لها مسودة على الخادم، فالزر هنا باسم آخر
        tap("المالية"); tap("الفواتير"); icon("فاتورة جديدة"); see("حفظ وإصدار"); type("العميل", "شركة البيان"); back(); see("الفاتورة لم تُحفظ بعد"); shot("267-leave-invoice"); yes("حفظ على الجوال"); see("PST-0001"); icon("فاتورة جديدة"); see("مسودة لم تكتمل"); clear(); icon("حذف المسودة"); see("حذف المسودة؟"); yes("حذف"); drafts(0); absent("مسودة لم تكتمل"); back(); see("PST-0001")
        // تسليم لم يكتمل يعود لحمولته وحدها
        tap("الشحنات"); open("SH-0002"); deliver("قطع غيار"); type("الطرود المسلَّمة الآن", "4"); type("ملاحظة", "بقي الباقي في المستودع"); icon("رجوع"); see("التسليم لم يُسجَّل بعد"); yes("حفظ كمسودة"); see("الحمولات (2)"); deliver("قطع غيار"); see("مسودة لم تكتمل"); clear(); yes("متابعة"); r.waitForIdle(); box("الطرود المسلَّمة الآن").assert(hasText("4")); box("ملاحظة").assert(hasText("بقي الباقي في المستودع")); back(); back()
        // المسودات لصاحبها وحده، وتبقى بعد خروجه
        tap("المزيد"); find("تسجيل الخروج"); see("على هذا الجوال مسودة واحدة لم تكتمل"); shot("268-sign-out"); yes("خروج"); login("layla"); tap("الشحنات"); open("SH-0002"); deliver("قطع غيار"); absent("مسودة لم تكتمل"); assertEquals(1, saved().size); assertEquals(1, stored().size)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LeaveSheetTest : FasterFlow() {
    /** زر الرجوع في اللوحة القصيرة، ولها نافذة وحدها فوق الصفحة */
    private fun backOut() { r.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }; r.waitForIdle() }
    /** لمسة خارجها، أعلى الشاشة */
    private fun outside() { r.onNode(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f) and hasClickAction()).performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, 60f)) }; r.waitForIdle() }
    private fun pay() { tap("تسجيل دفعة"); see("طريقة الدفع") }
    @Test fun shortFormsAskToo() {
        login(); tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); clear()
        // لم يُكتب فيها شيء: تُغلق دون سؤال
        pay(); backOut(); gone("طريقة الدفع"); absent("ما كتبته لم يُحفظ بعد"); pay(); outside(); gone("طريقة الدفع"); absent("ما كتبته لم يُحفظ بعد"); see("تسجيل دفعة")
        // كُتب فيها: السؤال أولاً، ومن يتابع يجد ما كتبه
        pay(); type("ملاحظات", "نقداً في المكتب"); backOut(); see("ما كتبته لم يُحفظ بعد"); shot("299-leave-sheet"); yes("متابعة الكتابة"); gone("ما كتبته لم يُحفظ بعد"); box("ملاحظات").assert(hasText("نقداً في المكتب")).assertIsDisplayed()
        outside(); see("ما كتبته لم يُحفظ بعد"); yes("متابعة الكتابة"); gone("ما كتبته لم يُحفظ بعد"); box("ملاحظات").assert(hasText("نقداً في المكتب")).assertIsDisplayed(); shot("29a-back-in-sheet")
        outside(); see("ما كتبته لم يُحفظ بعد"); yes("تجاهل ما كُتب"); gone("طريقة الدفع"); see("تسجيل دفعة")
        // والحفظ لا يسأل
        pay(); type("المبلغ", "10"); type("ملاحظات", "نقداً"); yes("حفظ الوصل"); see("حُفظ الوصل"); absent("ما كتبته لم يُحفظ بعد"); absent("طريقة الدفع")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnsentTest : FasterFlow() {
    @Test fun messagesWaitForTheirWriter() {
        login(); tap("المزيد"); tap("الدردشة"); tap("عام", true); await(hasContentDescription("إرسال")); r.onNode(hasSetTextAction()).performTextInput("نسيت أن أقول"); back(); see("عام"); tap("عام", true); await(hasContentDescription("إرسال")); r.onNode(hasSetTextAction()).assert(hasText("نسيت أن أقول")); shot("269-unsent")
        icon("إرسال"); r.waitUntil(15_000) { r.onAllNodes(hasSetTextAction() and hasText("نسيت أن أقول")).fetchSemanticsNodes().isEmpty() }; back(); see("عام"); tap("عام", true); await(hasContentDescription("إرسال")); r.onAllNodes(hasSetTextAction() and hasText("نسيت أن أقول")).assertCountEquals(0); drafts(0); see("نسيت أن أقول")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToChatTest : FasterFlow() {
    @Test fun straightToTheCustomersNumber() {
        login(); tap("المزيد"); find("العملاء"); open("شركة البيان"); tap("واتساب"); see("واتساب غير مثبّت على هذا الجهاز"); install("com.whatsapp")
        tap("واتساب"); chat().let { (n, t) -> assertEquals("905550000002", n); assertTrue(t, "شركة البيان" in t && t.none { it in '\u2066'..'\u2069' }) }; shot("270-customer"); back()
        // رقم بلا رمز دولة: يُختار مرة، ويُكتب كاملاً في سجل العميل دون بقية ما في الخانة
        server { val all = Customers(kv("pst_cust").getValue("pst_cust")); saveCustomer(all.all.getValue("c3").with("phone" to "0533 111 22 33 / 0212 555 44 33"), all) }
        open("معرض السلام"); r.waitUntil(40_000) { r.onAllNodesWithText("واتساب").fetchSemanticsNodes().isNotEmpty() }; tap("واتساب"); see("رقم واتساب معرض السلام"); see("+905331112233"); shot("271-country"); pick("الدولة", "${tr("سوريا")} ${ltr("+963")}"); see("+9635331112233"); pick("الدولة", "${tr("تركيا")} ${ltr("+90")}"); yes("حفظ وفتح المحادثة"); assertEquals("905331112233", chat().first)
        assertEquals("+905331112233 / 0212 555 44 33", ask { kv("pst_cust").getValue("pst_cust").getValue("c3").str("phone") }); see("0212 555 44 33"); tap("واتساب"); assertEquals("905331112233", chat().first); back(); back()
        // من بطاقة الحمولة، ومن حمولة في المستودع: الرسالة نفسها التي تُشارك
        tap("الشحنات"); open("SH-0002"); scrollTo("قطع غيار"); r.onAllNodesWithContentDescription("مراسلة شركة البيان على واتساب").onFirst().performScrollTo().performClick(); chat().let { (n, t) -> assertEquals("905550000002", n); assertTrue(t, "قطع غيار" in t && "ماجد" in t) }; shot("272-cargo"); back()
        tap("المستودع"); open("RY-01-001"); tap("واتساب"); chat().let { (n, t) -> assertEquals("905550000001", n); assertTrue(t, "RY-01-001" in t && "سجاد" in t && "300" !in t) }; shot("273-load"); back()
        // من لديه التطبيقان يختار
        install("com.whatsapp.w4b"); tap("المزيد"); find("العملاء"); open("شركة البيان"); tap("واتساب"); see("إرسال عبر"); yes("واتساب للأعمال"); assertEquals("com.whatsapp.w4b", sent().`package`)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToChatLimitedTest : FasterFlow() {
    @Test fun withoutPermissionTheNumberStaysOnThisPhone() {
        admin { val all = Customers(kv("pst_cust").getValue("pst_cust")); saveCustomer(all.all.getValue("c3").with("phone" to "0533 111 22 33"), all) }
        login("layla"); install("com.whatsapp"); tap("الشحنات"); open("SH-0002"); fun write() { clear(); scrollTo("أدوات منزلية"); r.onAllNodesWithContentDescription("مراسلة معرض السلام على واتساب").onFirst().performScrollTo().performClick() }
        write(); see("رقم واتساب معرض السلام"); see("يُحفظ على هذا الجوال فقط"); shot("274-this-phone"); yes("حفظ وفتح المحادثة"); assertEquals("905331112233", chat().first); r.onAllNodesWithText("رقم واتساب معرض السلام").assertCountEquals(0); write(); assertEquals("905331112233", chat().first)
        assertEquals("0533 111 22 33", admin { kv("pst_cust").getValue("pst_cust").getValue("c3").str("phone") })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NextStepTest : FasterFlow() {
    @Test fun resultThenItsPaper() {
        login(); tap("الشحنات"); open("SH-0002"); deliver("قطع غيار"); type("الطرود المسلَّمة الآن", "5"); yes("تسجيل التسليم"); tap("تسليم رغم ذلك")
        see("سُجّل التسليم"); see("استلم ماجد 5 طرود، والباقي 10"); see("إرسال وصل التسليم"); shot("280-delivered"); yes("طباعة"); see("وصل تسليم"); page(); shot("281-delivery-paper"); back(); see("الحمولات (2)"); absent("إرسال وصل التسليم")
        // تسليم الباقي مع قبض المبلغ: وصلان، ثم «تم» يعيد إلى الشحنة
        deliver("قطع غيار"); r.onAllNodes(isToggleable())[0].performScrollTo().performClick(); on("المبلغ"); keys("100"); yes("تسجيل التسليم"); tap("تسليم رغم ذلك"); see("استلم ماجد 10 طرود، ولم يبقَ شيء"); see("أُنشئ وصل الاستلام"); see("إرسال وصل الاستلام"); shot("282-delivered-paid"); yes("تم"); gone("إرسال وصل التسليم"); see("سُلّمت"); back()
        tap("المالية"); tap("PST-0001", true); see("تسجيل دفعة"); clear(); tap("تسجيل دفعة"); see("طريقة الدفع"); type("المبلغ", "850"); yes("حفظ الوصل"); see("حُفظ الوصل"); see("من مؤسسة الريان للتجارة"); see("إرسال الوصل"); shot("283-paid"); yes("تم"); gone("إرسال الوصل"); see("مدفوعة جزئياً")
    }
}
