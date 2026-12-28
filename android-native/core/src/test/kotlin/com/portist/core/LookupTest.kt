package com.portist.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** «ما يحتاج إجراء» والبحث ومراجعة الربط والأسماء القريبة مقارنةً بدوال الموقع نفسها */
class LookupTest : WithSite(9107) {
    private val boss = User("u", "boss", "boss", true, "", emptySet())
    private fun cash(n: Int, w: Doc) = List(rnd.nextInt(5)) { k -> val a = amt(900); "cod$k" to doc("id" to "cod$k", "ship" to "SH-${rnd.nextInt(3)}", "cust" to pick(*names.toTypedArray()), "amt" to a, "cur" to pick("$", "₺"), "holder" to pick("car", "staff"), "car" to pick("", "أبو سعيد"), "by" to pick("", "ماجد"), "rc" to pick("", "RC-0001", "RC-0002", "RC-0003"), "ts" to n, "rems" to if (rnd.nextBoolean()) listOf(doc("net" to pick(a, r2(a / 2)), "fee" to 0)) else emptyList<Doc>()) }.toMap().let { w.with("pst_cod" to it) }
        .let { it.with("pst_inv" to it.obj("pst_inv").mapValues { (_, i) -> if (rnd.nextBoolean()) (i as Doc).with("due" to day()) else i }, "pst_ship" to it.obj("pst_ship").mapValues { (_, h) -> if (rnd.nextBoolean()) (h as Doc).with("costs" to listOf(doc("id" to "k", "type" to "أخرى", "amt" to pick("0", "50"), "cur" to pick("", "₺"), "pd" to rnd.nextBoolean()))) else h }) }

    /** مستندات مطلوبة: في المستودع وفي الشحنات، ومنها ما حُذف مكانه */
    private fun papers(w: Doc): Doc { val cons = w.rows("pst_ship").values.flatMap { h -> cargoOf(h).map { h.str("code") to it.str("id") } }
        return w.with("pst_wh" to mapOf("w1" to doc("id" to "w1", "cu" to "شركة النور", "code" to "C-0001-001")), "miss" to List(rnd.nextInt(4)) { (cons + listOf("SH-0" to "", "SH-1" to "", "SH-9" to "", "SH-0" to "zz", "WH" to "w1", "WH" to "w9")).random(rnd).let { (s, c) -> Missing(s, c, AttachKind.asked.shuffled(rnd).take(rnd.nextInt(1, 4))) } }.distinctBy { it.ship + it.cid }.map { it.toDoc() }) }

