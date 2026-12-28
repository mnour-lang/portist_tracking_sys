package com.portist.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.Executors
import kotlin.test.*

/** وسيط بين التطبيق والخادم يقطع الشبكة عند الطلب رقم n وكل ما بعده: قبل أن يصل إلى الخادم، أو بعد تنفيذه وقبل وصول رده */
private class Relay(private val target: String) : AutoCloseable {
    private var left = Int.MAX_VALUE; private var run = false; var seen = 0; private set
    private val pool = Executors.newCachedThreadPool(); private val web = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url get() = "http://127.0.0.1:${web.address.port}/api"
    init { web.executor = pool; web.createContext("/") { handle(it) }; web.start() }
    fun cut(n: Int, after: Boolean) { left = n; run = after }
    fun mend() { left = Int.MAX_VALUE; seen = 0 }
    private fun forward(b: ByteArray) = (URI(target).toURL().openConnection() as HttpURLConnection).run { requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", "text/plain;charset=utf-8"); outputStream.use { it.write(b) }; responseCode to (if (responseCode < 400) inputStream else errorStream).use { it.readBytes() } }
    @Synchronized private fun handle(x: HttpExchange) {
        val b = x.requestBody.readBytes(); seen++; left--
        if (left > 0) forward(b).let { (c, r) -> x.sendResponseHeaders(c, r.size.toLong()); x.responseBody.use { it.write(r) } } else { if (left == 0 && run) forward(b); x.close() }
    }
    override fun close() { web.stop(0); pool.shutdownNow() }
}

/** العمليات الميدانية دون شبكة: القطع في أي خطوة ثم الإعادة يعطيان نتيجة تنفيذ واحد كامل */
class OutboxTest : WithServer() {
    private val relay by lazy { Relay(url) }
    private val phone by lazy { Portist(Api(relay.url, 1) { ses?.token }) { ses?.user } }
    private val me get() = ses!!.user
    private val pic = "AAAA" to "AAAA"
    private val scan by lazy { java.io.File.createTempFile("scan", ".pdf").apply { deleteOnExit(); writeBytes("%PDF-1.4\n".toByteArray() + ByteArray(6_100_000) { (it * 17 % 253).toByte() }) } }
    @AfterTest fun mend() = relay.mend()

    /** يقطع عند كل طلب بطريقتين، ثم يعيد العملية كما تعيدها قائمة الإرسال */
    private suspend fun everyCut(make: suspend () -> FieldOp, check: suspend (FieldOp, Done, String) -> Unit) {
        var steps = 0; make().let { o -> relay.mend(); val d = phone.perform(o, { scan }) { pic }; steps = relay.seen; check(o, d, "دون انقطاع") }; assertTrue(steps > 0)
        for (after in listOf(false, true)) for (n in 1..steps) {
            val o = make(); relay.cut(n, after); var d: Done? = null; var broke = false
            try { d = phone.perform(o, { scan }) { pic } } catch (_: NetworkException) { broke = true }
            relay.mend(); if (broke) d = phone.perform(FieldOp.of(o.copy(tries = 1).toDoc())!!, { scan }) { pic }
            check(o, d!!, "انقطع عند الطلب $n من $steps ${if (after) "بعد" else "قبل"} تنفيذه")
        }
    }
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun cargo(cust: String, pk: Int = 10): Doc = p.saveCargo(p.createShipment(doc("cur" to "$")), doc("id" to newId("c"), "cust" to cust, "pk" to "$pk", "dl" to emptyList<Doc>()))
    private suspend fun bill(cust: String, sh: Doc, amount: String) = p.saveInvoice(blankInvoice("$").with("rcv" to cust, "ship" to sh.str("code"), "cons" to cargoOf(sh)[0].str("id"), "rows" to listOf(doc("name" to "شحن", "w" to "1", "ship" to amount))), "sent")
    private suspend fun cods() = p.kv("pst_cod").getValue("pst_cod").values

