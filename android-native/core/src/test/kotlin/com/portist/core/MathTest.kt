package com.portist.core

import kotlinx.serialization.json.*
import java.io.File
import kotlin.random.Random
import kotlin.test.*

/** يقارن حساب التطبيق بدوال الموقع الأصلية على مئات الحالات العشوائية */
class MathTest {
    private val rnd = Random(7)
    private fun amt(max: Int = 5000) = (rnd.nextInt(max * 100) / 100.0)
    private fun <T> pick(vararg x: T) = x[rnd.nextInt(x.size)]
    private fun txt(v: Double) = pick(plain(v), plain(v), String.format(java.util.Locale.US, "%.2f", v))

    private fun site(cases: List<Doc>): List<JsonElement> {
        val inp = File.createTempFile("cases", ".json"); val out = File.createTempFile("res", ".json"); inp.writeText(js(cases).toString())
        val pr = ProcessBuilder("node", "src/test/js/oracle.js", inp.path, out.path).redirectErrorStream(true).start(); val log = pr.inputStream.bufferedReader().readText()
        assertEquals(0, pr.waitFor(), log)
        return Json.parseToJsonElement(out.readText()).jsonArray.also { inp.delete(); out.delete() }
    }
    private fun near(e: Double, a: Double, m: String) = assertTrue(Math.abs(e - a) < 1e-6, "$m: الموقع $e، التطبيق $a")

    @Test fun `numbers typed in any style`() {
        val v = listOf("12,5", "1,250", "1.250", "1.250.000", "1,250.75", "1.250,75", "١٢٫٥", "۱۲", " 7 000 ", "", "abc", "-3,5", "1,2,3", "5kg", ".5", "-0", "1e3", "0,025", "-0,125", "٠,٠٢٥", "00,250", "0,5", "0,", "10,000", "100,250")
        val s = site(listOf(doc("kind" to "num", "v" to v)))[0].jsonArray
        v.forEachIndexed { i, x -> near(s[i].jsonPrimitive.double, parseNum(x), "«$x»") }
    }

    @Test fun `columns are the same as the site`() {
        val s = site(listOf(doc("kind" to "cols")))[0].jsonObject
        fun key(c: Doc) = listOf("id", "l", "t", "a", "o", "b").map { c.str(it) } + listOf(c.bool("v"), c.num("s"), c.bool("ns"))
        assertEquals(s.docs("d").map(::key), defaultColumns().map(::key)); assertEquals(s.docs("q").map(::key), quickColumns().map(::key))
    }

    @Test fun `splitting an amount never loses a cent`() {
        val c = List(300) { doc("kind" to "dist", "total" to amt(), "w" to List(1 + rnd.nextInt(6)) { if (rnd.nextInt(5) == 0) 0.0 else amt(40) }) }
        site(c).forEachIndexed { i, s ->
            val w = c[i]["w"]!!.jsonArray.map { it.jsonPrimitive.double }; val a = distribute(c[i].num("total"), w)
            s.jsonArray.forEachIndexed { k, x -> near(x.jsonPrimitive.double, a[k], "حصة $k من $i") }; near(c[i].num("total"), r2(a.sum()), "مجموع $i")
        }
    }

    @Test fun `invoice and quote totals`() {
        val inv = List(250) {
            val cols = pick(defaultColumns(), quickColumns()).map { c -> if (rnd.nextInt(6) == 0) c.with("v" to rnd.nextInt(2)) else c } +
                pick(emptyList(), listOf(doc("id" to "x1", "t" to "pct", "a" to pick("amt", "ship", "x2", "x1"), "v" to 1, "s" to pick(1, -1, 0)), doc("id" to "x2", "t" to "calc", "a" to pick("w", "x1", "qty"), "o" to pick("*", "%", "+", "-", "/"), "b" to pick("#", "unit", "x1"), "bc" to "1.5", "v" to 1, "s" to 1)))
            doc("kind" to "inv", "cols" to cols, "rows" to List(1 + rnd.nextInt(5)) { JsonObject(cols.filter { rnd.nextInt(3) > 0 }.associate { it.str("id") to js(txt(amt(900))) }) })
        }
        site(inv).forEachIndexed { i, s -> near(s.jsonPrimitive.double, invoiceTotal(inv[i].docs("cols"), inv[i].docs("rows")), "فاتورة $i") }
        val q = List(250) { doc("kind" to "qt", "q" to doc("lines" to List(1 + rnd.nextInt(5)) { doc("n" to "بند", "q" to txt(amt(30)), "p" to txt(amt(400))) }, "disc" to pick("", txt(amt(300)), "999999"), "taxp" to pick("", "18", "7.5"))) }
        site(q).forEachIndexed { i, s -> val o = s.jsonObject; val a = quoteSum(q[i].obj("q")); near(o.num("sub"), a.sub, "بنود $i"); near(o.num("disc"), a.disc, "خصم $i"); near(o.num("tax"), a.tax, "ضريبة $i"); near(o.num("total"), a.total, "عرض $i")
            // العرض يقرّب كل بند والفاتورة تقرّب المجموع، فالفرق في الموقع والتطبيق لا يتجاوز نصف قرش لكل بند
            val x = q[i].obj("q"); val f = invoiceFromQuote(x); if (x.docs("lines").all { it.num("q") > 0 }) assertTrue(Math.abs(a.total - invoiceTotal(f.docs("cols"), f.docs("rows"))) <= .005 * (x.docs("lines").size + 1) + 1e-9, "الفاتورة من العرض $i") }
    }