    @Test fun `what needs action is the same list`() {
        val worlds = List(300) { papers(cash(it, world(it))) }; val res = site(worlds.map { doc("kind" to "todo", "db" to it) }); val seen = HashSet<Todo>()
        worlds.zip(res).forEachIndexed { n, (w, r) ->
            val l = Ledger(w.rows("pst_inv"), Customers(customers)); val got = todo(boss, w.rows("pst_ship").values, l, w.rows("pst_cod").values, w.rows("pst_rc"), w.str("today"), w.docs("miss").map(Missing::of), w.obj("pst_wh").mapValues { it.value as Doc }); seen += got.keys
            fun key(t: Todo, i: TodoItem) = when (t) { Todo.CASH -> "cod:"; Todo.OVERDUE, Todo.DRAFT -> "inv:"; Todo.PAPERS -> "dc:"; else -> "ship:" } + i.id
            // الترتيب بين متساويي التاريخ لا يهم
            assertEquals(r.jsonArray.filter { "نسخة" !in it.jsonArray[0].jsonPrimitive.content }.map { it.jsonArray[1].jsonArray.map { x -> x.jsonPrimitive.content }.sorted() }.filter { it.isNotEmpty() }.toSet(), got.map { (t, x) -> x.map { key(t, it) }.sorted() }.toSet(), "world $n")
        }
        assertEquals(Todo.entries.toSet(), seen)
        val w = worlds.first { it.rows("pst_inv").isNotEmpty() }; val none = User("x", "x", "x", false, "", setOf("deliver"))
        assertTrue(todo(none, w.rows("pst_ship").values, Ledger(w.rows("pst_inv"), Customers(customers)), emptyList(), emptyMap(), w.str("today")).keys.all { it == Todo.ARRIVED })
    }
    @Test fun `search finds everything the site finds`() {
        val worlds = List(300) { world(it) }; val qs = worlds.map { pick("النور", "امل", "PST-000", "sh-1", "RC", "BL77", "اقمشه", "555", "zz", "MSKU", "الأمل") }; var n = 0
        site(worlds.zip(qs) { w, q -> doc("kind" to "find", "q" to q, "db" to w) }).zip(worlds.zip(qs)).forEach { (r, c) ->
            val s = Shelf(c.first.rows("pst_ship"), emptyMap(), c.first.rows("pst_inv"), c.first.rows("pst_rc"), customers); val kinds = mapOf("sh" to Record.SHIPMENT, "iv" to Record.INVOICE, "rc" to Record.RECEIPT, "cu" to Record.CUSTOMER)
            for (h in r.jsonArray) { val (k, id) = h.jsonArray.map { it.jsonPrimitive.content }; n++; assertTrue(s.find(kinds.getValue(k), c.second, 99).any { it.id == id }, "${c.second}: $k $id") }
            if (r.jsonArray.isEmpty()) assertTrue(Record.entries.all { s.find(it, c.second, 9).isEmpty() }, c.second)
        }
        assertTrue(n > 300); assertEquals(1, Shelf(emptyMap(), mapOf("w" to doc("code" to "C-1-001", "cu" to "x")), emptyMap(), emptyMap(), emptyMap()).find(Record.LOAD, "c-1", 5).size)
    }
    @Test fun `invoices whose link needs a look`() {
        val worlds = List(300) { world(it) }.map { w -> w.with("pst_inv" to w.obj("pst_inv").mapValues { (_, i) -> if (rnd.nextInt(8) == 0) (i as Doc).with("cons" to "gone") else i }) }; val seen = HashSet<LinkIssue>()
        site(worlds.map { doc("kind" to "links2", "db" to it) }).zip(worlds).forEachIndexed { n, (r, w) ->
            val got = linkCases(w.rows("pst_ship"), Ledger(w.rows("pst_inv"), Customers(customers))); seen += got.map { it.issue }; fun pairs(k: String) = r.jsonObject.getValue(k).jsonArray.map { it.jsonArray.map { x -> x.jsonPrimitive.content } }.toSet()
            assertEquals(pairs("a"), got.filter { it.issue == LinkIssue.NAME }.map { listOf(it.invoice.str("code"), it.cargo!!.str("id")) }.toSet(), "world $n")
            assertEquals(pairs("b"), got.filter { it.issue != LinkIssue.NAME }.map { listOf(it.invoice.str("code"), mapOf(LinkIssue.LOST to "dangling", LinkIssue.MANY to "multi", LinkIssue.NONE to "none").getValue(it.issue)) }.toSet(), "world $n")
        }
        assertEquals(LinkIssue.entries.toSet(), seen)
    }
    @Test fun `similar names, receivers and stage order`() {
        val all = listOf("شركة النور للتجارة", "النور", "مؤسسة الأمل", "معرض السلام", "Al Noor Trading", "شركة البحر", "الأمين", "ابو خالد", "خالد منصور").mapIndexed { i, n -> "k$i" to doc("id" to "k$i", "name" to n) }.toMap(); val v = listOf("النورر", "شركة النور", "الامل", "سلام", "al nor trading", "خالد", "شركة", "بحر", "ab", "الامين", "ليس هنا أبداً")
        val near = site(listOf(doc("kind" to "near", "v" to v, "db" to doc("pst_cust" to all))))[0].jsonArray.map { l -> l.jsonArray.map { it.jsonPrimitive.content } }; assertEquals(near, v.map { n -> Customers(all).near(n).map { it.str("id") } }); assertTrue(near.count { it.isNotEmpty() } > 6)

        val adds = List(120) { doc("n" to pick("أحمد", "احمد ", "سالم", "علي", "", "Ali"), "p" to pick("", "0555", "0777"), "c" to pick("", "عدن", "صنعاء"), "a" to pick("", "شارع 1")) }
        val r = site(listOf(doc("kind" to "recv", "id" to "k1", "v" to adds, "db" to doc("pst_cust" to all))))[0].jsonArray.map { it as Doc }
        val mine = adds.fold(all.getValue("k1")) { c, o -> addReceiver(c, Receiver(o.str("n"), o.str("p"), o.str("c"), o.str("a"))) ?: c }; assertEquals(r.map { x -> listOf("n", "p", "c", "a").map(x::str) }, mine.docs("recv").map { x -> listOf("n", "p", "c", "a").map(x::str) }); assertEquals(3, r.size - 1)

        val ships = List(200) { doc("hist" to Stage.manual.filter { rnd.nextInt(4) > 0 }.map { doc("st" to it.key, "date" to "2025-0${rnd.nextInt(1, 4)}-01") }) }
        site(ships.map { doc("kind" to "order", "h" to it, "db" to EMPTY) }).zip(ships).forEach { (s, h) -> val bad = s.jsonArray.map { it.jsonPrimitive.content }; val o = outOfOrder(h); assertEquals(bad.isEmpty(), o == null); if (o != null) assertTrue(o.key in bad) }
    }