    @Test fun `delivery with cash spread over two invoices`() = boss {
        var k = 0
        everyCut({ val c = "عميل ${++k}"; val sh = cargo(c); bill(c, sh, "100"); bill(c, sh, "100"); FieldOp.deliver(me, sh.str("code"), cargoOf(sh)[0], DeliveryInput(4.0, "2025-02-01", "علي", "0555", "", Cash(150.0, "$", "")), "50 $") }) { o, d, m ->
            val code = o.args.str("ship"); val c = cargoOf(p.shipments().getValue(code)).single(); val dl = c.docs("dl").single(); assertEquals(4.0, dl.num("pk"), m); assertEquals(o.id, dl.str("uid"), m); assertEquals(d.no, dl.str("no"), m)
            val cod = cods().single { it.str("ship") == code }; assertEquals(150.0, cod.num("amt"), m); assertEquals(d.no, cod.str("dl"), m); assertEquals(d.receipt, cod.str("rc"), m)
            val rc = p.receipts().values.single { it.str("rcv") == c.str("cust") }.let { p.receipt(it.str("code")) }; assertEquals(d.receipt, rc.str("no"), m); assertEquals(150.0, rc.num("t"), m); assertFalse("alPlan" in rc, m); assertEquals(listOf(100.0, 50.0), rc.docs("alApplied").map { it.num("amt") }, m)
            val inv = p.invoices().values.filter { it.str("rcv") == c.str("cust") }.sortedBy { it.str("code") }; assertEquals(listOf(100.0, 50.0), inv.map { it.num("pd") }, m); assertEquals(listOf("paid", "partial"), inv.map { it.str("st") }, m); inv.forEach { assertEquals(listOf(d.receipt), p.invoice(it.str("code")).strs("rcs"), m) }
            assertNull(d.note, m)
        }
        assertEquals(p.shipments().values.flatMap(::cargoOf).flatMap { it.docs("dl") }.size, p.shipments().values.flatMap(::cargoOf).flatMap { it.docs("dl") }.map { it.str("no") }.distinct().size, "أرقام التسليم لا تتكرر")
    }

    @Test fun `a document is added once whatever breaks`() = boss {
        val sh = cargo("عميل الورق"); val code = sh.str("code"); val h = holderOf(sh, cargoOf(sh)[0]); var n = 0; var last = ""
        everyCut({ FieldOp.paper(me, h, AttachKind.GOODS, "", "INV-${++n}", "2025-02-01", "scan.pdf", Attachment.PDF) }) { o, d, m ->
            val x = p.attachments(code).items.single { it.id == o.id }; last = x.id; assertEquals(n, p.attachments(code).items.size, m); assertEquals(o.id, d.paper!!.id, m); assertEquals("INV-$n", x.no, m); assertEquals(3, x.parts, m); assertEquals(scan.length(), x.size, m)
        }
        val b = java.io.ByteArrayOutputStream(); p.download(p.attachments(code).items.single { it.id == last }, b); assertContentEquals(scan.readBytes(), b.toByteArray())
    }

    @Test fun `a save after a pause works, and one that may have arrived is never sent twice`() = boss {
        suspend fun put(a: Api, id: String) = a.call("kvput", "ops" to listOf(op("pst_cust", id, doc("id" to id, "name" to id))))
        suspend fun has(id: String) = id in p.kv("pst_cust").getValue("pst_cust")
        // الخادم يغلق الاتصال بعد 5 ثوانٍ من الخمول، والموظف يكتب في النموذج أكثر من ذلك
        val a = Api(url) { ses?.token }; put(a, "k1"); kotlinx.coroutines.delay(6_000); put(a, "k2"); assertTrue(has("k2"))
        val b = Api(relay.url, 1) { ses?.token }; for (after in listOf(false, true)) { relay.mend(); relay.cut(1, after); assertFailsWith<NetworkException> { put(b, "s$after") }; assertEquals(1, relay.seen); assertEquals(after, has("s$after")) }; relay.mend()
        // الشبكة تعود بعد لحظة: لم يخرج الطلب من الجوال فيُعاد وحده
        val port = java.net.ServerSocket(0).use { it.localPort }; val c = Api("http://127.0.0.1:$port/api", 300) { ses?.token }; var web: HttpServer? = null; var n = 0
        val late = kotlin.concurrent.thread { Thread.sleep(150); web = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0).apply { createContext("/") { x -> n++; x.requestBody.readBytes(); val r = """{"ok":1}""".toByteArray(); x.sendResponseHeaders(200, r.size.toLong()); x.responseBody.use { it.write(r) } }; start() } }
        try { put(c, "x"); assertEquals(1, n) } finally { late.join(); web!!.stop(0) }
        val dead = java.net.ServerSocket(0).use { it.localPort }; assertFailsWith<NetworkException> { put(Api("http://127.0.0.1:$dead/api", 1) { null }, "x") }
    }

