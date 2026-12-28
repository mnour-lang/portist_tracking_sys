package com.portist.core

import kotlinx.serialization.json.jsonPrimitive
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.test.*

/** مستندات الحمولات والشحنات على الخادم نفسه: الرفع على أجزاء، والصلاحيات، والبقاء مع حمولة المستودع أينما ذهبت */
class AttachmentTest : WithServer() {
    private val me get() = ses!!.user
    private fun pdf(size: Int = 400) = File.createTempFile("paper", ".pdf").apply { deleteOnExit(); writeBytes("%PDF-1.4\n".toByteArray() + ByteArray(size - 9) { (it * 31 % 251).toByte() }) }
    private suspend fun add(h: Holder, k: AttachKind, f: File = pdf(), no: String = "", date: String = "", title: String = "", mime: String = Attachment.PDF) = p.perform(FieldOp.paper(me, h, k, title, no, date, "scan.pdf", mime), { f }).paper!!
    private suspend fun customers() = Customers(p.kv("pst_cust").getValue("pst_cust"))
    private suspend fun load(goods: String) = p.saveLoad(doc("cu" to "عميل المستندات", "rcN" to "سالم", "goods" to goods, "lines" to listOf(doc("n" to "3"))), customers(), p.kv("pst_wh").getValue("pst_wh"))
    private suspend fun client() { if (customers().find("عميل المستندات") == null) p.saveCustomer(doc("name" to "عميل المستندات", "code" to "DOC", "phone" to "1"), customers()) }
    private suspend fun ship(vararg cust: String): Doc { var s = p.createShipment(doc("cur" to "$", "bl" to "BL-9")); cust.forEach { s = p.saveCargo(s, doc("id" to newId("c"), "cust" to it, "pk" to "5", "dl" to emptyList<Doc>())) }; return s }
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private fun List<Attachment>.names() = map { it.label }

    @Test fun `add, read, edit and delete`() = boss {
        val sh = ship("النور", "الأمل"); val code = sh.str("code"); val (a, b) = cargoOf(sh).map { holderOf(sh, it) }; val whole = holderOf(sh)
        assertTrue(p.attachments(code).items.isEmpty()); val f = pdf(); val x = add(a, AttachKind.GOODS, f, " INV-7 ", "2025-03-01"); add(whole, AttachKind.LADING); add(b, AttachKind.OTHER, title = " كتاب التعهد ")
        val all = p.attachments(code); assertEquals(listOf("فاتورة البضاعة"), all.of(a.cid).names()); assertEquals(listOf("بوليصة الشحن"), all.of("").names()); assertEquals(listOf("كتاب التعهد"), all.of(b.cid).names())
        val got = all.of(a.cid).single(); assertEquals(listOf(x.id, "INV-7", "2025-03-01", "boss", Attachment.PDF), listOf(got.id, got.no, got.date, got.by, got.mime)); assertEquals(f.length(), got.size); assertTrue(got.pdf && got.ts > 0 && got.ext == ".pdf")
        val out = ByteArrayOutputStream(); p.download(got, out); assertContentEquals(f.readBytes(), out.toByteArray())
        // تعديل البيانات لا يمس الملف
        val n = p.saveAttachment(got, AttachKind.CUSTOMS, "يُهمل", "D-1", "", a.ref); assertEquals(listOf("البيان الجمركي", "D-1", "", ""), listOf(n.label, n.no, n.date, n.title)); assertEquals(listOf("البيان الجمركي"), p.attachments(code).of(a.cid).names()); out.reset(); p.download(n, out); assertContentEquals(f.readBytes(), out.toByteArray())
        p.deleteAttachment(n, a.ref); assertTrue(p.attachments(code).of(a.cid).isEmpty()); fails("المستند غير موجود") { p.download(n, ByteArrayOutputStream()) }
        val log = p.activity().map { it.str("a") to it.str("r") }; assertTrue(log.any { it.first == "إضافة مستند" && it.second.startsWith("$code · النور · فاتورة البضاعة INV-7") }, "$log"); assertTrue(log.any { it.first == "تعديل مستند" }); assertTrue(log.any { it.first == "حذف مستند" && "البيان الجمركي D-1" in it.second }); assertTrue(log.any { it.second.startsWith("$code · الأمل · كتاب التعهد") })
        // ملف ليس مستنداً، وحمولة حُذفت أثناء انقطاع الشبكة
        fails("ملف غير مدعوم") { add(b, AttachKind.PACKING, File.createTempFile("text", ".pdf").apply { deleteOnExit(); writeText("نص عادي لا مستند") }) }; fails("الحمولة غير موجودة") { add(Holder(code, "gone", "", "س"), AttachKind.PACKING) }
        fails("غير موجود على هذا الجوال") { p.perform(FieldOp.paper(me, b, AttachKind.PACKING, "", "", "", "", Attachment.PDF)) }
    }

