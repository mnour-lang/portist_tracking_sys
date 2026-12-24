package com.portist.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** يقارن نصوص الأوراق وأرقامها بما يرسمه الموقع نفسه من البيانات ذاتها */
class PaperTest : WithSite(11) {
    @Test fun `amount in words and document seal`() {
        val v = listOf(1.0, 2.0, 3.0, 10.0, 11.0, 12.5, 20.0, 21.0, 99.99, 100.0, 101.01, 200.0, 311.0, 1000.0, 2000.0, 3000.0, 11000.0, 15250.75, 100000.0, 999999.99, 1000000.0, 2000001.0, 3500000.5, 1234567890.12, 0.0, 0.5) + List(300) { amt(4000000) }
        for (cur in listOf("$", "€", "₺", "د.إ")) { val s = site(listOf(doc("kind" to "words", "v" to v, "cur" to cur)))[0].jsonArray; v.forEachIndexed { i, x -> same(html(s[i]), bare(amountWords(x, cur)), "$x $cur") } }
        val d = List(300) { doc("code" to "PST-${rnd.nextInt(9999)}", "date" to day(), "t" to pick(amt(), amt(900000), 0.0, 1.005, 2.675), "cur" to pick("$", "€", "₺", "ل.س")) }
        val h = site(listOf(doc("kind" to "hash", "v" to d)))[0].jsonArray; d.forEachIndexed { i, x -> assertEquals(h[i].jsonPrimitive.content, sealOf(x.str("code"), x.str("date"), x.num("t"), x.str("cur"))) }
        assertTrue(qrOf("PST-0001", "2025-01-02", 12.5, "$").startsWith("PORTIST|PST-0001|2025-01-02|12.50$|"))
    }

    @Test fun `customer statement`() {
        val cases = List(400) { n -> val g = pick(*langs); val w = world(n); doc("kind" to "account", "id" to pick("k1", "k2"), "lang" to g, "db" to if (g == "en" || g == "tr") w.with("pst_ship" to EMPTY) else w) }
        site(cases).forEachIndexed { i, s0 ->
            val s = s0.jsonObject; val db = cases[i].obj("db"); val cs = Customers(customers); val g = Lang(cases[i].str("lang")); val inv = db.rows("pst_inv")
            val a = accountOf(customers.getValue(cases[i].str("id")), inv.values, db.rows("pst_rc").values, db.rows("pst_ship").values, cs)
            assertEquals(s.strs("inv"), a.invoices.map { it.str("code") }, "فواتير $i"); assertEquals(s.strs("rc"), a.receipts.map { it.str("code") }, "وصولات $i")
            val m = balances(a); assertEquals(s.obj("sum").keys.toList(), m.keys.toList()); m.forEach { (k, b) -> assertEquals(s.obj("sum").obj(k).num("bal"), b.due, 1e-6, "رصيد $k في $i") }
            m.keys.forEachIndexed { k, cu -> val e = movements(a, cu, g); val o = s["led"]!!.jsonArray[k].jsonArray.map { it.jsonObject }; assertEquals(o.size, e.size); o.forEachIndexed { j, x -> assertEquals(listOf(x.str("date"), x.str("code")), listOf(e[j].date, e[j].code), "ترتيب $i"); assertEquals(x.num("bal"), e[j].balance, 1e-6, "رصيد الحركة $j في $i") } }
            same(html(s["html"]!!), bare(statementPaper(a, Ledger(inv, cs), db.str("today"), g).text()), "كشف $i ${g.key}")
        }
    }

