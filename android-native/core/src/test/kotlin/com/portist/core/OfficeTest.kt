package com.portist.core

import kotlin.test.*

class OfficeTest : WithServer() {
    private suspend fun ledger() = Ledger(p.invoices(), Customers(p.kv("pst_cust").getValue("pst_cust")))
    private fun inv(rcv: String, amount: String, cur: String = "$") = blankInvoice(cur).with("rcv" to rcv, "rows" to listOf(doc("name" to "شحن", "w" to "10", "ship" to amount), EMPTY))
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun delivered(cust: String, freight: String = "1000"): Doc {
        val s = p.saveCargo(p.createShipment(doc("cur" to "$", "freight" to freight)), doc("id" to newId("c"), "cust" to cust, "pk" to "4", "cbm" to "2", "kg" to "50", "goods" to "أقمشة", "dl" to emptyList<Doc>()))
        return p.deliver(s, cargoOf(s)[0].str("id"), DeliveryInput(4.0, "2025-02-01", "أحمد", "", ""), "").first
    }

    @Test fun `invoice from draft to void`() = boss {
        val a = p.saveInvoice(inv("زبون جديد", "150.5").with("rphone" to "0555", "raddr" to "عدن")); val code = a.invoice.str("code")
        assertNull(a.note); assertEquals("draft", p.invoices()[code]!!.str("st")); assertEquals(150.5, p.invoices()[code]!!.num("t")); assertEquals(1, p.invoice(code).docs("rows").size)
        val c = ledger(); val cust = Customers(p.kv("pst_cust").getValue("pst_cust")).find("زبون جديد")!!
        assertEquals("0555", cust.str("phone")); assertEquals("عدن", cust.str("addr")); assertEquals(cust.str("code"), p.invoice(code).str("cref")); assertEquals("150.5", p.kv("pst_prod").getValue("pst_prod").getValue("شحن").str("ship")); assertEquals(0.0, c.remaining(p.invoice(code)))

        val open = p.invoice(code); val b = p.saveInvoice(open.with("notes" to "أول"))
        assertFailsWith<ConflictException> { p.saveInvoice(open.with("notes" to "قديم")) }
        assertEquals("أول", p.invoice(code).str("notes")); assertEquals("sent", p.issueInvoice(code).str("st")); assertTrue(b.invoice.long("ver") > open.long("ver"))
        fails("المسودات فقط") { p.deleteDraft(code) }

        // تعديل فاتورة عليها دفعة يعيد حساب حالتها ولا يمسّ المدفوع
        p.payInvoice(p.invoices()[code]!!, 100.0, "cash", "", ledger(), emptyMap(), "")
        fails("دفعات") { p.voidInvoice(code) }
        val u = p.unlockInvoice(code); assertTrue(u.long("ul") > 0)
        fails("أكبر من الإجمالي") { p.saveInvoice(u.with("rows" to listOf(doc("name" to "شحن", "ship" to "50")))) }
        val z = p.saveInvoice(u.with("rows" to listOf(doc("name" to "شحن", "ship" to "100")))).invoice
        assertEquals("paid", z.str("st")); assertEquals(100.0, z.num("pd")); assertEquals("paid", p.invoices()[code]!!.str("st")); assertEquals(1, p.invoice(code).strs("rcs").size)

        val v = p.saveInvoice(inv("زبون جديد", "20"), "sent").invoice.str("code"); p.voidInvoice(v); assertEquals("void", p.invoices()[v]!!.str("st"))
        val x = p.saveInvoice(copyInvoice(p.invoice(v))).invoice; assertEquals("draft", x.str("st")); assertNotEquals(v, x.str("code")); p.deleteDraft(x.str("code")); assertNull(p.invoices()[x.str("code")])
        fails("مسجّل للعميل") { p.saveInvoice(inv("اسم آخر", "5").with("cref" to cust.str("code"))) }
        fails("المستلم") { p.saveInvoice(inv(" ", "5")) }; fails("بنداً") { p.saveInvoice(blankInvoice("$").with("rcv" to "س")) }; fails("سالب") { p.saveInvoice(inv("س", "-5")) }
    }