    @Test fun `a large file goes and comes back in parts, and continues where it stopped`() = boss {
        val sh = ship("النور"); val h = holderOf(sh, cargoOf(sh)[0]); val f = pdf(7_300_000); var steps = mutableListOf<Int>(); val op = FieldOp.paper(me, h, AttachKind.GOODS, "", "", "", "big.pdf", Attachment.PDF)
        val x = p.perform(op, { f }, { steps += it }).paper!!; assertEquals(listOf(1, 2), steps); assertEquals(3, x.parts); assertEquals(f.length(), x.size); val out = ByteArrayOutputStream(); val seen = mutableListOf<Int>(); p.download(x, out) { seen += it }; assertEquals(listOf(1, 2, 3), seen); assertContentEquals(f.readBytes(), out.toByteArray())
        // وصل كله وضاع الرد الأخير: لا يُرفع من جديد ولا يتكرر
        steps = mutableListOf(); assertEquals(x.id, p.perform(op.copy(tries = 1, args = op.args.with("sent" to 2)), { f }, { steps += it }).paper!!.id); assertTrue(steps.isEmpty()); assertEquals(1, p.attachments(h.ship).items.size)
        // انقطع بعد جزأين، ثم تابع من الثالث
        val o2 = FieldOp.paper(me, h, AttachKind.PACKING, "", "", "", "big.pdf", Attachment.PDF); val part = { n: Int -> Base64.getEncoder().encodeToString(f.readBytes().copyOfRange(n * 3_000_000, minOf((n + 1) * 3_000_000, f.length().toInt()))) }
        for (n in 0..1) api.call("dcadd", "id" to o2.id, "ship" to h.ship, "cid" to h.cid, "k" to "pl", "mime" to Attachment.PDF, "size" to f.length(), "parts" to 3, "n" to n, "d" to part(n)); assertEquals(1, p.attachments(h.ship).items.size)
        steps = mutableListOf(); val y = p.perform(o2.copy(tries = 1, args = o2.args.with("sent" to 2)), { f }, { steps += it }).paper!!; assertTrue(steps.isEmpty()); out.reset(); p.download(y, out); assertContentEquals(f.readBytes(), out.toByteArray())
        // ما وصل من قبل مُسح من الخادم: يُرسل كله من جديد
        val o3 = FieldOp.paper(me, h, AttachKind.ORIGIN, "", "", "", "big.pdf", Attachment.PDF); val z = p.perform(o3.copy(tries = 1, args = o3.args.with("sent" to 2)), { f }, { steps += it }).paper!!; assertEquals(3, z.parts); out.reset(); p.download(z, out); assertContentEquals(f.readBytes(), out.toByteArray())
        fails("15 ميغابايت") { p.perform(FieldOp.paper(me, h, AttachKind.GOODS, "", "", "", "", Attachment.PDF), { pdf(15_100_000) }) }; assertEquals(3, p.attachments(h.ship).items.size)
    }

    @Test fun `documents stay with a warehouse load into the shipment and back`() = boss {
        client(); val w = load("سجاد"); val id = w.str("id"); val h = holderOfLoad(w); add(h, AttachKind.GOODS, no = "W-1"); p.askAttachments(h, listOf(AttachKind.CUSTOMS, AttachKind.GOODS)); assertEquals(listOf(AttachKind.CUSTOMS), p.attachments("WH").lack(id))
        assertEquals(listOf("WH" to id), p.missingAttachments().filter { it.cid == id }.map { it.ship to it.cid }); var sh = p.loadIntoShipment(w, ship("النور")); val code = sh.str("code"); val c = cargoOf(sh).single { it.str("wid") == id }; val at = holderOf(sh, c); assertTrue(at.stock); assertEquals("WH" to id, at.key)
        p.attachments(code).let { assertEquals(listOf("W-1"), it.of(at.cid).map { x -> x.no }); assertEquals(listOf(AttachKind.CUSTOMS), it.lack(at.cid)) }; assertEquals(listOf(AttachKind.CUSTOMS), p.missingAttachments().single { it.ship == code }.kinds)
        assertEquals(listOf("عميل المستندات" to listOf(AttachKind.CUSTOMS)), lacking(sh, p.missingAttachments())); assertTrue(lacking(sh.with("posted" to true, "cons" to listOf(c.with("dl" to listOf(doc("pk" to 3))))), p.missingAttachments()).isEmpty())
        // ما حُدّد مطلوباً يظهر على الجوال فور حفظه، قبل أن تُجلب القائمة من جديد
        p.attachments(code).asking(at.cid, listOf(AttachKind.ORIGIN, AttachKind.GOODS)).let { assertEquals(listOf(AttachKind.ORIGIN), it.lack(at.cid)); assertEquals(1, it.of(at.cid).size); assertTrue(it.asking(at.cid, emptyList()).need.isEmpty()) }
        // صُوّر المستند قبل أن تُحمَّل، ووصل بعدها: يلحق بها في الشحنة
        add(h, AttachKind.CUSTOMS); assertEquals(setOf("فاتورة البضاعة", "البيان الجمركي"), p.attachments(code).of(at.cid).names().toSet()); assertTrue(p.missingAttachments().none { it.ship == code })
        // عادت إلى المستودع بمستنداتها. وما كُتب في الشحنة مباشرة تُحذف مستنداته معه
        val own = cargoOf(sh).first { it.str("wid").isEmpty() }; add(holderOf(sh, own), AttachKind.PACKING); sh = p.removeCargo(sh, at.cid); assertEquals(2, p.attachments("WH").of(id).size); sh = p.removeCargo(sh, own.str("id")); assertTrue(p.attachments(code).items.isEmpty())
        p.deleteLoad(id); assertTrue(p.attachments("WH").of(id).isEmpty()); fails("حمولة المستودع غير موجودة") { add(h, AttachKind.GOODS) }
    }

