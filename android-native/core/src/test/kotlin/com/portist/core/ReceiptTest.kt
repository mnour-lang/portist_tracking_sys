package com.portist.core

import kotlinx.serialization.json.*
import java.io.File
import kotlin.random.Random
import kotlin.test.*

/** يقارن توزيع الوصولات والتحصيلات بدوال الموقع نفسها */
class ReceiptMathTest {
    private val rnd = Random(5)
    private fun <T> pick(vararg x: T) = x[rnd.nextInt(x.size)]
    private fun amt(max: Int = 3000) = rnd.nextInt(1, max * 100) / 100.0
    private fun day() = "2025-0${rnd.nextInt(1, 10)}-1${rnd.nextInt(0, 10)}"
    private fun site(cases: List<Doc>): List<Doc> {
        val inp = File.createTempFile("cases", ".json"); val out = File.createTempFile("res", ".json"); inp.writeText(js(cases).toString())
        val pr = ProcessBuilder("node", "src/test/js/oracle.js", inp.path, out.path).redirectErrorStream(true).start(); val log = pr.inputStream.bufferedReader().readText()
        assertEquals(0, pr.waitFor(), log); return Json.parseToJsonElement(out.readText()).jsonArray.map { it.jsonObject }.also { inp.delete(); out.delete() }
    }
    private val cust = mapOf("k1" to doc("id" to "k1", "name" to "شركة النور", "aliases" to listOf("النور")), "k2" to doc("id" to "k2", "name" to "مؤسسة الأمل"))
    private fun money() = mapOf("$" to "1", "€" to "1.17", "₺" to "0.0234", "ل.س" to "").mapValues { doc("tok" to it.key, "rate" to it.value) }
    private fun invoices() = List(rnd.nextInt(1, 9)) { k -> val t = amt(); val note = pick("", "", "", "", "cr", "db")
        "PST-000$k" to doc("rcv" to pick("شركة النور", "النور", "مؤسسة الأمل"), "date" to day(), "cur" to pick("$", "$", "€", "₺", "ل.س"), "t" to if (note == "cr") -t else t, "pd" to if (note == "cr") 0.0 else pick(0.0, 0.0, r2(t / 3), t), "st" to pick("sent", "sent", "partial", "draft", "void"), "note" to note, "ref" to if (note == "cr") "PST-000${rnd.nextInt(9)}" else "", "ship" to pick("", "SH-1", "SH-2"), "cons" to "") }.toMap()
    private fun Doc.rows(k: String) = obj(k).mapValues { (it.value as Doc).with("code" to it.key) }