    @Test fun `all accounts at once`() {
        val cs = Customers(customers)
        repeat(200) { n -> val w = world(n); val inv = w.rows("pst_inv").values.map { if (rnd.nextInt(5) == 0) it.with("cref" to pick("C-01", "C-02", "x")) else it }; val all = accountsOf(cs, inv, w.rows("pst_rc").values, w.rows("pst_ship").values)
            customers.forEach { (id, c) -> val a = accountOf(c, inv, w.rows("pst_rc").values, w.rows("pst_ship").values, cs); val b = all.getValue(id)
                assertEquals(a.invoices, b.invoices); assertEquals(a.receipts, b.receipts); assertEquals(a.cargo.map { it.cargo }, b.cargo.map { it.cargo }) } }
    }

    @Test fun `sender and receiver fill only what is empty`() {
        val a = doc("name" to "النور", "phone" to "1", "addr" to "إسطنبول"); val b = doc("name" to "الأمل", "phone" to "", "addr" to "مرسين")
        val c = senderFrom(EMPTY, null, a); assertEquals(listOf("النور", "1", "إسطنبول"), listOf("snN", "snP", "snA").map(c::str))
        assertEquals("الأمل", senderFrom(c, a, b).str("snN")); assertEquals("", senderFrom(c, a, b).str("snP")); assertEquals("معمل", senderFrom(c.with("snN" to "معمل"), a, b).str("snN")); assertEquals(c, senderFrom(c, a, null))
assertEquals("معمل", senderFrom(doc("snN" to "معمل"), null, b).let { it.str("snN") + it.str("snA") })
        val w = senderFrom(doc("snP" to "1", "snA" to ""), a, b, true); assertEquals("", w.str("snP")); assertEquals("مرسين", w.str("snA")); assertEquals("", w.str("snN")); assertEquals("5", senderFrom(doc("snP" to "5"), a, b, true).str("snP"))
        val l = listOf(Receiver("سالم", "77", "عدن", "")); val r = fillReceiver(doc("rcN" to " سالم", "rcC" to "صنعاء"), l); assertEquals(listOf("77", "صنعاء", ""), listOf("rcP", "rcC", "rcA").map(r::str)); assertEquals(EMPTY, fillReceiver(EMPTY, l))
    }
}