    @Test fun `loading several warehouse loads survives any cut`() = boss {
        p.saveCustomer(doc("name" to "عميل التحميل", "phone" to "1", "code" to "LD"), Customers(p.kv("pst_cust").getValue("pst_cust"))); suspend fun wh() = p.kv("pst_wh").getValue("pst_wh")
        suspend fun load() = p.saveLoad(doc("cu" to "عميل التحميل", "rcN" to "سالم", "lines" to listOf(doc("n" to "3"))), Customers(p.kv("pst_cust").getValue("pst_cust")), wh()).str("id").also { p.addPhoto("WH", it, "x.jpg", "AAAA", "AAAA") }
        suspend fun check(ids: List<String>, code: String, m: String) { val c = cargoOf(p.shipments().getValue(code)); assertEquals(ids, c.map { it.str("wid") }, m); assertEquals(ids.map { code }, wh().let { w -> ids.map { w.getValue(it).str("ship") } }, m); assertEquals(c.map { it.str("id") }, p.photos(code).map { it.cid }.sortedBy { x -> c.indexOfFirst { it.str("id") == x } }, m) }
        val first = listOf(load(), load()); val sh = p.createShipment(doc("cur" to "$")); relay.mend(); phone.loadIntoShipment(first, sh); val steps = relay.seen; check(first, sh.str("code"), "دون انقطاع")
        fails("محمّلة في الشحنة") { p.loadIntoShipment(first, p.createShipment(doc("cur" to "$"))) }; fails("لم تعد في المستودع") { p.loadIntoShipment(listOf("gone"), sh) }
        for (after in listOf(false, true)) for (n in 1..steps) {
            val ids = listOf(load(), load()); val code = p.createShipment(doc("cur" to "$")).str("code"); relay.cut(n, after); val broke = runCatching { phone.loadIntoShipment(ids, p.shipments().getValue(code)) }.exceptionOrNull(); relay.mend()
            if (broke != null) { assertTrue(broke is NetworkException, "$broke"); phone.loadIntoShipment(ids, p.shipments().getValue(code)) }; check(ids, code, "انقطع عند الطلب $n من $steps ${if (after) "بعد" else "قبل"} تنفيذه")
        }
    }

    @Test fun `new load, its photos and its receiver`() = boss {
        p.saveCustomer(doc("name" to "محلات الفرات", "phone" to "0555", "code" to "FR"), Customers(emptyMap())); var k = 0
        everyCut({ FieldOp.load(me, doc("cu" to "محلات الفرات", "rcN" to "سالم ${++k}", "rcC" to "عدن", "lines" to listOf(doc("n" to "3", "u" to "كرتون", "l" to "10", "w" to "10", "h" to "10", "kg" to "5")))) }) { o, d, m ->
            val w = p.kv("pst_wh").getValue("pst_wh").values.single { it.str("rcN") == o.args.obj("load").str("rcN") }; assertEquals(o.id, w.str("id"), m); assertEquals(w.str("code"), d.load!!.str("code"), m); assertEquals(3.0, w.num("pk"), m)
            assertEquals(1, receiversOf(Customers(p.kv("pst_cust").getValue("pst_cust")).find("محلات الفرات")).count { it.name == w.str("rcN") }, m)
        }
        val wh = p.kv("pst_wh").getValue("pst_wh").values; assertEquals(wh.size, wh.map { it.str("code") }.distinct().size); val w = wh.first { it.str("ship").isEmpty() }; val id = w.str("id")
        everyCut({ FieldOp.photo(me, "WH", id, "سجاد") }) { _, _, _ -> }; val n = p.photos("WH").count { it.cid == id }; assertEquals(1 + 2 * 1, n, "صورة واحدة لكل عملية")
        // حُمّلت البضاعة في شحنة قبل أن تصل صورتها
        val o = FieldOp.photo(me, "WH", id, "سجاد"); relay.cut(1, false); assertFailsWith<NetworkException> { phone.perform(o) { pic } }; relay.mend(); val sh = p.loadIntoShipment(w, p.createShipment(doc("cur" to "$"))); phone.perform(o.copy(tries = 1)) { pic }
        // وأخرى انتظرت خلفها ولم تُجرَّب من قبل
        phone.perform(FieldOp.photo(me, "WH", id, "سجاد").let { it.copy(at = it.at - 3_600_000) }) { pic }
        assertEquals(n + 2, p.photos(sh.str("code")).count { it.cid == cargoOf(sh)[0].str("id") }); assertEquals(0, p.photos("WH").count { it.cid == id })
        fails("غير موجود على هذا الجوال") { phone.perform(FieldOp.photo(me, sh.str("code"), cargoOf(sh)[0].str("id"), "سجاد")) { null } }
    }