    @Test fun `rows and automatic spreading`() {
        val cases = List(400) { val inv = invoices(); doc("kind" to "alloc", "db" to doc("pst_inv" to inv, "pst_cust" to cust), "d" to doc("from" to pick("شركة النور", "النور", "مؤسسة الأمل", "مجهول"), "cur" to pick("$", "€"), "inv" to pick("", "PST-0003"), "amt" to plain(amt(6000))), "prio" to inv.keys.shuffled(rnd).take(rnd.nextInt(3)), "cv" to if (rnd.nextBoolean()) EMPTY else doc(inv.entries.first().let { it.key to if (it.value.str("rcv") == "مؤسسة الأمل") 0.0 else 5.5 })) }
        site(cases).forEachIndexed { i, s ->
            val c = cases[i]; val d = c.obj("d"); val inv = c.obj("db").rows("pst_inv"); val cs = Customers(cust); val had = c.obj("cv").filter { it.value.jsonPrimitive.double > 0 }
            // وصل قديم موزَّع على فاتورة عميل آخر: الموقع لا يعرضها، والتطبيق يعرضها كي يمكن تعديل الوصل
            if (had.keys.any { cs.key(inv.getValue(it).str("rcv")) != cs.key(d.str("from")) }) return@forEachIndexed
            val old = if (had.isEmpty()) null else doc("alApplied" to had.map { (k, v) -> doc("inv" to k, "amt" to v, "cv" to v) }); val rows = Ledger(inv, cs).owed(d.str("from"), old, cs, d.str("inv"), c.strs("prio"))
            assertEquals(s.docs("rows").map { listOf(it.str("code"), it.num("rem"), it.str("icu")) }, rows.map { listOf(it.code, it.left, it.cur) }, "$c"); assertEquals(s.obj("al").mapValues { it.value.jsonPrimitive.double }, spread(d.num("amt"), d.str("cur"), rows), "$c")
        }
    }
    @Test fun `exchange rate and value in the shipment currency`() {
        val ships = mapOf("SH-1" to doc("cur" to "$"), "SH-2" to doc("cur" to "€"))
        val cases = List(400) { val inv = invoices(); val k = inv.keys.random(rnd); val same = rnd.nextInt(6) == 0; doc("kind" to "fx", "db" to doc("pst_inv" to inv, "pst_ship" to ships, "pst_curr" to money()), "code" to k, "amt" to amt(), "cur" to pick("$", "€", "₺", "ل.س"), "x" to doc("rate" to if (same) "" else pick("1.17", "36.5", "0.025"), "eq" to pick("", "", "120.5"))) }
        site(cases).forEachIndexed { i, s -> val c = cases[i]; val x = c.obj("x"); val sv = s.obj("sv")
            assertEquals(if (s["cv"] is JsonNull) null else s.num("cv"), Share(c.str("amt"), x.str("rate"), x.str("eq")).worth(false), "$c")
            val w = shipWorth(c.obj("db").rows("pst_inv")[c.str("code")], c.num("amt"), c.str("cur"), ships, Currencies(money())); assertEquals(listOf(sv.str("sv").toDoubleOrNull(), sv.str("scu"), sv.long("est")), listOf(w.str("sv").toDoubleOrNull(), w.str("scu"), w.long("est")), "$c") }
    }
    @Test fun `cash collected on delivery is split like the site`() {
        val cases = List(500) { val inv = invoices(); val cons = List(rnd.nextInt(1, 4)) { doc("id" to "c$it", "cust" to pick("شركة النور", "مؤسسة الأمل"), "cbm" to "2", "inv" to pick("", "", "PST-0001", "PST-0002, PST-0003")) }
            val a = amt(4000); doc("kind" to "cash", "db" to doc("pst_inv" to inv, "pst_cust" to cust, "pst_curr" to money()), "h" to doc("code" to "SH-1", "cur" to "$", "cons" to cons), "i" to rnd.nextInt(cons.size), "amt" to a, "cur" to pick("$", "€", "₺", "ل.س"), "eq" to pick(0.0, 0.0, r2(a * 1.2), r2(a / 40))) }
        site(cases).forEachIndexed { i, s ->
            val c = cases[i]; val h = c.obj("h"); val rows = Ledger(c.obj("db").rows("pst_inv"), Customers(cust)).owedOn(h, cargoOf(h)[c.num("i").toInt()])
            assertEquals(s.docs("inv").map { listOf(it.str("code"), it.num("rem"), it.str("cur")) }, rows.map { listOf(it.code, it.left, it.cur) }, "$c")
            val mine = splitCash(rows, c.num("amt"), c.str("cur"), c.num("eq"), Currencies(money()))
            assertEquals(s.docs("al").map { listOf(it.str("inv"), it.num("amt"), it.num("cv"), it.num("eq")) }, mine.map { listOf(it.str("inv"), it.num("amt"), if (it.str("cv").isEmpty()) it.num("amt") else it.num("cv"), it.num("eq")) }, "$c")
            mine.zip(s.docs("al")).forEach { (a, b) -> assertEquals(b.num("rate"), a.num("rate"), 1e-9, "$c") }
        }
    }
}

class ReceiptServerTest : WithServer() {
    private fun inv(rcv: String, amount: String, cur: String = "$", date: String = "2025-01-05") = blankInvoice(cur).with("rcv" to rcv, "date" to date, "rows" to listOf(doc("name" to "شحن", "w" to "10", "ship" to amount)))
    private suspend fun sent(rcv: String, amount: String, cur: String = "$", ship: String = "", cons: String = "") = p.saveInvoice(inv(rcv, amount, cur).with("ship" to ship, "cons" to cons), "sent").invoice.str("code")
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun pd(code: String) = p.invoice(code).num("pd")
    private suspend fun rates() = api.call("kvput", "ops" to mapOf("$" to "1", "€" to "1.2").entries.mapIndexed { i, (k, v) -> doc("k" to "pst_curr", "id" to k, "v" to doc("tok" to k, "rate" to v, "on" to 1, "o" to i)) })