    @Test fun `typed commas are decimals where they must be`() {
        assertEquals("0.025", typed("0,025")); assertEquals("0.5", typed("٠,5")); assertEquals("1,250", typed("1,250")); assertEquals(1250.0, parseNum(typed("1,250"))); assertEquals("1.085", typed("1,085", true)); assertEquals("0.", typed("0,")); assertEquals("-0.125", typed("-0,125")); assertEquals("1,234.5", typed("1,234.5", true)); assertEquals("12,5", typed("12,5"))
        assertEquals("\u20660.13 $\u2069", money(0.125, "$")); assertEquals("\u20660.00\u2069", money(-0.001, "")) // العرض يقرّب كما يقرّب الإجمالي
    }

    @Test fun `retrying a cost does not add it twice`() = boss {
        val code = delivered("زبون الإعادة").str("code"); val x = doc("nid" to newId("k"), "type" to "نقل داخلي", "amt" to "50", "cur" to "$", "cid" to "")
        p.saveCost(code, x, "$", null, "2025-02-02"); val s = p.saveCost(code, x, "$", null, "2025-02-02")!!; assertEquals(1, costsOf(s).size); assertFalse("nid" in costsOf(s)[0])
    }

    @Test fun `quote becomes an invoice once`() = boss {
        val q = p.saveQuote(blankQuote(p.quotes(), "€").with("cu" to "زبون العروض", "disc" to "10", "taxp" to "20", "ref" to "مرجع", "lines" to listOf(doc("n" to "نقل", "q" to "2", "u" to "طن", "p" to "100"), blankLine())), null)
        assertEquals("QT-0001", q.str("code")); assertEquals(228.0, q.num("t")); assertEquals(1, q.docs("lines").size)
        val q2 = p.saveQuote(q.with("st" to "sent"), q); fails("جهاز آخر") { p.saveQuote(q.with("notes" to "x"), q.with("ts" to 1)) }
        assertEquals("QT-0002", p.saveQuote(blankQuote(emptyMap(), "$").with("cu" to "س", "lines" to listOf(doc("n" to "أ", "q" to "1", "p" to "5"))), null).str("code"))
        val code = p.convertQuote(q2.str("id")); val i = p.invoice(code)
        assertEquals(228.0, i.num("t")); assertEquals("€", i.str("cur")); assertEquals("draft", i.str("st")); assertEquals("نقل (طن)", i.docs("rows")[0].str("name")); assertEquals(3, i.docs("rows").size)
        val n = p.quotes()[q2.str("id")]!!; assertEquals(code, n.str("inv")); assertEquals("accepted", n.str("st"))
        fails("حُوّل") { p.convertQuote(q2.str("id")) }
        p.deleteQuote(n); assertNull(p.quotes()[q2.str("id")])
        fails("الخصم أكبر") { p.saveQuote(blankQuote(emptyMap(), "$").with("cu" to "س", "disc" to "9", "lines" to listOf(doc("n" to "أ", "q" to "1", "p" to "5"))), null) }
    }

