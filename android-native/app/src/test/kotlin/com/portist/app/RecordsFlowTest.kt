package com.portist.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.portist.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** ما أُضيف من الموقع: مركز التكاليف، وربط الفواتير، ولوحة المراحل، ونماذج المستودع والعملاء والحمولات، والبحث والإصدار السريع */
@OptIn(ExperimentalTestApi::class)
abstract class RecordsFlow : Flow() {
    private val portist get() = (r.activity.application as PortistApp).portist
    /** نداء مباشر للخادم المحلي بجلسة المستخدم الداخل */
    protected suspend fun raw(a: String, vararg f: Pair<String, Any?>) = (r.activity.application as PortistApp).api.call(a, *f)
    /** يغيّر بيانات الخادم كأن موظفاً آخر غيّرها، ثم تُقرأ في التطبيق عند أول مزامنة */
    protected fun server(f: suspend Portist.() -> Unit) = runBlocking { portist.f() }
    protected fun <T> ask(f: suspend Portist.() -> T): T = runBlocking { portist.f() }
    protected suspend fun issue(code: String, rcv: String, ship: String, cons: String, cur: String = "$", t: Double = 700.0) = raw("save", "code" to code, "isNew" to true, "d" to doc("code" to code, "rcv" to rcv, "date" to today(), "t" to t, "cur" to cur, "st" to "sent", "pd" to 0, "ship" to ship, "cons" to cons, "cols" to defaultColumns(), "rows" to listOf(doc("name" to "شحن", "ship" to plain(t)))))
    protected fun page(t: String = "الصفحة 1 من") { await(hasContentDescription(t, substring = true)); Thread.sleep(900); r.waitForIdle() }
    protected fun open(t: String) { see(t); r.onAllNodes(hasText(t, true) and hasClickAction()).onFirst().performClick(); r.waitForIdle() }
    /** يختار من قائمة منسدلة حقلُها بهذا الاسم */
    protected fun pick(field: String, value: String) { val f = r.onAllNodes(hasText(field) and hasClickAction()).onLast(); try { f.performScrollTo() } catch (_: AssertionError) {}; f.performClick(); r.waitForIdle(); yes(value); r.waitForIdle() }
    protected fun absent(t: String) = r.onAllNodesWithText(t, true).assertCountEquals(0)
    /** ينتظر حتى يصير في الحقل هذا النص بلا زيادة */
    protected fun has(field: String, t: String) = r.waitUntil(15_000) { r.waitForIdle(); r.onAllNodes(hasText(field) and hasSetTextAction()).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.EditableText)?.text == tr(t) } }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CostCenterTest : RecordsFlow() {
    @Test fun profitsLedgerAndSuppliers() {
        login(); tap("المالية"); tap("التكاليف"); see("الربح المُحقَّق"); shot("130-costs"); type("رقم أو عميل أو بوليصة", "SH-0002"); see("من شحنة واحدة"); absent("SH-0004"); icon("مسح البحث"); pick("الترتيب", "الأعلى ربحاً"); shot("131-costs-order")
        icon("طباعة ملخص الأرباح"); page(); shot("132-paper-profits"); back()
        tap("سجل التكاليف"); see("غير مدفوعة"); see("مكتب الميناء"); see("النقل السريع"); shot("133-ledger"); icon("تصفية السجل"); see("كل البنود"); type("المورد", "مكتب الميناء"); shot("134-filter"); yes("عرض النتائج"); see("إزالة التصفية"); absent("النقل السريع"); shot("135-filtered")
        icon("طباعة سجل التكاليف"); page(); shot("136-paper-ledger"); back(); icon("خيارات السجل"); tap("مشاركة ملف CSV")
        sent().let { val s = r.activity.contentResolver.openInputStream(it.getParcelableExtra(android.content.Intent.EXTRA_STREAM)!!)!!.bufferedReader().readText(); assertTrue(s, "مكتب الميناء" in s && "النقل السريع" !in s) }; tap("إزالة التصفية"); see("النقل السريع")
        tap("الموردون"); see("مكتب الميناء"); shot("137-suppliers"); open("مكتب الميناء"); see("تسديد الكل"); see("كل الموردين"); shot("138-supplier"); tap("تسديد الكل"); see("تسديد كل المتبقي؟"); see("200"); yes("تسديد"); see("سُدّد بند واحد"); idle0(); absent("تسديد الكل"); shot("139-settled")
        // حذف الدفعة يعيد المتبقي
        r.onAllNodesWithContentDescription("حذف الدفعة").onFirst().performScrollTo().performClick(); see("حذف الدفعة؟"); yes("حذف"); see("تسديد الكل")
    }
    private fun idle0() { r.waitUntil(15_000) { r.onAllNodesWithText("تسديد الكل").fetchSemanticsNodes().isEmpty() } }

}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FreightLineTest : RecordsFlow() {
    @Test fun freightLineAndEquivalent() {
        login(); server { issue("PST-0090", "شركة البيان", "SH-0002", "k2", "€", 300.0) }
        tap("المالية"); tap("التكاليف"); see("الربح المُحقَّق"); scrollTo("SH-0002"); open("SH-0002"); see("بنود التكاليف"); see("صافي النقد حتى الآن"); shot("140-shipfin"); icon("طباعة تقرير الربحية"); page(); shot("141-paper-profit"); back()
        scrollTo("تحويلها إلى بند"); tap("تحويلها إلى بند", true); see("أجرة الشحن الدولي"); shot("142-freight-line"); assertEquals(listOf("2400"), ask { shipments().getValue("SH-0002").docs("costs").map { it.str("amt") } })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinksTest : RecordsFlow() {
    @Test fun reviewAndChange() {
        login(); server { issue("PST-0091", "معرض السلام", "SH-0003", ""); issue("PST-0092", "شركة البيان", "SH-0003", ""); issue("PST-0093", "شركة البيان", "", "") }
        tap("المالية"); icon0(); see("مراجعة ربط الفواتير بالحمولات"); shot("145-entry"); tap("مراجعة ربط الفواتير بالحمولات"); see("فاتورة واحدة بالاسم فقط"); see("تحتاج تحديد الحمولة"); shot("146-links")
        open("PST-0092"); see("ربط"); see("لا حمولة بهذا الاسم", true); type("رقم الشحنة", "SH-0002"); see("الحمولة"); shot("147-link"); yes("حفظ الربط"); see("حُفظ ربط"); idle(); tap("تثبيت الربط للكل"); see("ثُبّت ربط فاتورة واحدة"); see("لا شيء للمراجعة"); idle()
        assertEquals(listOf("SH-0003" to "k4", "SH-0002" to "k2"), ask { listOf("PST-0091", "PST-0092").map { invoice(it) }.map { it.str("ship") to it.str("cons") } }); back()
        // فاتورة صادرة بلا شحنة تُربط من قائمتها دون فك قفلها
        scrollTo("PST-0093"); open("PST-0093"); see("تسجيل دفعة"); icon("خيارات الفاتورة"); tap("ربط بشحنة"); type("رقم الشحنة", "SH-0004"); see("مصابيح"); shot("148-link-invoice"); yes("حفظ الربط"); gone("حفظ الربط"); see("SH-0004"); idle()
        assertEquals("SH-0004" to "k6", ask { invoice("PST-0093") }.let { it.str("ship") to it.str("cons") })
    }
    private fun icon0() { r.runOnUiThread { androidx.lifecycle.ViewModelProvider(r.activity)[AppModel::class.java].refreshNow() } }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardTest : RecordsFlow() {
    @Test fun boardMoveAndDates() {
        login(); tap("الشحنات"); see("SH-0003"); icon("عرض لوحة المراحل"); see("نقل إلى مرحلة أخرى"); shot("150-board"); r.onAllNodes(hasText("نقل إلى مرحلة أخرى")).onFirst().performClick(); see("نقل ${ltr("SH-0003")}"); shot("151-move"); yes("نقل"); see("أصبحت ${ltr("SH-0003")} «في الطريق»")
        assertEquals("tr", ask { shipments().getValue("SH-0003").str("st") }); icon("عرض القائمة"); open("SH-0003"); see("تواريخ المراحل"); shot("152-ship"); icon("طباعة تقرير التسليم"); page(); shot("154-paper-delivery"); back()
        tap("تواريخ المراحل"); see("لم تُسجَّل"); shot("153-dates")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WarehouseFormTest : RecordsFlow() {
    @Test fun receivePayLoadAndDelete() {
        login(); tap("المستودع"); see("RY-01-001"); see("المتبقي"); shot("155-warehouse"); icon("استلام حمولة"); see("سطر 1"); type("العميل المرسل", "محلات الفرات"); see("إضافته إلى العملاء"); type("العدد", "5"); type("اسم المستلم", "سالم"); type("هاتف المستلم", "+967711"); type("المدينة أو الدولة", "تعز")
        type("سعر البيع", "250"); r.onNodeWithText("مدفوع بالكامل").performScrollTo().performClick(); see("مدفوعة بالكامل"); shot("156-load"); yes("حفظ وتصوير البضاعة"); see("إضافة عميل"); see("كود العميل"); shot("157-new-customer"); yes("حفظ العميل"); see("أُضيف العميل"); gone("إضافة عميل"); yes("حفظ وتصوير البضاعة"); await(hasContentDescription("التقاط صورة")); back()
        val (w, c) = ask { kv("pst_wh", "pst_cust").let { k -> k.getValue("pst_wh").values.first { it.str("rcN") == "سالم" } to k.getValue("pst_cust").values.first { it.str("name") == "محلات الفرات" } } }
        assertEquals("${c.str("code")}-001", w.str("code")); assertEquals("250", w.str("pd")); assertEquals(listOf("سالم", "+967711", "تعز"), receiversOf(c).single().let { listOf(it.name, it.phone, it.city) })
        // المستلم المحفوظ يُقترح ويملأ الفارغ
        icon("استلام حمولة"); see("سطر 1"); type("العميل المرسل", "محلات الفرات"); type("العدد", "2"); gone("حُفظت الحمولة"); r.onAllNodes(hasText("اسم المستلم") and hasSetTextAction())[0].performScrollTo().performClick(); see("سالم"); shot("158-receiver"); open("سالم"); see("+967711"); yes("حفظ وتصوير البضاعة"); await(hasContentDescription("التقاط صورة")); back()
        val code = "${c.str("code")}-002"; scrollTo(code); open(code); see("تحميل في شحنة"); icon("خيارات الحمولة"); tap("حذف الحمولة"); see("نهائياً مع صورها"); yes("حذف"); see("حُذفت الحمولة"); assertFalse(ask { kv("pst_wh").getValue("pst_wh").values.any { it.str("code") == code } })
        // بعد التحميل تبقى المبالغ وحدها قابلة للتعديل
        scrollTo("RY-01-001"); open("RY-01-001"); tap("تحميل في شحنة"); see("اختر الشحنة"); top("SH-0003"); see("حُمّلت في"); tap("الكل", true); scrollTo("RY-01-001"); open("RY-01-001"); see("محمّلة في الشحنة"); see("حفظ المبالغ"); r.onAllNodes(hasText("وصف البضاعة") and hasSetTextAction()).assertCountEquals(0); shot("159-loaded")
        r.onNodeWithText("مدفوع بالكامل").performScrollTo().performClick(); yes("حفظ المبالغ"); see("حُفظت المبالغ"); assertEquals("300", ask { kv("pst_wh").getValue("pst_wh").getValue("w1").str("pd") })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StockTest : RecordsFlow() {
    @Test fun loadSeveralSavePhotoAndCopyLink() {
        FakeMedia.files.clear(); org.robolectric.Robolectric.buildContentProvider(FakeMedia::class.java).create("media")
        val jpg = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF009082.toInt()) }.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray(); val b64 = android.util.Base64.encodeToString(jpg, android.util.Base64.NO_WRAP)
        login(); server { val cus = Customers(kv("pst_cust").getValue("pst_cust")); repeat(2) { i -> val w = saveLoad(doc("cu" to "شركة البيان", "rcN" to "ماجد", "rcC" to "عدن", "goods" to "ستائر", "lines" to listOf(doc("n" to "${i + 4}", "u" to "كرتون", "l" to "50", "w" to "40", "h" to "30", "kg" to "25"))), cus, kv("pst_wh").getValue("pst_wh")); if (i == 0) addPhoto("WH", w.str("id"), "a.jpg", b64, b64) } }
        tap("الشحنات"); r.runOnUiThread { androidx.lifecycle.ViewModelProvider(r.activity)[AppModel::class.java].refreshNow() }; open("SH-0003"); see("نقل إلى"); icon("خيارات الشحنة"); shot("158a-ship-menu"); tap("نسخ رابط هذه الصفحة"); see("تم نسخ الرابط"); gone("تم نسخ الرابط")
        assertEquals(LocalServer.url.removeSuffix("/api") + "/#/shipments/SH-0003", (r.activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip!!.getItemAt(0).text)
        // حمولتان دفعة واحدة، وصورهما معهما
        scrollTo("إضافة من المستودع (3)"); tap("إضافة من المستودع (3)"); see("حمولات المستودع"); r.onNodeWithText("إضافة المحدد").assertIsNotEnabled(); r.onNode(hasText("BN-02-001", true) and isToggleable()).performClick(); r.onNode(hasText("BN-02-002", true) and isToggleable()).performClick(); see("إضافة المحدد (2)"); shot("158b-stock")
        yes("إضافة المحدد (2)"); see("أُضيفت حمولتان من المستودع"); idle(); val c = ask { cargoOf(shipments().getValue("SH-0003")).filter { it.str("wcode").startsWith("BN-") } }; assertEquals(listOf("BN-02-001" to "4", "BN-02-002" to "5"), c.map { it.str("wcode") to it.str("pk") }); scrollTo("إضافة من المستودع (1)"); shot("158c-loaded")
        assertEquals(listOf("SH-0003", "SH-0003"), ask { kv("pst_wh").getValue("pst_wh").values.filter { it.str("cu") == "شركة البيان" }.map { it.str("ship") } }); back()
        tap("المستودع"); tap("محمّلة", true); open("BN-02-001"); see("محمّلة في الشحنة"); tap("الصور"); await(hasContentDescription("صورة من", true)); r.onAllNodes(hasContentDescription("صورة من", true)).onFirst().performClick(); icon("حفظ على الجوال"); see("حُفظ الملف"); shot("158d-photo")
        FakeMedia.files.entries.single().let { (k, f) -> assertTrue(k, Regex("BN-02-001-20\\d\\d-\\d\\d-\\d\\d-\\w{4}\\.jpg").matches(k)); assertArrayEquals(jpg, f.readBytes()) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomersTest : RecordsFlow() {
    @Test fun balancesReceiversCodesAndRemoval() {
        login(); server { raw("kvput", "ops" to listOf(doc("k" to "pst_cust", "id" to "c9", "v" to doc("id" to "c9", "name" to "بلا كود", "phone" to "", "code" to "", "aliases" to emptyList<String>(), "ts" to 9)))) }
        tap("المزيد"); tap("العملاء", true); see("شركة البيان"); see("عليه"); see("لا ذمم"); shot("160-customers"); r.onRoot().performTouchInput { swipeDown() }; r.waitForIdle()
        icon("عميل جديد"); type("الاسم التجاري", "دار النخيل"); tap("إضافة مستلم"); type("الاسم", "أم خالد"); type("المدينة", "المكلا"); shot("161-receiver"); yes("اعتماد"); see("أم خالد"); shot("162-customer-form"); yes("حفظ العميل"); see("حُفظ العميل"); type("الاسم أو الكود أو الهاتف", "النخيل"); open("دار النخيل"); see("المستلمون المحفوظون"); see("أم خالد"); shot("163-customer")
        icon("خيارات العميل"); tap("حذف العميل"); see("يُحذف من الدليل نهائياً"); yes("حذف"); see("حُذف العميل"); icon("مسح البحث"); open("شركة البيان"); see("كشف حساب"); icon("خيارات العميل"); tap("حذف العميل"); yes("حذف"); see("لا يمكن حذف عميل له فواتير"); back()
        see("عميل واحد بلا كود"); tap("توليد أكواد تلقائية"); see("أُضيفت أكواد"); assertEquals("C-0001", ask { kv("pst_cust").getValue("pst_cust").getValue("c9").str("code") })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CargoFormTest : RecordsFlow() {
    @Test fun senderShareAndSimilarName() {
        login(); tap("الشحنات"); open("SH-0003"); see("نقل إلى"); scrollTo("إضافة حمولة"); tap("إضافة حمولة"); see("حمولة جديدة"); type("العميل", "شركة البيانات"); see("هل تقصد"); shot("165-near"); top("شركة البيان"); type("الطرود", "7"); type("م³", "2")
        find("المرسل وحصة الشحن"); see("عنوان المرسل"); see("+905550000002"); see("تُحسب من الحجم"); type("حصة الحمولة من أجرة الشحن", "500"); see("مكتوبة يدوياً"); type("فواتير مرتبطة", "PST-0777"); see("غير موجودة"); type("فواتير مرتبطة", "PST-0005"); absent("غير موجودة"); shot("166-cargo"); type("اسم المستلم", "ماجد"); yes("حفظ الحمولة"); see("حُفظت الحمولة")
        val c = ask { cargoOf(shipments().getValue("SH-0003")).first { it.str("cust") == "شركة البيان" } }; assertEquals(listOf("500", "PST-0005", "شركة البيان", "إسطنبول"), listOf("sm", "inv", "snN", "snA").map(c::str)); assertEquals("ماجد", ask { receiversOf(kv("pst_cust").getValue("pst_cust").getValue("c2")).single().name })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FindTest : RecordsFlow() {
    @Test fun searchTodoQuickAndVerify() {
        login(); shot("170-home"); icon("ما يحتاج إجراء"); see("فواتير متأخرة عن الاستحقاق"); see("متأخرة يومين"); shot("171-todo"); back(); icon("بحث في كل السجلات"); see("اكتب حرفين"); r.onNode(hasSetTextAction()).performTextInput("البيان"); see("الشحنات"); see("الفواتير"); see("العملاء"); shot("172-search"); open("PST-0005"); see("تسجيل دفعة"); back(); see("البيان"); back()
        icon("إنشاء جديد"); tap("فاتورة سريعة"); see("آخر ما صدر"); type("العميل", "شركة البيان"); type("الصنف أو الخدمة", "تغليف"); type("السعر", "40"); type("الكمية (1)", "3"); see("120.00"); shot("173-quick-invoice"); yes("إصدار الفاتورة"); see("صدرت الفاتورة"); see("تسجيل دفعة"); back()
        val code = ask { invoices().values.maxBy { it.long("ts") } }.also { assertEquals(120.0, it.num("t"), .001); assertEquals("sent", it.str("st")) }.str("code")
        icon("إنشاء جديد"); tap("وصل سريع"); type("استلمنا من", "شركة البيان"); type("المبلغ", "1000"); see("PST-0002"); shot("174-quick-receipt"); yes("إصدار الوصل"); see("حُفظ الوصل"); yes("تم"); see("موزّع على الفواتير"); back(); assertTrue(ask { invoice("PST-0002") }.num("pd") > 900)
        // رمز الورقة المطبوعة كما ترسمه الشاشة
        tap("المزيد"); find("التحقق من فاتورة مطبوعة"); see("صوّر رمز QR"); val d = ask { invoice(code) }; val b = PaperDraw(r.activity, invoicePaper(d, 0.0, Lang("ar")), Look("")).bitmap(0, 1800); tap("من صورة محفوظة"); choose(java.io.File.createTempFile("paper", ".png").apply { outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }); see("الفاتورة مطابقة"); shot("175-verify")
        tap("لصق نص الرمز"); type("نص الرمز", "PORTIST|$code|2020-01-01|9.00$|x"); yes("تحقق"); see("لا تطابق الفاتورة المحفوظة"); shot("176-verify-bad"); type("نص الرمز", "شيء آخر"); yes("تحقق"); see("ليس رمز فاتورة")
    }
}