    @Test fun `receipt over several invoices, edited and voided`() = boss {
        val a = sent("زبون الوصل", "300"); val b = sent("زبون الوصل", "200"); val e = sent("زبون الوصل", "120", "€")
        val base = blankReceipt("$").with("from" to "زبون الوصل", "amt" to "500", "method" to "transfer", "ref" to "TR-1", "emp" to " سامر ")
        fails("أكبر من المبلغ") { p.saveReceipt(base, mapOf(a to Share("300"), b to Share("201")), null) }; fails("أكبر من المتبقي") { p.saveReceipt(base, mapOf(a to Share("301")), null) }; fails("سعر الصرف") { p.saveReceipt(base, mapOf(e to Share("50")), null) }
        fails("اسم من استلمت") { p.saveReceipt(base.with("from" to " "), emptyMap(), null) }; fails("أكبر من صفر") { p.saveReceipt(base.with("amt" to "0"), emptyMap(), null) }; fails("صنفاً") { p.saveReceipt(base.with("type" to "goods"), emptyMap(), null) }
        assertEquals(0, p.receipts().values.count { it.str("rcv") == "زبون الوصل" }, "لا يُكتب وصل قبل اكتمال التحقق")

        val s = p.saveReceipt(base, mapOf(a to Share("300"), b to Share("50"), e to Share("120", rate = "0.8")), null); assertNull(s.note)
        var r = p.receipt(s.no); assertEquals(listOf(300.0, 50.0, 96.0), listOf(pd(a), pd(b), pd(e))); assertEquals("paid", p.invoice(a).str("st")); assertEquals("partial", p.invoice(b).str("st")); assertEquals(30.0, unallocated(r)); assertEquals("$a, $b, $e", r.str("inv")); assertEquals("0.8", r.docs("alApplied")[2].str("rate")); assertTrue(s.no in p.invoice(e).strs("rcs")); assertEquals("سامر", r.str("emp"))

        // تعديل: تُرفع حصة الأولى، وتخرج الثانية، وتتغير الثالثة بالمعادل
        val old = r; p.saveReceipt(old, mapOf(a to Share("100"), e to Share("150", eq = "120")), old); r = p.receipt(s.no)
        assertEquals(listOf(100.0, 0.0, 120.0), listOf(pd(a), pd(b), pd(e))); assertEquals("sent", p.invoice(b).str("st")); assertFalse(s.no in p.invoice(b).strs("rcs")); assertEquals(250.0, unallocated(r)); assertEquals("120", r.docs("alApplied")[1].str("eq"))
        assertFailsWith<ConflictException> { p.saveReceipt(old, mapOf(a to Share("300")), old) }; assertEquals(100.0, pd(a))

        p.voidReceipt(s.no, "سُجّل بالخطأ"); r = p.receipt(s.no)
        assertEquals(listOf(0.0, 0.0, 0.0), listOf(pd(a), pd(b), pd(e))); assertEquals("void", p.receipts()[s.no]!!.str("st")); assertEquals("سُجّل بالخطأ", r.str("why")); assertTrue(allocated(r).isEmpty()); assertEquals("sent", p.invoice(a).str("st")); assertEquals("500", r.str("amt"))
    }
    @Test fun `a written number is kept, and a used one gives way to the next`() = boss {
        val d = blankReceipt("$").with("from" to "زبون الرقم", "amt" to "10", "no" to " 2026/7 "); val s = p.saveReceipt(d, emptyMap(), null); assertEquals("2026/7", s.no); assertNull(s.note); assertEquals("", p.receipt(s.no).str("emp"), "اسم المستلم يبقى فارغاً إن تُرك كذلك")
        val next = p.nextReceipt(); val t = p.saveReceipt(d.with("amt" to "20"), emptyMap(), null); assertEquals(next, t.no); assertTrue("2026/7" in t.note!! && next in t.note!!, t.note); assertEquals(listOf(10.0, 20.0), listOf(p.receipt(s.no).num("t"), p.receipt(t.no).num("t")))
        assertEquals(listOf("PST-0002", "PST-1", "", "PST-0003"), listOf("PST-0002, PST-0001", " PST-1+PST-2", "  ", "PST-0003").map(::leadInvoice))
    }
    @Test fun `a voided receipt comes back with a new allocation`() = boss {
        val a = sent("زبون العودة", "100"); val s = p.saveReceipt(blankReceipt("$").with("from" to "زبون العودة", "amt" to "100"), mapOf(a to Share("100")), null); p.voidReceipt(s.no, "خطأ"); assertEquals(0.0, pd(a))
        api.call("usave", "user" to userDoc("u7", "cashier", "cash11", false, listOf("rc", "inv"))); ses = null; ses = p.login("cashier", "cash11"); val r = p.receipt(s.no); fails("صلاحية إلغاء") { p.saveReceipt(r.with("void" to false), emptyMap(), r) }
        ses = null; ses = p.login("boss", "secret"); assertNull(p.saveReceipt(r.with("void" to false, "why" to ""), mapOf(a to Share("60")), r).note); assertEquals(60.0, pd(a)); assertEquals("valid", p.receipts()[s.no]!!.str("st")); assertEquals(40.0, unallocated(p.receipt(s.no)))
    }
    @Test fun `goods receipt and customer directory`() = boss {
        val s = p.saveReceipt(blankReceipt("$").with("from" to "زبون البضاعة", "phone" to "0555", "type" to "goods", "items" to listOf(doc("d" to "كرتون", "q" to "٣", "w" to "12,5"), EMPTY)), mapOf("x" to Share("5")), null)
        val r = p.receipt(s.no); assertEquals(1, r.docs("items").size); assertEquals("12.5", r.docs("items")[0].str("w")); assertEquals("3", r.docs("items")[0].str("q")); assertEquals(0.0, unallocated(r)); assertEquals("0555", Customers(p.kv("pst_cust").getValue("pst_cust")).find("زبون البضاعة")!!.str("phone"))
    }
    @Test fun `invoice in another currency than its shipment keeps the value at payment time`() = boss {
        rates(); val sh = p.createShipment(doc("cur" to "$")); val a = sent("زبون العملة", "100", "€", sh.str("code"))
        val s = p.payInvoice(p.invoices()[a]!!, 40.0, "cash", ""); var e = p.receipt(s.no).docs("alApplied").single(); assertEquals(48.0, e.num("sv")); assertEquals("$", e.str("scu")); assertEquals(1, e.long("est"))
        api.call("kvput", "ops" to listOf(doc("k" to "pst_curr", "id" to "€", "v" to doc("tok" to "€", "rate" to "1.5", "on" to 1, "o" to 1))))
        val r = p.receipt(s.no); p.saveReceipt(r.with("notes" to "تعديل"), mapOf(a to Share("40")), r); e = p.receipt(s.no).docs("alApplied").single(); assertEquals(48.0, e.num("sv"), "تعديل الملاحظة لا يغيّر سعر يوم القبض"); assertEquals(40.0, pd(a))
        val d = p.saveReceipt(blankReceipt("$").with("from" to "زبون العملة", "amt" to "72"), mapOf(a to Share("72", eq = "60")), null); e = p.receipt(d.no).docs("alApplied").single(); assertEquals(72.0, e.num("sv")); assertFalse("est" in e); assertEquals("paid", p.invoice(a).str("st"))
    }
    @Test fun `cash on delivery from collection to cost`() = boss {
        rates(); var sh = p.saveCargo(p.createShipment(doc("cur" to "$")), doc("id" to newId("c"), "cust" to "زبون القبض", "pk" to "4", "dl" to emptyList<Doc>())); val cid = cargoOf(sh)[0].str("id"); val a = sent("زبون القبض", "100", "€", sh.str("code"), cid)
        val d = p.deliver(sh.str("code"), cid, DeliveryInput(2.0, "2025-02-01", "أحمد", "", "", Cash(60.0, "$", "أبو سعيد", 50.0)), ""); sh = d.ship; assertNull(d.note); assertEquals(50.0, pd(a)); val r = p.receipt(d.receipt); assertEquals("50", r.docs("alApplied").single().str("eq")); assertEquals(60.0, r.docs("alApplied").single().num("sv"))
        suspend fun cod() = p.kv("pst_cod").getValue("pst_cod").values.single { it.str("cid") == cid }
        val rcs = p.receipts(); val c = cod(); val id = c.str("id"); assertEquals(d.receipt, c.str("rc")); assertEquals(60.0, codHeld(c)); assertEquals("أبو سعيد", cashHolder(c)); assertTrue(cashOpen(c, rcs)); assertEquals(d.receipt, p.receiptForCash(id).no, "لا وصل ثانٍ للتحصيل نفسه"); assertEquals(rcs.size, p.receipts().size)

        fails("أكبر من المبلغ الباقي") { p.remitCash(id, "r0", 55.0, 10.0, "cash", "") }; fails("أكبر من صفر") { p.remitCash(id, "r0", 0.0, 0.0, "cash", "") }
        assertNull(p.remitCash(id, "r1", 30.0, 0.0, "cash", "2025-02-03")); p.remitCash(id, "r1", 30.0, 0.0, "cash", "2025-02-03"); assertEquals(30.0, codHeld(cod()))
        assertNull(p.remitCash(id, "r2", 20.0, 10.0, "transfer", "2025-02-04")); val z = cod(); assertEquals(0.0, codHeld(z)); assertFalse(feeWaiting(z)); assertFalse(cashOpen(z, rcs))
        p.chargeFees(id); val cost = costsOf(p.shipments().getValue(sh.str("code"))).single(); assertEquals("kcr2", cost.str("id")); assertEquals("10", cost.str("amt")); assertEquals(0.0, costLeft(cost)); assertEquals("أبو سعيد", cost.str("sup")); assertEquals("2025-02-04", cost.str("pdDate")); assertEquals(cid, cost.str("cid"))

        // إلغاء الوصل يعيد التحصيل إلى المتابعة، ويُنشأ له وصل جديد
        p.voidReceipt(d.receipt, ""); assertEquals(0.0, pd(a)); assertTrue(lacksReceipt(cod(), p.receipts())); val n = p.receiptForCash(id); assertNotEquals(d.receipt, n.no); assertEquals(50.0, pd(a)); assertEquals(n.no, cod().str("rc"))
    }
    @Test fun `credit and debit notes`() = boss {
        val a = sent("زبون الإشعار", "300"); assertEquals("CN-0008", nextNote(listOf("CN-0007", "cn-3", "DN-0009", "PST-0010"), true))
        fails("أكبر من صفر") { p.issueNote(a, true, 0.0, "خصم", "") }; fails("أكبر من قيمة الفاتورة") { p.issueNote(a, true, 300.5, "خصم", "") }; fails("سبب الإشعار") { p.issueNote(a, true, 10.0, " ", "") }
        p.payInvoice(p.invoices()[a]!!, 200.0, "cash", ""); val (c, w) = p.issueNote(a, true, 100.0, "نقص في البضاعة", "2025-03-01"); assertEquals("CN-0001", c); assertNull(w)
        assertEquals("paid", p.invoice(a).str("st"), "الدفعة والتخفيض يسددان الفاتورة"); val n = p.invoice(c); assertEquals(-100.0, n.num("t")); assertEquals(a, n.str("ref")); assertEquals("نقص في البضاعة", n.str("reason")); assertEquals("زبون الإشعار", n.str("rcv"))
        fails("أكبر من قيمة الفاتورة") { p.issueNote(a, true, 200.5, "خصم", "") }; assertEquals("CN-0002", p.issueNote(a, true, 50.0, "خصم", "").first); val (d, _) = p.issueNote(a, false, 40.0, "أجرة إضافية", ""); assertEquals("DN-0001", d)
        val l = Ledger(p.invoices(), Customers(p.kv("pst_cust").getValue("pst_cust"))); assertEquals(3, l.notesOf(a).size); assertEquals(150.0, l.creditOf(a)); assertEquals(40.0, l.remaining(l.invoices[d]!!)); fails("إشعارات") { p.voidInvoice(a) }; fails("الصادرة فقط") { p.issueNote(d, true, 5.0, "خصم", "") }
        p.payInvoice(l.invoices[d]!!, 40.0, "cash", ""); assertEquals("paid", p.invoice(d).str("st")); p.voidInvoice(c); assertEquals("partial", p.invoice(a).str("st"), "إلغاء الإشعار يعيد المبلغ على الفاتورة"); assertEquals(50.0, Ledger(p.invoices(), Customers(emptyMap())).creditOf(a))
        // موظف فواتير لا يملك الوصولات: حالة الفاتورة تُحدَّث أيضاً
        p.saveUser(doc("name" to "سارة", "user" to "sara", "perms" to listOf("inv", "inv_cancel"), "admin" to false), "123456", UserRules(p.users(), ses!!.user)); val b = sent("زبون ثان", "80"); enter("sara", "123456")
        val (z, zw) = p.issueNote(b, true, 80.0, "إلغاء الشحن", ""); assertNull(zw); assertEquals("paid", p.invoice(b).str("st")); p.voidInvoice(z); assertEquals("sent", p.invoice(b).str("st")); enter("boss", "secret")
        val full = p.fullReceipts(p.receipts(), emptyMap()); assertEquals(p.receipts().keys, full.keys); assertTrue(full.values.none { it.str("type").isEmpty() }); val k = full.keys.first(); assertEquals("محفوظ", p.fullReceipts(p.receipts(), full + (k to full.getValue(k).with("notes" to "محفوظ"))).getValue(k).str("notes"), "ما لم يتغير لا يُجلب من جديد")
    }
}