    @Test fun `shipment profit, foreign currency and links`() {
        val names = listOf("شركة النور", "مؤسسة الأمل", "النور")
        val cases = List(600) { n ->
            val sc = pick("$", "$", "€", ""); val ids = List(rnd.nextInt(5)) { "c$n-$it" }
            val inv = List(rnd.nextInt(7)) { k ->
                val t = amt(); val note = pick("", "", "", "", "cr", "db")
                "PST-$k" to doc("rcv" to pick(*names.toTypedArray()), "cur" to pick("$", "$", "€", "₺"), "t" to if (note == "cr") -t else pick(t, t, t, 0.0), "pd" to pick(0.0, t, r2(t / 3), t + 5), "st" to pick("sent", "paid", "partial", "sent", "draft", "void"), "note" to note, "ship" to pick("SH-1", "SH-1", "SH-2", ""), "cons" to pick("", "", ids.firstOrNull() ?: "", ids.lastOrNull() ?: ""), "date" to "2025-01-01")
            }.toMap()
            val cons = ids.map { doc("id" to it, "cust" to pick(*names.toTypedArray()), "pk" to rnd.nextInt(20).toString(), "cbm" to pick("", txt(amt(9))), "sm" to pick("", "", "", txt(amt(300))), "inv" to pick("", "", "", "PST-0", "PST-1، PST-2", "PST-1")) }
            val costs = List(rnd.nextInt(6)) { k ->
                val a = amt(2000); var x = doc("id" to "k$k", "type" to pick(*COST_TYPES.toTypedArray()), "amt" to pick(txt(a), txt(a), "0"), "cur" to pick(sc, sc, "€", "₺", ""), "cid" to pick("", "", ids.firstOrNull() ?: "", "zz"))
                if (rnd.nextInt(2) == 0) x = x.with("fx" to plain(amt(5))); if (rnd.nextInt(4) == 0) x = x.with("eq" to plain(amt(900)))
                if (rnd.nextInt(3) == 0) x = x.with("rb" to true).let { if (rnd.nextInt(2) == 0) it else it.with("rba" to txt(amt(500))) }
                when (rnd.nextInt(3)) { 0 -> x.with("pd" to true); 1 -> x.with("pays" to listOf(doc("amt" to txt(a / 3)), doc("amt" to txt(a / 4)))); else -> x }
            }
            var h = doc("code" to "SH-1", "cur" to sc, "freight" to pick("", txt(amt())), "cons" to cons, "costs" to costs)
            val fin = doc("alloc" to pick("cbm", "pk", "eq", "rev"), "fxi" to JsonObject(inv.keys.filter { rnd.nextInt(2) == 0 }.associateWith { js(plain(amt(4))) }), "fxe" to JsonObject(inv.keys.filter { rnd.nextInt(5) == 0 }.associateWith { js(plain(amt(4000))) }))
            h = when (rnd.nextInt(3)) { 0 -> h; 1 -> h.with("fin" to fin); else -> JsonMerge(h, fin) }
            val rc = List(rnd.nextInt(3)) { k -> "RC-$k" to doc("void" to (rnd.nextInt(6) == 0), "alApplied" to List(1 + rnd.nextInt(2)) { doc("inv" to "PST-${rnd.nextInt(4)}", "amt" to amt()).let { if (rnd.nextInt(3) == 0) it else it.with("sv" to amt(), "scu" to pick("$", "€")).let { y -> if (rnd.nextInt(2) == 0) y else y.with("cv" to amt()) } } }) }.toMap()
            doc("kind" to "fin", "h" to h, "db" to doc("pst_inv" to inv, "pst_rc" to rc, "pst_revpol" to pick("cash", "inv"), "pst_cust" to doc("k1" to doc("id" to "k1", "name" to "شركة النور", "aliases" to listOf("النور")))))
        }
        site(cases).forEachIndexed { i, s0 ->
            val s = s0.jsonObject; val db = cases[i].obj("db"); val h = cases[i].obj("h")
            fun map(k: String) = db.obj(k).mapValues { (it.value as Doc).with("code" to it.key) }
            val l = Ledger(map("pst_inv"), Customers(map("pst_cust"))); val f = finance(h, l, db.str("pst_revpol"), map("pst_rc").values); val t = f.total; val w = s.obj("T")
            assertEquals(s.strs("links").toSet(), l.links(h).keys, "روابط $i")
            for ((k, v) in mapOf("rev" to t.rev, "inv" to t.inv, "col" to t.col, "direct" to t.direct, "shared" to t.shared, "pt" to t.pt, "ptR" to t.ptR, "svc" to t.svc, "fx" to t.fx, "cost" to t.cost, "net" to t.net, "mg" to (t.margin ?: 0.0), "paid" to t.paid, "unpaid" to t.unpaid, "unpaidM" to t.unpaidManual, "out" to t.out)) near(w.num(k), v, "$k في الشحنة $i")
            s.docs("per").forEachIndexed { k, p -> val a = f.per[k]; for ((n, v) in mapOf("inv" to a.inv, "col" to a.col, "rev" to a.rev, "fx" to a.fx, "cost" to a.cost, "net" to a.net, "ptR" to a.ptR, "mg" to (a.margin ?: 0.0))) near(p.num(n), v, "$n للحمولة $k في $i") }
            assertEquals(s.strs("other"), f.other.sorted(), "عملات أخرى $i"); assertEquals(s.bool("auto"), f.autoFreight)
            assertEquals(s.docs("fxInv").map { it.str("code") }.toSet(), f.fxInvoices.map { it.code }.toSet()); s.docs("fxInv").forEach { x -> near(x.num("rate"), f.fxInvoices.first { it.code == x.str("code") }.rate, "سعر ${x.str("code")} في $i") }
        }
    }
}