    @Test fun `receipt, quotation and notes`() {
        val rc = List(250) { doc("kind" to "receipt", "lang" to pick(*langs), "d" to doc("no" to "RC-0007", "date" to day(), "from" to pick("شركة النور", "أحمد"), "phone" to pick("", "0555"), "type" to pick("money", "goods", "both"), "amt" to plain(amt()), "cur" to pick("$", "€", "₺"), "method" to pick("cash", "transfer", "cheque", "card", "sham"), "ref" to pick("", "TR-9"), "for" to pick("", "دفعة عن شحنة"), "inv" to pick("", "PST-0001, PST-0002"), "bl" to pick("", "BL1"), "emp" to pick("", "سامر"), "notes" to pick("", "لا شيء"), "why" to pick("", "خطأ"), "void" to pick(true, false),
            "items" to List(rnd.nextInt(3)) { doc("d" to "صنف", "q" to pick("", "3", "2.5"), "w" to pick("", "12"), "c" to pick("", "n"), "nt" to pick("", "", "مبلل")) })) }
        site(rc).forEachIndexed { i, s -> val d = rc[i].obj("d"); val g = Lang(rc[i].str("lang")); if (g.rtl || !d.bool("void")) same(html(s), bare(receiptPaper(d, g).text()), "وصل $i ${g.key}") }
        val q = List(250) { doc("kind" to "quote", "d" to doc("lang" to pick(*langs), "code" to "QT-0003", "date" to day(), "valid" to pick("", day()), "cu" to "شركة النور", "cc" to pick("", "C-1"), "ph" to pick("", "05"), "ml" to pick("", "a@b.c"), "tx" to pick("", "99"), "ad" to pick("", "مرسين"), "ref" to pick("", "بضاعة"), "cur" to pick("$", "₺"), "disc" to pick("", "10"), "taxp" to pick("", "18"), "notes" to pick("", "سطر\nوسطر"), "terms" to pick("", "نقداً"),
            "lines" to List(1 + rnd.nextInt(4)) { doc("n" to pick("بند", "شحن بحري", ""), "q" to pick("1", "2.5", ""), "u" to pick("", "م³"), "p" to pick("", plain(amt(300)))) })) }
        site(q).forEachIndexed { i, s -> val d = q[i].obj("d"); same(html(s), bare(quotePaper(d, Lang(d.str("lang"))).text()), "عرض $i") }
        val n = List(150) { val w = world(it); val cr = pick("cr", "db"); doc("kind" to "note", "lang" to pick(*langs), "db" to w, "d" to doc("code" to "CN-0001", "note" to cr, "ref" to "PST-0000", "refOff" to pick("", "88"), "date" to day(), "rcv" to "شركة النور", "ship" to pick("", "SH-1"), "reason" to "تلف", "cur" to "$", "t" to amt())) }
        site(n).forEachIndexed { i, s -> val inv = n[i].obj("db").rows("pst_inv"); same(html(s), bare(notePaper(n[i].obj("d"), inv["PST-0000"], Ledger(inv, Customers(customers)).creditOf("PST-0000"), Lang(n[i].str("lang"))).text()), "إشعار $i") }
    }

    @Test fun `delivery receipt, status sheet and messages`() {
        val w = List(200) { world(it) }; val at = w.flatMap { db -> db.rows("pst_ship").values.flatMap { h -> cargoOf(h).indices.map { Triple(db, h, it) } } }
        val dl = at.flatMap { (_, h, i) -> cargoOf(h)[i].docs("dl").indices.map { doc("kind" to "delivery", "h" to h, "i" to i, "j" to it) } }
        site(dl).forEachIndexed { k, s -> val c = cargoOf(dl[k].obj("h"))[dl[k].num("i").toInt()]; same(html(s), bare(deliveryPaper(dl[k].obj("h"), c, c.docs("dl")[dl[k].num("j").toInt()].str("no"), Lang("ar")).text()), "تسليم $k") }
        val st = at.map { (db, h, i) -> doc("kind" to "status", "h" to h, "i" to i, "db" to db) }
        site(st).forEachIndexed { k, s -> same(html(s), bare(statusPaper(st[k].obj("h"), cargoOf(st[k].obj("h"))[at[k].third], st[k].obj("db").str("today"), Lang("ar")).text()), "حالة $k") }
        val load = List(200) { doc("id" to "w1", "code" to "RY-1-001", "cu" to pick("النور", "غير معروف"), "cc" to pick("", "Z-9"), "rcN" to "سالم", "rcP" to pick("", "05"), "rcC" to pick("", "دبي"), "goods" to pick("", "أثاث"), "nt" to pick("", "حذر"), "ship" to pick("", "SH-1", "SH-2"), "pr" to pick("", "100"), "pd" to pick("", "40", "100"), "lines" to List(1 + rnd.nextInt(3)) { doc("n" to pick("", "3", "1200"), "u" to pick("", "كرتون"), "l" to "50", "w" to "40.5", "h" to "33", "kg" to pick("", "12.36")) }) }
        val msg = load.mapIndexed { i, r ->
            val (db0, h0, k) = at[i]; val h = if (i % 2 == 0) h0 else h0.with("cons" to cargoOf(h0).mapIndexed { j, c -> if (j == k) c.with("wid" to "w1") else c })
            val db = db0.with("pst_wh" to doc("w1" to r), "pst_ship" to db0.obj("pst_ship").with(h.str("code") to h)); val g = pick("ar", "ar", "en", "tr"); if (i % 3 == 0) doc("kind" to "load", "r" to r, "db" to db, "tr" to g) else doc("kind" to "cargo", "h" to h, "i" to k, "db" to db, "tr" to g) }
        site(msg).forEachIndexed { i, s ->
            val x = msg[i]; val ships = x.obj("db").rows("pst_ship"); val cs = Customers(customers)
            val g = x.str("tr"); val t: Say = if (g == "ar") { w -> w } else Tongue.of(g)::tr; val want = s.jsonPrimitive.content
            // الموقع يترك وحدة العدّ والفاصلة بالعربية في الرسالة الإنجليزية والتركية، والتطبيق يترجمهما
            val got = if (x.str("kind") == "load") loadMessage(x.obj("r"), ships, cs, null, t) else cargoMessage(x.obj("h"), cargoOf(x.obj("h"))[x.num("i").toInt()], mapOf("w1" to x.obj("db").obj("pst_wh").obj("w1")).filterValues { it.isNotEmpty() }, ships, cs, t); if (g == "ar") assertEquals(want, got, "رسالة $i") else assertEquals(want.replace(Regex("(?<=[( ])([\\d,]+) (كرتون|Pieces?|Parça)", RegexOption.IGNORE_CASE)) { t(it.groupValues[1] + if (it.groupValues[2] == "كرتون") " كرتون" else " قطعة") }.replace("،", ",").replace("(s)", "").lowercase(), got.lowercase(), "رسالة $i")
        }
    }