    @Test fun `who sees and who adds`() = boss {
        client(); val w = load("ورق"); val store = holderOfLoad(w); val sh = ship("النور"); val typed = holderOf(sh, cargoOf(sh)[0]); val code = sh.str("code"); add(store, AttachKind.GOODS); add(typed, AttachKind.GOODS); p.askAttachments(typed, listOf(AttachKind.ORIGIN))
        suspend fun staff(id: String, vararg perms: String) = api.call("usave", "user" to userDoc(id, id, "123456", false, perms.toList()))
        staff("keeper", "wh"); staff("money", "inv", "bal"); staff("rider", "deliver")
        enter("keeper", "123456"); assertTrue(me.seesAttachments(true) && me.addsAttachments(true) && !me.seesAttachments(false) && !me.addsAttachments(false)); assertEquals(1, p.attachments("WH").of(w.str("id")).size); assertTrue(p.attachments(code).items.isEmpty()); add(store, AttachKind.PACKING); fails("لا تملك صلاحية") { add(typed, AttachKind.PACKING) }; assertTrue(p.missingAttachments().none { it.ship == code })
        enter("money", "123456"); assertTrue(me.seesAttachments(false) && !me.addsAttachments(true)); assertEquals(1, p.attachments(code).items.size); fails("لا تملك صلاحية") { add(typed, AttachKind.PACKING) }; fails("لا تملك صلاحية") { p.deleteAttachment(p.attachments(code).items[0], "") }; assertEquals(1, p.missingAttachments().count { it.ship == code })
        enter("rider", "123456"); assertFalse(me.seesAttachments(true) || me.addsAttachments(true)); for (q in listOf<suspend () -> Any>({ p.attachments(code) }, { p.attachments("WH") }, { p.missingAttachments() })) fails("لا تملك صلاحية") { q() }
        assertFalse(User("c", "c", "c", false, "cust", emptySet()).seesAttachments(true)); enter("boss", "secret"); p.askAttachments(typed, emptyList()); assertTrue(p.attachments(code).need.isEmpty())
    }
}

/** صفحات مصوّرة في ملف PDF واحد: البايتات نفسها التي يصنعها الموقع */
class PdfPagesTest : WithSite(77) {
    private fun page(w: Int, h: Int, gray: Boolean = false) = File.createTempFile("page", ".jpg").apply { deleteOnExit(); val b = BufferedImage(w, h, if (gray) BufferedImage.TYPE_BYTE_GRAY else BufferedImage.TYPE_INT_RGB); b.createGraphics().run { color = Color.WHITE; fillRect(0, 0, w, h); color = Color(20, 90, 95); repeat(20) { fillRect(w / 10, h * (it + 1) / 24, w * rnd.nextInt(3, 9) / 10, maxOf(1, h / 60)) }; dispose() }; javax.imageio.ImageIO.write(b, "jpg", this) }
    @Test fun `same file as the site`() {
        val sets = listOf(listOf(page(300, 420)), listOf(page(420, 300), page(301, 397), page(333, 333, true)), List(7) { page(rnd.nextInt(20, 500), rnd.nextInt(20, 500), it % 3 == 0) })
        site(sets.map { l -> doc("kind" to "pdf", "pages" to l.map { Base64.getEncoder().encodeToString(it.readBytes()) }) }).zip(sets).forEach { (s, l) -> val o = ByteArrayOutputStream(); pdfPages(l, o); assertEquals(s.jsonPrimitive.content, Base64.getEncoder().encodeToString(o.toByteArray())) }
        assertEquals(listOf(301, 397, 3), jpegSize(sets[1][1].readBytes())!!.let { listOf(it.w, it.h, it.colors) }); assertNull(jpegSize("ليست صورة على الإطلاق".toByteArray())); assertFailsWith<ApiException> { pdfPages(listOf(File.createTempFile("text", ".jpg")), ByteArrayOutputStream()) }
    }
}
