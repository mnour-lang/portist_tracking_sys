package com.portist.app

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.portist.core.*
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** مستندات الحمولات والشحنات كما يستعملها الموظف */
abstract class AttachFlow : FasterFlow() {
    /** ورقة مكتوبة أمام الكاميرا */
    protected fun paper(code: String = "PST-0001"): Bitmap = ask { invoice(code) }.let { PaperDraw(r.activity, invoicePaper(it, 0.0, Lang("ar")), Look("")).bitmap(0, 1800) }
    private fun jpg(b: Bitmap) = File.createTempFile("page", ".jpg").apply { outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
    protected fun pdf(name: String, pages: Int = 2) = File(kotlin.io.path.createTempDirectory("pick").toFile(), name).apply { val l = listOf("PST-0001", "PST-0002", "PST-0003").take(pages).map { jpg(paper(it)) }; outputStream().use { pdfPages(l, it) } }
    protected fun docs(ship: String, load: String = "") = ask { attachments(ship, load) }
    protected fun bytes(x: Attachment) = java.io.ByteArrayOutputStream().also { o -> ask { download(x, o) } }.toByteArray()
    protected fun ship(code: String) { tap("الشحنات"); scrollTo(code); open(code); see("الحمولات (") }
    /** سطر المستندات في بطاقة حمولة العميل */
    protected fun line(cust: String) { clear(); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(cust)); val m = hasText("المستندات", true) and hasClickAction(); val top = r.onAllNodesWithText(cust).fetchSemanticsNodes().maxOf { it.positionInRoot.y }; val y = r.onAllNodes(m).fetchSemanticsNodes().map { it.positionInRoot.y }
        r.onAllNodes(m)[y.indices.filter { y[it] > top }.minBy { y[it] }].performScrollTo().performClick(); see("للاستعمال الداخلي") }
    protected fun count(t: String) = r.onAllNodesWithText(t).fetchSemanticsNodes().size
    protected fun counts(t: String, n: Int) = try { r.waitUntil(25_000) { count(t) == n } } catch (e: ComposeTimeoutException) { shot("fail-count"); throw AssertionError("«$t» ظهر ${count(t)} مرة لا $n", e) }
    protected fun arrives(ship: String, n: Int, load: String = "") { val end = System.currentTimeMillis() + 25_000; while (docs(ship, load).items.size != n) { check(System.currentTimeMillis() < end) { "وصل ${docs(ship, load).items.size} من $n. القائمة: ${app.outbox.ready().map { it.title }} ${app.outbox.refused().map { it.note }}" }; r.waitForIdle(); Thread.sleep(100) } }
    protected fun name(i: Intent) = Uri.decode(i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!.toString()).substringAfterLast('/')
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachTest : AttachFlow() {
    @Test fun askShootPickViewAndShare() {
        FakeMedia.files.clear(); org.robolectric.Robolectric.buildContentProvider(FakeMedia::class.java).create("media")
        login(); ship("SH-0002"); absent("مستندات مطلوبة لم تُضف بعد"); scrollTo("شركة البيان"); shot("300-cargo"); line("شركة البيان"); see("لا مستندات بعد"); see("للاستعمال الداخلي"); shot("301-empty")
        // المطلوب
        tap("تحديد المطلوب"); see("ولا يمنع العمل"); r.onNodeWithText("حفظ").assertIsNotEnabled(); for (k in listOf("فاتورة البضاعة", "البيان الجمركي", "شهادة المنشأ")) r.onNode(hasText(k) and isToggleable()).performClick(); r.onNode(hasText("شهادة المنشأ") and isToggleable()).performClick(); shot("302-need"); yes("حفظ"); see("حُفظ المطلوب"); counts("مطلوب، لم يُضف بعد", 2); clear(); shot("303-lack")
        assertEquals(listOf(AttachKind.GOODS, AttachKind.CUSTOMS), docs("SH-0002").lack("k2"))
        // من سطر الناقص: نوعه مختار، وصفحتان بالكاميرا في ملف واحد
        tap("البيان الجمركي", true); see("تصوير الورقة"); r.onNode(hasText("البيان الجمركي") and hasClickAction()).assertIsSelected(); yes("حفظ المستند"); see("أضف ملف المستند أو صوره أولاً"); clear(); find("تصوير الورقة"); see("صوّر كل صفحة وحدها"); FakeLens.next = paper(); icon("التقاط صورة"); FakeLens.next = paper("PST-0002"); icon("التقاط صورة"); shot("304-shoot"); tap("تم (2)")
        await(hasContentDescription("الصفحة 2")); see("تصوير صفحة أخرى"); type("رقم المستند (اختياري)", "GB-2025-118"); shot("305-pages"); back(); see("المستند لم يُحفظ بعد"); yes("متابعة الكتابة"); yes("حفظ المستند"); see("GB-2025-118"); arrives("SH-0002", 1); counts("مطلوب، لم يُضف بعد", 1); see("سامر"); shot("306-one"); assertTrue(File(app.cacheDir, "attachnew").walk().none { it.isFile })
        val x = docs("SH-0002").items.single(); assertEquals(listOf("k2", "البيان الجمركي", "GB-2025-118", Attachment.PDF), listOf(x.cid, x.label, x.no, x.mime)); val f = File.createTempFile("got", ".pdf").apply { writeBytes(bytes(x)) }; assertTrue("${f.length()}", f.length() in 100_000..3_000_000); FakePdf.open(f).use { assertEquals(2, it.pages) }
        // العرض: صفحتان بالسحب، ثم المشاركة والحفظ باسم يدل على صاحبه
        tap("GB-2025-118", true); see("1 من 2"); await(hasContentDescription("الصفحة 1 من 2")); Thread.sleep(500); shot("307-view")
        // اللمستان تكبّران ما تحت الإصبع لا وسط الورقة، ولمستان بعدهما تعيدان حجمها
        val leaf = hasContentDescription("الصفحة 1 من 2"); val at = { r.onNode(leaf).fetchSemanticsNode().positionInRoot }; val o = at(); val size = r.onNode(leaf).fetchSemanticsNode().size
        r.onNode(leaf).performTouchInput { doubleClick(androidx.compose.ui.geometry.Offset(size.width * .2f, size.height * .3f)) }; r.waitForIdle(); at().let { assertEquals(o.x - size.width * .3f, it.x, 2f); assertEquals(o.y - size.height * .45f, it.y, 2f) }; r.onNode(leaf).performTouchInput { doubleClick(center) }; r.waitForIdle(); assertEquals(o, at())
        r.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and hasAnyDescendant(hasContentDescription("الصفحة 1 من 2"))).performTouchInput { if (Said.lang.isEmpty()) swipeRight() else swipeLeft() }; see("2 من 2"); await(hasContentDescription("الصفحة 2 من 2"))
        icon("مشاركة"); sent().let { assertEquals(Intent.ACTION_SEND, it.action); assertEquals(Attachment.PDF, it.type); assertEquals("شركة البيان - ${tr("البيان الجمركي")} - GB-2025-118.pdf", name(it)) }; icon("حفظ على الجوال"); see("في التنزيلات"); assertArrayEquals(f.readBytes(), FakeMedia.files.getValue("شركة البيان - ${tr("البيان الجمركي")} - GB-2025-118.pdf").readBytes())
        clear(); icon("خيارات المستند"); shot("308-menu"); tap("فتح في تطبيق آخر"); sent().let { assertEquals(Intent.ACTION_VIEW, it.action); assertEquals(Attachment.PDF, it.type); assertTrue(it.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) }
        // تعديل البيانات والملف كما هو
        icon("خيارات المستند"); tap("تعديل البيانات"); see("تعديل بيانات المستند"); absent("تصوير الورقة"); tap("مستند آخر"); type("اسم المستند", "تصريح عبور"); type("رقم المستند (اختياري)", "T-9"); shot("309-edit"); yes("حفظ"); see("حُفظت بيانات المستند"); see("تصريح عبور"); see("2 من 2"); shot("310-edited"); clear(); icon("إغلاق"); counts("مطلوب، لم يُضف بعد", 2); assertArrayEquals(f.readBytes(), bytes(docs("SH-0002").items.single()))
        // ملف PDF من الجوال، ثم صورة واحدة تُرسل كما هي
        tap("فاتورة البضاعة", true); see("ملف PDF أو صور"); find("ملف PDF أو صور"); choose(pdf("Fatura 2025-77.pdf")); see("Fatura 2025-77.pdf"); shot("311-file"); yes("حفظ المستند"); arrives("SH-0002", 2); counts("مطلوب، لم يُضف بعد", 1); back(); see("المستندات (2)"); see("ينقص: ${kindsText(listOf(AttachKind.CUSTOMS))}"); shot("312-card")
        line("معرض السلام"); see("لا مستندات بعد"); tap("إضافة مستند"); see("نوع المستند"); find("ملف PDF أو صور"); choose(File.createTempFile("photo", ".png").apply { outputStream().use { o -> paper().compress(Bitmap.CompressFormat.PNG, 100, o) } }); await(hasContentDescription("الصفحة 1")); yes("حفظ المستند"); see("اختر نوع المستند"); clear(); r.onNode(hasText("قائمة التعبئة") and hasClickAction()).performScrollTo().performClick(); yes("حفظ المستند"); arrives("SH-0002", 3)
        assertEquals("image/jpeg", docs("SH-0002").of("k3").single().mime); tap("قائمة التعبئة", true); await(hasContentDescription("الصفحة 1 من 1")); absent("1 من 1"); Thread.sleep(300); shot("313-image")
        // الحذف
        icon("خيارات المستند"); tap("حذف المستند"); see("يُحذف نهائياً من الخادم"); yes("حذف"); see("حُذف المستند"); see("لا مستندات بعد"); assertTrue(docs("SH-0002").of("k3").isEmpty()); back(); back()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachShipTest : AttachFlow() {
    @Test fun wholeShipmentAndWhatIsMissing() {
        login(); ship("SH-0003"); tap("المستندات"); see("مستندات الشحنة"); see("الشحنة كاملة"); see("معرض السلام"); shot("320-ship-empty")
        // مطلوب من الشحنة ومن حمولتها، وينبّه عند النقل ولا يمنعه
        r.onAllNodes(hasText("تحديد المطلوب")).onFirst().performClick(); r.onNode(hasText("بوليصة الشحن") and isToggleable()).performClick(); yes("حفظ"); see("حُفظ المطلوب"); clear(); r.onAllNodes(hasText("تحديد المطلوب")).onLast().performClick(); r.onNode(hasText("فاتورة البضاعة") and isToggleable()).performClick(); r.onNode(hasText("قائمة التعبئة") and isToggleable()).performClick(); yes("حفظ"); counts("مطلوب، لم يُضف بعد", 3); clear(); shot("321-ship-lack"); back()
        see("مستندات مطلوبة لم تُضف بعد"); scrollTo("ينقص"); shot("322-ship"); scrollTo("نقل إلى «في الطريق»"); yes("نقل إلى «في الطريق»"); see("تاريخ المرحلة"); r.onAllNodesWithText("مستندات مطلوبة لم تُضف بعد").onLast().assertIsDisplayed(); shot("323-move"); yes("نقل"); see("أصبحت"); assertEquals("tr", ask { shipments().getValue("SH-0003").str("st") }); clear(); back()
        // «ما يحتاج إجراء» يفتح مكانها مباشرة
        tap("اليوم"); icon("ما يحتاج إجراء"); see("مستندات مطلوبة لم تُضف بعد"); shot("324-todo"); scrollTo("الشحنة كاملة"); open("الشحنة كاملة"); see("مستندات الشحنة"); tap("بوليصة الشحن", true); see("تصوير الورقة"); find("تصوير الورقة"); FakeLens.next = paper(); icon("التقاط صورة"); tap("تم (1)"); await(hasContentDescription("الصفحة 1")); yes("حفظ المستند"); arrives("SH-0003", 1); counts("مطلوب، لم يُضف بعد", 2); shot("325-bill"); assertEquals("", docs("SH-0003").items.single().cid)
        tap("بوليصة الشحن", true); await(hasContentDescription("الصفحة 1 من 1")); icon("مشاركة"); assertEquals("SH-0003 - ${tr("بوليصة الشحن")}.jpg", name(sent())); back(); back(); see("ما يحتاج إجراء"); r.waitUntil(20_000) { count("الشحنة كاملة") == 0 }; back()
        // حذف الحمولة يذكر مستنداتها، وما أضافه موظف آخر يظهر هنا
        admin { val sh = shipments().getValue("SH-0003"); val h = holderOf(sh, cargoOf(sh)[0]); val f = pdf("x.pdf", 1); perform(FieldOp.paper(user()!!, h, AttachKind.GOODS, "", "INV-5", "2025-04-02", "x.pdf", Attachment.PDF), { f }) }
        ship("SH-0003"); see("المستندات (2)"); scrollTo("ينقص: ${kindsText(listOf(AttachKind.PACKING))}"); icon("خيارات الحمولة"); tap("حذف الحمولة"); see("ومعها مستنداتها"); shot("326-remove"); yes("حذف"); see("حُذفت الحمولة"); assertEquals(listOf("بوليصة الشحن"), docs("SH-0003").items.map { it.label })
    }
    private fun Portist.user() = app.sessions.current?.user
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachRightsTest : AttachFlow() {
    /** موظف المستودع يرى مستندات حمولاته وحدها، والمحاسب يرى ولا يضيف، ومن يسلّم فقط لا يرى شيئاً */
    @Test fun eachSeesWhatIsHis() {
        admin { val sh = loadIntoShipment(kv("pst_wh").getValue("pst_wh").getValue("w1"), shipments().getValue("SH-0003")); val me = app.sessions.current?.user ?: User("u1", "سامر", "demo", true, "", emptySet()); val f = File.createTempFile("paper", ".pdf").apply { writeText("%PDF-1.4\n" + "x".repeat(300)) }
            cargoOf(sh).forEach { c -> perform(FieldOp.paper(me, holderOf(sh, c), AttachKind.GOODS, "", "INV-" + c.str("id"), "", "p.pdf", Attachment.PDF), { f }) }
            for ((n, p) in listOf("keeper" to listOf("wh"), "money" to listOf("inv", "bal"), "rider" to listOf("deliver"))) saveUser(doc("name" to n, "user" to n, "perms" to p, "admin" to false), "test1234", UserRules(users(), User("u1", "سامر", "demo", true, "", emptySet()))) }
        fun out() { tap("المزيد"); find("تسجيل الخروج"); yes("خروج") }
        login("keeper"); ship("SH-0003"); r.waitUntil(20_000) { r.onAllNodesWithText("المستندات", true).fetchSemanticsNodes().size == 1 }; absent("مستندات الشحنة"); scrollTo("المستندات (1)"); shot("330-keeper"); tap("المستندات (1)"); see("إضافة مستند"); see("INV-"); shot("331-keeper-docs"); back(); back(); out()
        login("money"); ship("SH-0003"); see("المستندات (2)"); tap("المستندات (2)"); counts("فاتورة البضاعة", 2); absent("إضافة مستند"); absent("تحديد المطلوب"); shot("332-money"); r.onAllNodesWithText("فاتورة البضاعة").onFirst().performClick(); see("لا يمكن عرض هذا الملف هنا"); shot("333-broken"); icon("خيارات المستند"); see("فتح في تطبيق آخر"); absent("حذف المستند"); absent("تعديل البيانات"); back(); back(); back(); back(); out()
        login("rider", "التسليم"); ship("SH-0003"); Thread.sleep(700); r.waitForIdle(); absent("المستندات"); r.onAllNodesWithText("الصور").onFirst().performScrollTo().performClick(); see("التقاط صور"); r.onAllNodesWithContentDescription("المستندات").assertCountEquals(0)
    }
}

/** دون شبكة: حمولة جديدة ومستندها قبل أن يعرفهما الخادم، ثم يصلان معاً */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class AttachOfflineTest : AttachFlow() {
    private fun <T> office(f: suspend Portist.() -> T): T = runBlocking { Portist(Api(LocalServer.url) { app.sessions.current!!.token }) { app.sessions.current!!.user }.f() }
    @After fun mend() = Wire.mend()
    @Test fun loadAndItsPapers() {
        login(); FakeLens.next = paper(); tap("المستودع"); see("RY-01-001"); Wire.cut(); icon("استلام حمولة"); see("سطر 1"); type("العميل المرسل", "شركة البيان"); type("العدد", "4"); type("اسم المستلم", "يوسف"); yes("حفظ وتصوير البضاعة"); see("صور شركة البيان"); icon("التقاط صورة"); tap("تم (1)"); see("لم تُرسل بعد"); clear(); shot("340-photos")
        icon("المستندات"); see("لا مستندات بعد"); absent("تحديد المطلوب"); tap("إضافة مستند"); see("نوع المستند"); tap("فاتورة البضاعة"); find("تصوير الورقة"); icon("التقاط صورة"); tap("تم (1)"); await(hasContentDescription("الصفحة 1")); yes("حفظ المستند"); see("بانتظار الشبكة"); clear(); shot("341-waiting")
        // يُعرض من الجوال نفسه قبل أن يصل
        tap("فاتورة البضاعة", true); await(hasContentDescription("الصفحة 1 من 1")); Thread.sleep(300); shot("342-local"); icon("إغلاق"); back(); back(); see("يُولَّد كودها عند الإرسال"); tap("المستندات"); see("بانتظار الشبكة"); back(); open("3 عمليات بانتظار الإرسال"); see("فاتورة البضاعة، شركة البيان"); shot("343-queue")
        // ثانٍ حُذف قبل أن يُرسل
        back(); tap("المستندات"); tap("إضافة مستند"); tap("مستند آخر"); type("اسم المستند", "كشف أوزان"); find("تصوير الورقة"); icon("التقاط صورة"); tap("تم (1)"); await(hasContentDescription("الصفحة 1")); yes("حفظ المستند"); gone("نوع المستند"); tap("كشف أوزان", true); icon("خيارات المستند"); absent("تعديل البيانات"); tap("حذف المستند"); see("لن يُرسل إن حذفته"); yes("حذف"); see("إضافة مستند"); gone("كشف أوزان"); assertEquals(3, app.outbox.ready().size)
        Wire.mend(); r.runOnUiThread { androidx.lifecycle.ViewModelProvider(r.activity)[AppModel::class.java].act { app.outbox.flush() } }; r.waitUntil(30_000) { app.outbox.ready().isEmpty() }; assertTrue(app.outbox.refused().isEmpty())
        val w = office { kv("pst_wh").getValue("pst_wh") }.values.single { it.str("rcN") == "يوسف" }; assertEquals(listOf("فاتورة البضاعة"), office { attachments("WH", w.str("id")) }.items.map { it.label }); see("سامر"); gone("بانتظار الشبكة"); see("تحديد المطلوب"); shot("344-arrived"); assertFalse(File(app.filesDir, "outbox").list()!!.any { it.endsWith(".file") })
        // حفظ من لوحة سفلية انقطعت أثناءه الشبكة: السبب في اللوحة نفسها لا في الصفحة المختفية وراءها، وما اختير يبقى
        tap("تحديد المطلوب"); see("ولا يمنع العمل"); r.onNode(hasText("شهادة المنشأ") and isToggleable()).performClick(); Wire.cut(); yes("حفظ"); await(hasText("لا يوجد اتصال بالخادم", true) and hasAnyAncestor(hasAnyDescendant(hasText("ولا يمنع العمل", true)))); shot("346-refused"); r.onNode(hasText("شهادة المنشأ") and isToggleable()).assertIsOn()
        Wire.mend(); clear(); yes("حفظ"); see("حُفظ المطلوب"); assertEquals(listOf(AttachKind.ORIGIN), office { attachments("WH", w.str("id")) }.need[w.str("id")]); clear()
        // نُسخ إلى الجوال عند فتحه، فيُعرض بعدها دون شبكة
        tap("فاتورة البضاعة", true); await(hasContentDescription("الصفحة 1 من 1")); icon("إغلاق"); Wire.cut(); tap("فاتورة البضاعة", true); await(hasContentDescription("الصفحة 1 من 1")); icon("إغلاق"); back(); see(w.str("code"))
        // قائمة لم تُفتح من قبل تحتاج الشبكة، وتقول ذلك
        open("RY-01-001"); see("المستندات"); r.onNode(hasText("المستندات") and hasClickAction()).performScrollTo().performClick(); see("تعذر جلب المستندات"); see("إضافة مستند"); shot("345-offline"); Wire.mend()
    }
}

/** ملف كبير يُرفع، وتسليم يُسجَّل في أثنائه: التسليم يسبق بقية الملف. وحذفه أثناء رفعه يوقفه */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachBigTest : AttachFlow() {
    @Test fun bigFileMakesWay() {
        login(); val me = app.sessions.current!!.user; val sh = ask { shipments().getValue("SH-0002") }; val h = holderOf(sh, cargoOf(sh)[0]); fun big() = File(app.cacheDir, "big").apply { writeBytes("%PDF-1.4\n".toByteArray() + ByteArray(14_900_000)) }
        runBlocking { val op = FieldOp.paper(me, h, AttachKind.GOODS, "", "BIG", "", "big.pdf", Attachment.PDF); app.outbox.add(op, file = big()); assertFalse(File(app.cacheDir, "big").exists())
            val d = withTimeout(60_000) { app.outbox.submit(FieldOp.deliver(me, "SH-0002", cargoOf(sh)[1], DeliveryInput(1.0, today(), "هدى", "", ""), "")) }; assertNotNull("سُلّمت دون انتظار الملف كله", d); assertTrue("ما زال يُرفع", app.outbox.ready().any { it.id == op.id }); withTimeout(90_000) { while (app.outbox.ready().isNotEmpty()) delay(100) } }
        assertEquals(14_900_009L, docs("SH-0002").items.single().size); val log = ask { activity() }.map { it.str("a") }; assertTrue("$log", log.indexOf("إضافة مستند") < log.indexOfFirst { "تسليم" in it })
        runBlocking { val op = FieldOp.paper(me, h, AttachKind.PACKING, "", "", "", "big.pdf", Attachment.PDF); app.outbox.add(op, file = big()); val end = System.currentTimeMillis() + 20_000; while (app.outbox.ready().firstOrNull()?.tries != 1 && System.currentTimeMillis() < end) delay(20); app.outbox.discard(op.id); assertTrue(app.outbox.ready().isEmpty()); delay(1500) }; assertEquals(1, docs("SH-0002").items.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachEdgeTest : AttachFlow() {
    private fun file(n: String, b: ByteArray) = File(kotlin.io.path.createTempDirectory("pick").toFile(), n).apply { writeBytes(b) }
    private fun plain(w: Int, h: Int, c: Int) = file("$w.jpg", java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray())
    private fun pick(vararg f: File, on: String = "ملف PDF أو صور") { clear(); r.onAllNodes(hasText(on) and hasClickAction()).onFirst().performScrollTo().performClick(); choose(*f) }
    private fun pages(n: Int) { r.waitUntil(25_000) { r.onAllNodesWithContentDescription("جارٍ التجهيز…").fetchSemanticsNodes().isEmpty() && (1..n + 1).map { r.onAllNodesWithContentDescription("الصفحة $it").fetchSemanticsNodes().size } == List(n) { 1 } + 0 } }
    /** اتجاه كل صفحة ولون وسطها */
    private fun looks(b: ByteArray) = FakePdf.open(file("got.pdf", b)).use { k -> (0 until k.pages).map { k.page(it).let { p -> (p.width > p.height) to (listOf(16, 8, 0).map { s -> (p.getPixel(p.width / 2, p.height / 2) shr s and 255) > 128 }) } } }
    @Test fun wrongFilesOrderAndTurning() {
        login(); ship("SH-0003"); line("معرض السلام"); tap("إضافة مستند"); see("نوع المستند"); tap("شهادة المنشأ")
        // ما لا يصلح يُذكر سببه، ولا يُضاف منه شيء
        pick(file("notes.txt", "نص".toByteArray())); see("ملف غير مدعوم"); pick(file("fake.pdf", "ليس PDF".toByteArray())); see("ملف غير مدعوم"); pick(file("big.pdf", "%PDF-1.4\n".toByteArray() + ByteArray(15_000_000))); see("الملف أكبر من 15 ميغابايت"); shot("350-too-big")
        pick(pdf("a.pdf", 1), pdf("b.pdf", 1)); see("اختر ملف PDF واحداً"); pick(file("broken.jpg", ByteArray(50) { 7 })); see("تعذر قراءة الصورة"); clear(); yes("حفظ المستند"); see("أضف ملف المستند أو صوره أولاً")
        // ملف يُزال، ثم ثلاث صور معاً، ويُدار الجوال أثناء تجهيزها
        pick(pdf("one.pdf", 1)); see("one.pdf"); clear(); icon("إزالة الملف"); absent("one.pdf"); type("رقم المستند (اختياري)", "CO-7"); val red = 0xFFD03030.toInt(); val green = 0xFF30C040.toInt(); val blue = 0xFF3040D0.toInt()
        pick(plain(900, 1200, red), plain(1200, 900, green), plain(800, 1100, blue)); r.activityRule.scenario.recreate(); pages(3); see("CO-7"); r.onNode(hasText("شهادة المنشأ") and hasClickAction()).assertIsSelected(); pick(plain(1100, 800, blue), on = "إضافة صور أخرى"); pages(4); icon("الصفحة 3"); see("حذف الصفحة 3؟"); shot("351-drop"); yes("حذف"); pages(3); shot("352-three")
        yes("حفظ المستند"); arrives("SH-0003", 1); assertEquals(listOf(false to listOf(true, false, false), true to listOf(false, true, false), true to listOf(false, false, true)), looks(bytes(docs("SH-0003").items.single())))
        // تدوير الجوال أثناء القراءة لا يعيد إلى الصفحة الأولى
        tap("شهادة المنشأ", true); see("1 من 3"); await(hasContentDescription("الصفحة 1 من 3")); r.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and hasAnyDescendant(hasContentDescription("الصفحة 1 من 3"))).performTouchInput { if (Said.lang.isEmpty()) swipeRight() else swipeLeft() }; see("2 من 3"); r.activityRule.scenario.recreate(); await(hasContentDescription("الصفحة 2 من 3")); see("2 من 3"); icon("إغلاق")
        // تجاهل ما اختير لا يترك له أثراً، ومستند «آخر» بلا اسم مقبول
        tap("إضافة مستند"); pick(plain(300, 400, red)); pages(1); back(); see("المستند لم يُحفظ بعد"); yes("تجاهل ما كُتب"); see("إضافة مستند"); assertEquals(1, docs("SH-0003").items.size); tap("إضافة مستند"); see("ملف PDF أو صور"); r.waitUntil(10_000) { File(r.activity.cacheDir, "attachnew").list()!!.size == 1 }
        tap("مستند آخر"); pick(plain(300, 400, red)); pages(1); yes("حفظ المستند"); arrives("SH-0003", 2); see("مستند آخر"); assertTrue(app.outbox.refused().isEmpty())
    }
}

/** مستند حمولة المستودع يذهب معها إلى الشحنة ويعود معها، والمطلوب منها يظهر في قائمة المستودع */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachLoadTest : AttachFlow() {
    @Test fun followsTheLoad() {
        fun page(n: String) { r.onAllNodes(hasText(n) and hasClickAction()).onFirst().performScrollTo().performClick(); see("للاستعمال الداخلي") }
        login(); tap("المستودع"); open("RY-01-001"); see("تحميل في شحنة"); shot("355-load"); page("المستندات"); tap("تحديد المطلوب"); r.onNode(hasText("قائمة التعبئة") and isToggleable()).performClick(); r.onNode(hasText("فاتورة البضاعة") and isToggleable()).performClick(); yes("حفظ"); counts("مطلوب، لم يُضف بعد", 2); clear()
        tap("قائمة التعبئة", true); find("ملف PDF أو صور"); choose(pdf("packing.pdf")); see("packing.pdf"); yes("حفظ المستند"); arrives("WH", 1, "w1"); counts("مطلوب، لم يُضف بعد", 1); back(); see("المستندات (1)"); see("ينقص: ${kindsText(listOf(AttachKind.GOODS))}"); shot("356-load-lack"); back(); see("ينقص: ${kindsText(listOf(AttachKind.GOODS))}"); shot("357-list")
        // إلى الشحنة
        open("RY-01-001"); tap("تحميل في شحنة"); see("اختر الشحنة"); top("SH-0003"); see("حُمّلت في"); ship("SH-0003"); see("مستندات مطلوبة لم تُضف بعد"); line("مؤسسة الريان للتجارة"); counts("قائمة التعبئة", 1); counts("مطلوب، لم يُضف بعد", 1); assertEquals(1, docs("SH-0003").items.size)
        tap("قائمة التعبئة", true); see("1 من 2"); icon("خيارات المستند"); tap("تعديل البيانات"); type("رقم المستند (اختياري)", "PL-3"); yes("حفظ"); see("PL-3"); clear(); icon("إغلاق"); back()
        // ويعود معها إلى المستودع
        r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("مؤسسة الريان للتجارة")); val at = r.onAllNodesWithText("مؤسسة الريان للتجارة").fetchSemanticsNodes().maxOf { it.positionInRoot.y }; r.onAllNodesWithContentDescription("خيارات الحمولة").let { l -> l[l.fetchSemanticsNodes().map { it.positionInRoot.y }.withIndex().minBy { kotlin.math.abs(it.value - at) }.index] }.performClick(); tap("حذف الحمولة"); see("مع صورها ومستنداتها"); shot("358-back"); yes("حذف"); see("حُذفت الحمولة"); absent("مستندات مطلوبة لم تُضف بعد"); assertTrue(docs("SH-0003").items.isEmpty()); idle(); back()
        tap("المستودع"); scrollTo("RY-01-001"); open("RY-01-001"); see("المستندات (1)"); page("المستندات (1)"); see("PL-3")
        // حذف الحمولة يحذف مستنداتها
        back(); icon("خيارات الحمولة"); tap("حذف الحمولة"); see("نهائياً مع صورها ومستنداتها"); yes("حذف"); arrives("WH", 0, "w1"); gone("RY-01-001")
    }
}
