package com.portist.core

import kotlin.test.*

/** عمليات السجلات على خادم المشروع نفسه */
class RecordsTest : WithServer() {
    private suspend fun customers() = Customers(p.kv("pst_cust")["pst_cust"]!!)
    private suspend fun ship(code: String) = p.shipments().getValue(code)
    private suspend fun cust(name: String, code: String = "") = customers().find(name) ?: p.saveCustomer(doc("name" to name, "code" to code, "phone" to "", "addr" to "", "notes" to "", "aliases" to emptyList<String>()), customers())
    private suspend fun shipWith(vararg cargo: Doc, head: Doc = doc("cur" to "$")): Doc { var s = p.createShipment(head); for (c in cargo) s = p.saveCargo(s, c); return s }
    private fun cargo(id: String, name: String, vararg more: Pair<String, Any?>) = JsonMerge(doc("id" to id, "cust" to name, "goods" to "أقمشة", "pk" to "10", "cbm" to "2", "kg" to "50", "sm" to "", "inv" to "", "dl" to emptyList<Doc>()), doc(*more))
    private fun cost(sup: String, amt: String) = doc("type" to COST_TYPES[1], "sup" to sup, "amt" to amt, "cur" to "$", "date" to "2025-05-01")
    private suspend fun invoice(name: String, vararg more: Pair<String, Any?>) = p.saveInvoice(JsonMerge(doc("rcv" to name, "date" to "2025-05-01", "cur" to "$", "cols" to quickColumns(), "rows" to listOf(doc("name" to "شحن", "qty" to "1", "unit" to "100"))), doc(*more)), "sent").invoice