    @Test fun `costs, posting and reopening`() = boss {
        val sh = delivered("زبون الترحيل"); val code = sh.str("code"); val cid = cargoOf(sh)[0].str("id")
        fun line(vararg x: Pair<String, Any?>) = doc("type" to COST_TYPES[1], "date" to "2025-02-01", "amt" to "300", "cur" to "$", "cid" to "").with(*x)
        fails("سعر الصرف") { p.saveCost(code, line("cur" to "₺"), "$", null, "2025-02-01") }
        p.saveCost(code, line("sup" to "المخلّص"), "$", null, "2025-02-01"); p.saveCost(code, line("cur" to "₺", "fx" to "0,05", "amt" to "2000", "cid" to cid), "$", true, "2025-02-02")
        var s = p.shipments()[code]!!; val (a, b) = s.docs("costs"); assertEquals(300.0, costLeft(a)); assertTrue(b.bool("pd")); assertEquals("0.05", b.str("fx")); assertEquals("2025-02-02", b.str("pdDate"))
        p.payCost(code, a.str("id"), 100.0, "2025-02-03", "عربون"); fails("المتبقي") { p.payCost(code, a.str("id"), 201.0, "2025-02-03", "") }
        p.saveCost(code, p.shipments()[code]!!.docs("costs")[0].with("amt" to "350"), "$", null, ""); s = p.shipments()[code]!!; assertEquals(250.0, costLeft(s.docs("costs")[0]))
        p.unpayCost(code, b.str("id")); assertFalse(p.shipments()[code]!!.docs("costs")[1].bool("pd")); p.saveAllocation(code, "pk"); assertEquals("pk", finSetup(p.shipments()[code]!!).alloc)

        // فاتورة بعملة أخرى تمنع الترحيل حتى يُكتب سعرها
        val i = p.saveInvoice(invoiceForCargo(p.shipments()[code]!!, cargoOf(s)[0], Customers(emptyMap()), "$").with("cur" to "€")).invoice.str("code"); assertEquals(1000.0, p.invoice(i).num("t")); assertEquals(cid, p.invoice(i).str("cons"))
        fails("مسودة") { p.postShipment(code) }; p.issueInvoice(i); fails("سعر صرف") { p.postShipment(code) }; p.saveInvoiceRate(code, i, 1.1)
        val f = finance(p.shipments()[code]!!, ledger(), "inv"); assertEquals(1100.0, f.total.inv); assertEquals(1450.0, f.total.cost); assertTrue(f.autoFreight)

        val posted = p.postShipment(code); assertTrue(closed(p.shipments()[code]!!)); val fc = p.shipments()[code]!!.obj("fc"); assertEquals(1100.0, fc.num("inv")); assertEquals(1450.0, fc.num("cost")); assertEquals(listOf(i), fc.strs("invs")); assertEquals("fs", posted.docs("hist").last().str("st"))
        fails("مُرحَّلة") { p.saveCost(code, line(), "$", null, "") }; fails("مُرحَّلة") { p.voidInvoice(i) }; fails("مُرحَّلة") { p.saveAllocation(code, "eq") }
        p.payCost(code, a.str("id"), 250.0, "2025-02-05", ""); assertTrue(p.shipments()[code]!!.docs("costs")[0].bool("pd"))
        p.payInvoice(p.saveInvoice(p.unlockInvoice(i).with("notes" to "ملاحظة")).invoice.let { p.invoices()[i]!!.with("ship" to "") }, 50.0, "cash", "", ledger(), emptyMap(), "")

        api.call("usave", "user" to userDoc("u5", "poster", "post12", false, listOf("post", "ship"))); enter("poster", "post12")
        assertTrue(p.shipments()[code]!!["costs"] == null); fails("للمدير") { p.reopenShipment(code) }; enter("boss", "secret")
        val r = p.reopenShipment(code); assertFalse(posted(p.shipments()[code]!!)); assertEquals(1, r.docs("reopen").size); assertEquals(2, p.shipments()[code]!!.docs("costs").size)
        fails("مرتبطة بفواتير") { p.deleteShipment(code) }
        val e = p.createShipment(doc("cur" to "$")).str("code"); fails("بعد تسليمها") { p.postShipment(e) }; p.deleteShipment(e); assertNull(p.shipments()[e])
    }

    @Test fun `cost on an invoice without a shipment`() = boss {
        val i = p.saveInvoice(inv("زبون التكاليف", "80"), "sent").invoice.str("code")
        p.saveCost("inv:$i", doc("type" to "أخرى", "amt" to "30", "date" to "2025-01-01"), "$", null, ""); val x = p.kv("pst_icost").getValue("pst_icost").values.single { it.str("inv") == i }
        p.payCost("inv:$i", x.str("id"), 30.0, "2025-01-02", ""); assertTrue(p.kv("pst_icost").getValue("pst_icost").getValue(x.str("id")).bool("pd"))
        p.deleteCost("inv:$i", x.str("id")); assertNull(p.kv("pst_icost").getValue("pst_icost")[x.str("id")])
    }