    @Test fun `dashboard numbers`() {
        val today = java.time.LocalDate.now()
        fun near(): String = today.minusDays(rnd.nextLong(-20, 420)).toString()
        fun JsonElement?.n() = if (this == null || this is JsonNull) null else jsonPrimitive.double
        val cases = List(400) { n -> val w = world(n)
            val inv = w.obj("pst_inv").mapValues { (_, d) -> (d as Doc).with("date" to near(), "due" to pick("", near())) }; val rc = w.obj("pst_rc").mapValues { (_, d) -> (d as Doc).with("date" to near()) }
            val sh = w.obj("pst_ship").mapValues { (_, d) -> (d as Doc).with("sd" to pick("", near()), "hist" to listOf(doc("st" to "ld", "date" to near())), "freight" to pick("", "700"), "costs" to List(rnd.nextInt(3)) { k -> doc("id" to "x$k", "type" to pick("شحن دولي", "جمارك"), "amt" to plain(amt(900)), "cur" to pick("", "€"), "fx" to "1.2", "pd" to rnd.nextBoolean()) }) }
            doc("kind" to "dash", "per" to pick("m", "q", "y", "a"), "cur" to pick("", "$", "€"), "db" to w.with("pst_inv" to inv, "pst_rc" to rc, "pst_ship" to sh, "today" to today.toString())) }
        site(cases).forEachIndexed { i, s0 -> val s = s0.jsonObject; val db = cases[i].obj("db"); val inv = db.rows("pst_inv").values; val rc = db.rows("pst_rc").values; val sh = db.rows("pst_ship").values; val m = "الحالة $i"
            val curs = currenciesUsed(inv, rc, sh); assertEquals(s.strs("curs"), curs, m); val span = Span.entries["mqya".indexOf(cases[i].str("per"))]
            val d = dashboard(inv, rc, sh, Customers(customers), "cash", s.str("cu"), span, today, true); val n = s["n"]!!.jsonArray
            assertEquals(n.take(11).map { it.n() } + n[12].n(), listOf(d.billed, d.billedBefore, d.collected, d.collectedBefore, d.due, d.credit, d.late, d.lateCount.toDouble(), d.active.toDouble(), d.delayed.toDouble(), d.net, d.suppliers), m)
            assertEquals(if (n[11].n()!! > 0) Math.round(n[10].n()!! / n[11].n()!! * 1000) / 10.0 else null, d.margin, m)
            assertEquals(s["debt"].toString(), js(d.debtors.map { listOf(it.customer.str("id"), it.due, it.late) }).toString(), m); assertEquals(s["age"]!!.jsonArray.map { it.n() }, d.ages, m); assertEquals(s["top"]!!.jsonArray.map { it.jsonArray[1].n() }, d.top.map { it.value }, m)
            assertEquals(s["T"].toString(), js(d.months.map { listOf(it.month.toString(), it.billed, it.collected) }).toString(), m); assertEquals(s.obj("sh").filter { it.value.n() != 0.0 }.mapValues { it.value.n()!!.toInt() }, d.stages.mapKeys { it.key.key }, m); assertEquals(s["P"]!!.jsonArray.map { it.jsonArray[1].n() to it.jsonArray[2].n() }, d.profits.map { it.net to it.margin }, m) }
    }
}