    @Test fun `stage move and what another device did meanwhile`() = boss {
        everyCut({ FieldOp.stage(me, cargo("عميل"), Stage.TRANSIT, "2025-02-03") }) { o, d, m ->
            val s = p.shipments().getValue(o.args.str("ship")); assertEquals("tr", rawStage(s), m); assertEquals("2025-02-03", s.docs("hist").single { it.str("st") == "tr" }.str("date"), m); assertEquals("tr", rawStage(d.ship!!), m)
        }
        val s = cargo("عميل"); val o = FieldOp.stage(me, s, Stage.TRANSIT, "2025-02-03"); p.moveStage(s, Stage.ARRIVED); fails("لأنها أصبحت «وصلت»") { phone.perform(o) { null } }
        // عُدّلت الشحنة من جهاز آخر أثناء انقطاع الشبكة: التسليم يُكتب على نسختها الجديدة، ولا يزيد على المتبقي
        val sh = cargo("عميل آخر", 5); val c = cargoOf(sh)[0]; val a = FieldOp.deliver(me, sh.str("code"), c, DeliveryInput(3.0, "2025-02-04", "", "", ""), ""); val b = FieldOp.deliver(me, sh.str("code"), c, DeliveryInput(3.0, "2025-02-04", "", "", ""), "")
        val list = listOf(a, b); assertEquals(6.0, list.deliveries(sh.str("code"), c).packs()); p.saveShipment(sh.with("notes" to "تعديل المكتب")); phone.perform(a) { null }; val now = p.shipments().getValue(sh.str("code")); assertEquals("تعديل المكتب", now.str("notes"))
        assertEquals(3.0, list.deliveries(sh.str("code"), cargoOf(now)[0]).packs(), "ما وصل إلى الخادم لا يُحسب مرتين"); fails("أكبر من المتبقي (2)") { phone.perform(b) { null } }; assertEquals(0, listOf(b.copy(state = FieldOp.State.REFUSED)).deliveries(sh.str("code"), cargoOf(now)[0]).size)
        p.deleteShipment(cargo("عميل محذوف").str("code")); assertEquals(b, FieldOp.of(b.toDoc())); assertNull(FieldOp.of(b.toDoc().with("kind" to "OLD")))
    }

    @Test fun `contact with a consignee`() = boss {
        val to = Agent("", "سائق", "")
        everyCut({ val sh = cargo("عميل"); val n = p.issueNotices(sh.str("code"), listOf(cargoOf(sh)[0].str("id")), to, false, "").single(); FieldOp.call(me, n, " غداً 11 ") }) { o, d, m ->
            val n = p.notice(o.args.str("no"))!!; assertEquals(NoticeStep.CALLED, n.reach, m); assertEquals("غداً 11", n.d.obj("call").str("note"), m); assertEquals(NoticeStep.CALLED, d.notice!!.reach, m)
        }
        // أُلغي الإشعار أثناء انقطاع الشبكة: يُرفض بسببه ولا يضيع
        val sh = cargo("عميل"); val n = p.issueNotices(sh.str("code"), listOf(cargoOf(sh)[0].str("id")), to, false, "").single(); val o = FieldOp.call(me, n, ""); assertTrue(o.on(n.ship, n.cid)); assertEquals(o, FieldOp.of(o.toDoc())); p.cancelNotice(n.no, ""); relay.mend(); fails("هذا الإشعار ملغى") { phone.perform(o) { null } }
    }

    @Test fun `accountant handled the cash before the driver came back online`() = boss {
        p.saveUser(doc("name" to "سائق", "user" to "taxi", "perms" to listOf("deliver"), "admin" to false), "123456", UserRules(p.users(), me)); val sh = cargo("عميل السائق"); bill("عميل السائق", sh, "80"); enter("taxi", "123456")
        val o = FieldOp.deliver(me, sh.str("code"), cargoOf(sh)[0], DeliveryInput(10.0, "2025-02-05", "", "", "", Cash(80.0, "$", "")), ""); relay.mend(); phone.perform(o) { null }; enter("boss", "secret"); val cod = cods().single { it.str("ship") == sh.str("code") }; val n = p.receiptForCash(cod.str("id")).no; p.remitCash(cod.str("id"), "r1", 80.0, 0.0, "cash", "")
        enter("taxi", "123456"); val d = phone.perform(o.copy(tries = 1)) { null }; assertNull(d.note); enter("boss", "secret"); val z = cods().single { it.str("ship") == sh.str("code") }; assertEquals(n, z.str("rc"), "إعادة الإرسال لا تمحو متابعة المحاسب"); assertEquals(0.0, codHeld(z)); assertEquals("dn", rawStage(p.shipments().getValue(sh.str("code"))))
    }
}