    @Test fun `users and passwords`() = boss {
        val r = UserRules(p.users(), ses!!.user); val base = doc("name" to "سارة", "user" to "sara", "perms" to listOf("inv"), "admin" to false)
        fails("كلمة سر") { p.saveUser(base, "", r) }; fails("6 أحرف") { p.saveUser(base, "123", r) }; fails("مستخدم") { p.saveUser(base.with("user" to "BOSS"), "123456", r) }
        assertNull(p.saveUser(base, "123456", r)); val sara = p.users().first { it.str("user") == "sara" }; assertNull(sara["hash"])
        enter("sara", "123456"); assertTrue(ses!!.user.can("inv")); assertFalse(ses!!.user.can("cost"))
        fails("الحالية") { p.changePassword("bad", "abcdef") }; val tok = p.changePassword("123456", "abcdef"); ses = ses!!.copy(token = tok); p.invoices(); enter("sara", "abcdef")
        enter("boss", "secret"); val r2 = UserRules(p.users(), ses!!.user)
        p.saveUser(sara.with("perms" to listOf("inv", "cost"), "name" to "سارة 2"), "", r2); enter("sara", "abcdef"); assertTrue(ses!!.user.can("cost")); assertEquals("سارة 2", ses!!.user.name)
        enter("boss", "secret"); val me = p.users().first { it.str("user") == "boss" }; assertTrue(r2.lastAdmin(me)); assertFalse(r2.canDelete(me)); fails("آخر مدير") { p.saveUser(me.with("admin" to false), "", r2) }
        assertNotNull(p.saveUser(me.with("name" to "المدير"), "", r2)); p.saveUser(sara.with("active" to false), "", r2); assertFailsWith<ApiException> { enter("sara", "abcdef") }
        enter("boss", "secret"); p.saveUser(doc("name" to "زبون", "user" to "cust1", "role" to "cust", "custIds" to listOf("k1"), "fin" to true, "perms" to listOf("inv")), "123456", r2)
        p.users().first { it.str("user") == "cust1" }.let { assertEquals(emptyList(), it.strs("perms")); assertEquals(listOf("k1"), it.strs("custIds")) }
        p.deleteUser(sara); assertTrue(p.users().none { it.str("user") == "sara" }); assertTrue(p.activity().any { it.str("a") == "حذف مستخدم" })
    }

    @Test fun `settings`() = boss {
        val c0 = Currencies(p.kv("pst_curr").getValue("pst_curr")); assertFalse(c0.stored); assertEquals("$", c0.active.first())
        p.saveCurrency(c0.all.getValue("€").with("rate" to "1,08"), c0); val c = Currencies(p.kv("pst_curr").getValue("pst_curr")); assertEquals(10, c.all.size); assertEquals(1.08, c.rate("€", "$")); assertEquals(0.9259259259, c.rate("$", "€")); assertEquals(0.0, c.rate("₺", "$"))
        fails("موجود") { p.saveCurrency(doc("tok" to "€", "ar" to "يورو"), c) }; p.saveCurrency(doc("tok" to "﷼", "ar" to "ريال", "on" to 1), c); p.saveCurrency(c.all.getValue("£").with("on" to 0), c)
        Currencies(p.kv("pst_curr").getValue("pst_curr")).let { assertEquals("﷼", it.active.last()); assertFalse("£" in it.active) }
        p.savePolicy("inv"); p.saveFooter("سطر"); assertEquals(mapOf("pst_revpol" to "inv", "pst_foot" to "سطر"), p.scalars("pst_revpol", "pst_foot")); p.takeSnapshot(); assertEquals("manual", p.snapshots().first().str("kind"))
        enter("driver", "drive1"); fails("صلاحية") { p.savePolicy("cash") }; fails("صلاحية") { p.saveCurrency(c.all.getValue("€"), c) }
    }

    @Test fun `account collects receipts written under another name`() = boss {
        val a = p.saveInvoice(inv("زبون الكشف", "300"), "sent").invoice.str("code"); val b = p.saveInvoice(inv("زبون الكشف", "200"), "sent").invoice.str("code"); p.saveInvoice(inv("زبون آخر", "90"), "sent")
        val own = p.payInvoice(p.invoices()[a]!!, 120.0, "transfer", "", ledger(), emptyMap(), "")
        val odd = p.payInvoice(p.invoices()[b]!!, 50.0, "cash", "", ledger(), emptyMap(), "")   // وصل باسم من دفع وليس باسم العميل
        val r = p.receipt(odd); api.call("rsave", "code" to odd, "d" to r.with("from" to "أخو الزبون", "rcv" to "أخو الزبون"), "bv" to r.long("ver"))
        val cs = Customers(p.kv("pst_cust").getValue("pst_cust")); val c = cs.find("زبون الكشف")!!; val x = p.account(c, p.invoices().values, p.receipts(), emptyList(), cs)
        assertEquals(setOf(a, b), x.invoices.map { it.str("code") }.toSet()); assertEquals(setOf(own, odd), x.receipts.map { it.str("code") }.toSet()); assertEquals(330.0, balances(x).getValue("$").due)
        assertEquals(330.0, movements(x, "$", Lang("ar")).last().balance); assertTrue(movements(x, "$", Lang("ar")).none { "بدون وصل" in it.desc })
    }
}