    @Test fun `supplier settled in one go, one payment removed, freight becomes a line`() = boss {
        cust("عميل المورد"); val a = shipWith(cargo("a1", "عميل المورد"), head = doc("cur" to "$", "freight" to "900")).str("code"); val b = shipWith(cargo("b1", "عميل المورد")).str("code"); val inv = invoice("عميل المورد").str("code")
        p.saveCost(a, cost("ميناء", "100"), "$", false, ""); p.saveCost(a, cost("ميناء", "40"), "$", true, "2025-05-02"); p.saveCost(a, cost("غيره", "70"), "$", false, ""); p.saveCost(b, cost("ميناء ", "60"), "$", false, ""); p.saveCost("inv:$inv", cost("ميناء", "30"), "$", false, "")
        val part = ship(b).docs("costs").single(); p.payCost(b, part.str("id"), 25.0, "2025-05-03", "أولى")
        suspend fun all() = costsAt(p.shipments().values, p.kv("pst_icost")["pst_icost"]!!, p.invoices())
        assertEquals(3, p.settleSupplier("ميناء", all(), "2025-06-01")); assertEquals(0, p.settleSupplier("ميناء", all(), "2025-06-01"))
        all().forEach { x -> if (x.x.str("sup").trim() == "ميناء") { assertEquals(0.0, costLeft(x.x)); assertTrue(x.x.bool("pd")) } else assertEquals(70.0, costLeft(x.x)) }
        val pays = ship(b).docs("costs").single().docs("pays"); assertEquals(listOf("25", "35"), pays.map { it.str("amt") }); assertEquals("2025-05-02", ship(a).docs("costs")[1].str("pdDate"))
        p.deletePayment(b, part.str("id"), pays[0].str("id")); ship(b).docs("costs").single().let { assertEquals(25.0, costLeft(it)); assertFalse(it.bool("pd")) }; assertFailsWith<ApiException> { p.deletePayment(b, part.str("id"), pays[0].str("id")) }

        assertTrue(freightIsAuto(ship(a))); val f0 = finance(ship(a), Ledger(p.invoices(), customers()), ""); p.freightToCost(a); assertFalse(freightIsAuto(ship(a))); val line = ship(a).docs("costs").last(); assertEquals("900", line.str("amt")); assertEquals(COST_TYPES[0], line.str("type"))
        assertEquals(f0.total.cost, finance(ship(a), Ledger(p.invoices(), customers()), "").total.cost); assertFailsWith<ApiException> { p.freightToCost(a) }; assertFailsWith<ApiException> { p.freightToCost(b) }
        p.saveInvoiceRate(a, inv, 1.5); p.saveInvoiceEqual(a, inv, 3200.0); finSetup(ship(a)).let { assertEquals("3200", it.equals.str(inv)); assertEquals("", it.rates.str(inv)) }; p.saveInvoiceRate(a, inv, 2.0); assertEquals("", finSetup(ship(a)).equals.str(inv))
    }
    @Test fun `invoice links are confirmed without touching the invoice`() = boss {
        cust("عميل الربط"); cust("متكرر"); val sh = shipWith(cargo("l1", "عميل الربط"), cargo("l2", "متكرر"), cargo("l3", "متكرر", "goods" to "أثاث")).str("code")
        val one = invoice("عميل الربط", "ship" to sh).str("code"); val two = invoice("متكرر", "ship" to sh).str("code"); val none = invoice("عميل المورد", "ship" to sh).str("code"); val lost = invoice("متكرر", "ship" to sh, "cons" to "gone").str("code"); p.payInvoice(p.invoice(one).with("code" to one), 100.0, "cash", "")
        suspend fun cases() = linkCases(p.shipments(), Ledger(p.invoices(), customers())).filter { it.invoice.str("code") in setOf(one, two, none, lost) }.associate { it.invoice.str("code") to it }
        val c = cases(); assertEquals(mapOf(one to LinkIssue.NAME, two to LinkIssue.MANY, none to LinkIssue.NONE, lost to LinkIssue.LOST), c.mapValues { it.value.issue }); val before = p.invoice(one)
        assertEquals(1, p.confirmLinks(listOf(c.getValue(one)))); p.linkInvoice(two, sh, "l3"); val now = p.invoice(one); assertEquals("l1", now.str("cons")); assertEquals("paid", now.str("st"))
        assertEquals(before.without("ver", "ts", "cons"), now.without("ver", "ts", "cons")); assertEquals(setOf(none, lost), cases().keys); assertEquals(listOf(two), Ledger(p.invoices(), customers()).ofCargo(ship(sh), cargoOf(ship(sh))[2]).map { it.str("code") }.filter { it == two })
    }
    @Test fun `warehouse load amounts and removal`() = boss {
        cust("عميل المستودع", "WM-1"); suspend fun load(vararg more: Pair<String, Any?>) = p.saveLoad(JsonMerge(doc("cu" to "عميل المستودع", "rcN" to "سالم", "lines" to listOf(doc("n" to "3"))), doc(*more)), customers(), p.kv("pst_wh")["pst_wh"]!!)
        val a = load().str("id"); val b = load("pr" to "50").str("id"); p.addPhoto("WH", a, "x.jpg", "AAAA", "AAAA"); p.addPhoto("WH", b, "y.jpg", "AAAA", "AAAA")
        val sh = p.loadIntoShipment(p.kv("pst_wh")["pst_wh"]!!.getValue(b), p.createShipment(doc("cur" to "$"))).str("code")
        assertFailsWith<ApiException> { p.deleteLoad(b) }.let { assertTrue(sh in it.message!!) }; p.deleteLoad(a); assertNull(p.kv("pst_wh")["pst_wh"]!![a]); assertTrue(p.photos("WH").none { it.cid == a }); assertEquals(1, p.photos(sh).size); p.deleteLoad(a)
        assertFailsWith<ApiException> { p.saveLoadAmounts(b, "50", "60", "$") }; assertFailsWith<ApiException> { p.saveLoadAmounts(b, "", "60", "$") }
        p.saveLoadAmounts(b, "80,5", "80.5", "€"); p.kv("pst_wh")["pst_wh"]!!.getValue(b).let { assertEquals(80.5, it.num("pr")); assertEquals(80.5, it.num("pd")); assertEquals("€", it.str("pcu")); assertEquals(sh, it.str("ship")); assertEquals(3.0, it.num("pk")) }
        assertFailsWith<ApiException> { p.deleteCustomer(cust("عميل المستودع").str("id")) }
    }
    @Test fun `customers are removed, coded and remember their receivers`() = boss {
        val id = cust("عميل عابر").str("id"); p.rememberReceiver("عميل عابر", Receiver("أحمد", "0555", "", "")); p.rememberReceiver("عميل عابر", Receiver(" احمد", "", "عدن", "")); p.rememberReceiver("لا أحد", Receiver("x")); assertEquals(listOf(Receiver("أحمد", "0555", "عدن")), receiversOf(customers().all[id]))
        val sh = shipWith(cargo("z1", "عميل عابر")); assertFailsWith<ApiException> { p.deleteCustomer(id) }; p.removeCargo(sh, "z1"); p.deleteCustomer(id); assertNull(customers().all[id]); p.deleteCustomer(id)
        api.call("kvput", "ops" to listOf(3, 1, 2).map { op("pst_cust", "old$it", doc("id" to "old$it", "name" to "قديم $it", "ts" to it)) } + op("pst_cust", "hi", doc("id" to "hi", "name" to "أعلى", "code" to "c-0040", "ts" to 9)))
        assertEquals(3, p.generateCodes()); assertEquals(listOf("C-0041", "C-0042", "C-0043"), (1..3).map { customers().all.getValue("old$it").str("code") }); assertEquals(0, p.generateCodes())
    }
    @Test fun `stage dates and printed invoice check`() = boss {
        cust("عميل عام"); var sh = shipWith(cargo("s1", "عميل عام")); sh = p.moveStage(sh, Stage.TRANSIT, "2025-03-10"); sh = p.moveStage(sh, Stage.ARRIVED, "2025-03-20"); sh = p.saveStageDate(sh, Stage.LOADED, "2025-03-01"); assertNull(outOfOrder(sh)); assertEquals("ar", rawStage(ship(sh.str("code"))))
        sh = p.saveStageDate(sh, Stage.ARRIVED, "2025-03-05"); assertEquals(Stage.ARRIVED, outOfOrder(sh)); assertEquals(3, ship(sh.str("code")).docs("hist").size); assertFailsWith<ApiException> { p.saveStageDate(sh, Stage.ARRIVED, "") }
        val i = invoice("عميل عام"); val code = i.str("code"); val qr = qrOf(code, "2025-05-01", 100.0, "$"); assertEquals(Seal.SAME, p.verify("$qr\n").seal); assertEquals(code, p.verify(qr).invoice!!.str("code"))
        assertEquals(Seal.DIFFERENT, p.verify(qr.replace("100.00", "900.00")).seal); assertEquals(Seal.DIFFERENT, p.verify(qr.replace("05-01", "06-01")).seal); assertEquals(Seal.MISSING, p.verify(qrOf("PST-9999", "2025-05-01", 1.0, "$")).seal); assertEquals(Seal.BAD, p.verify("https://example.com").seal)
        p.saveInvoice(p.unlockInvoice(code).with("rows" to listOf(doc("name" to "شحن", "qty" to "2", "unit" to "100")))); assertEquals(Seal.DIFFERENT, p.verify(qr).seal)
    }
    @Test fun `a driver cannot touch any of it`() = boss {
        val c = cust("عميل عام"); enter("driver", "drive1")
        assertFailsWith<ApiException> { p.linkInvoice("PST-0001", "", "") }; assertFailsWith<ApiException> { p.deleteCustomer(c.str("id")) }
        enter("boss", "secret"); assertNotNull(customers().all[c.str("id")])
    }
}
