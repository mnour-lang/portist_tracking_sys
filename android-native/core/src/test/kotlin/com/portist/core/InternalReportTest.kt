package com.portist.core

import kotlinx.serialization.json.*
import java.time.LocalDate
import kotlin.test.*

/** تقرير التسليم وربحية الشحنة وملخصها وسجل التكاليف، بلغات الموقع الثلاث، مقارنةً بما يخرجه الموقع من البيانات نفسها */
class InternalReportTest : WithSite(41) {
    private val today = LocalDate.now()
    private fun near() = today.minusDays(rnd.nextLong(-20, 420)).toString()
    private fun costs(cons: List<Doc>) = List(rnd.nextInt(5)) { k -> doc("id" to "x$k", "type" to pick(*COST_TYPES.toTypedArray()), "desc" to pick("", "رسوم خاصة"), "sup" to pick("", "ميرسك", "وكالة البحر", "Maersk"), "date" to pick("", near()), "amt" to plain(amt(900)), "cur" to pick("", "", "$", "€"), "fx" to pick("", "1.2", "0.915"), "eq" to pick("", "", "77"), "cid" to pick("", cons.firstOrNull()?.str("id").orEmpty(), "gone"))
        .let { x -> pick(x, x, x.with("rb" to true, "rba" to pick("", "30"))) }.let { x -> pick(x, x.with("pd" to true, "pdDate" to near()), x.with("pays" to listOf(doc("id" to "p", "date" to near(), "amt" to "10")))) } }
    private fun books(n: Int): Doc {
        val w = world(n); val wh = LinkedHashMap<String, Doc>()
        val inv = w.obj("pst_inv").mapValues { (_, d) -> val x = d as Doc; if (rnd.nextInt(3) > 0) x else x.with("ship" to "SH-1", "cons" to "") }
        val ships = w.obj("pst_ship").mapValues { (code, h0) -> val h = h0 as Doc
            val cons = cargoOf(h).mapIndexed { i, c ->
                val city = pick("", "دبي", "دبي ", "أربيل", "Mersin"); val wid = if (rnd.nextInt(3) == 0) "w$code$i" else ""; if (wid.isNotEmpty()) { val p = pick("", "100", "250.5"); wh[wid] = doc("id" to wid, "pr" to p, "pd" to if (p.isEmpty()) "" else pick("", "40", p), "pcu" to pick("", "₺")) }
                c.with("cust" to if (rnd.nextInt(12) == 0) " " else c.str("cust"), "rcC" to city, "rcN" to pick("", "سالم"), "rcP" to pick("", "+967 77"), "rcA" to pick("", "حي السلام"), "snN" to pick("", "معمل الشرق"), "snP" to pick("", "0212"), "snA" to pick("", "", "إسطنبول"), "nt" to pick("", "", "قابل للكسر"), "wid" to wid, "sm" to pick("", "", "55")) }
            h.with("cons" to cons, "costs" to costs(cons), "sd" to pick("", near()), "notes" to pick("", "تفريغ جزئي"), "eta" to pick("", near()), "hist" to listOf("ld", "tr", "ar", "cu", "dn").take(rnd.nextInt(6)).map { doc("st" to it, "date" to "2025-0${rnd.nextInt(1, 9)}-11") },
                "fin" to doc("alloc" to pick("cbm", "pk", "eq", "rev"), "fxi" to JsonObject(inv.keys.filter { rnd.nextInt(2) == 0 }.associateWith { js("1.25") }), "fxe" to JsonObject(inv.keys.filter { rnd.nextInt(6) == 0 }.associateWith { js("812.4") }))) }
        val rc = w.obj("pst_rc").mapValues { (_, r) -> val x = r as Doc; x.with("alApplied" to x.docs("alApplied").map { if (rnd.nextInt(2) == 0) it else it.with("sv" to amt(300), "scu" to pick("$", "€"), "est" to pick(true, false)) }) }
        return w.with("pst_inv" to inv, "pst_ship" to ships, "pst_rc" to rc, "pst_wh" to wh, "pst_revpol" to pick("cash", "inv"), "today" to today.toString(),
            "pst_icost" to doc("i1" to doc("id" to "i1", "inv" to pick("PST-0001", "PST-0099"), "type" to COST_TYPES[1], "amt" to "50", "cur" to pick("", "€"), "eq" to pick("", "55"), "date" to near(), "sup" to pick("", "ميرسك"))))
    }
    private val cs = Customers(customers)
    private fun Doc.ledger() = Ledger(rows("pst_inv"), cs)
    private fun Doc.fin(h: Doc) = finance(h, ledger(), str("pst_revpol"), rows("pst_rc").values)
    private fun Doc.costs() = costsAt(rows("pst_ship").values, obj("pst_icost").mapValues { it.value as Doc }, rows("pst_inv"))
    /** نص الموقع بلا تنبيه الشاشة الذي لا يُطبع، وثمن العملة الأخرى بعد المبلغ كما في التطبيق. و«5 من 18» يكتبها الموقع بالإنجليزية 5 from 18 */
    private fun site(e: JsonElement) = html(JsonPrimitive(e.jsonPrimitive.content.replace(Regex("(\\d) from (\\d)"), "$1 of $2").replace(Regex("(\\d) kimden (\\d)"), "$1 / $2").replace(Regex("<div class=\"ops-warn scr-only\">.*?</ul></div>"), "").replace(Regex(">([^<>=]+ × [\\d.]+) = ([^<>]+)<"), ">$2 $1<")))

    @Test fun `delivery report`() {
        val cases = List(300) { n -> val db = books(n); doc("kind" to "ops", "h" to db.rows("pst_ship").getValue(pick("SH-0", "SH-1", "SH-2")), "tr" to pick("ar", "en", "tr"), "db" to if (n % 4 > 0) db else db.with("deny" to listOf("bal"))) }; var gaps = 0
        site(cases).forEachIndexed { i, s -> val c = cases[i]; val db = c.obj("db"); val h = c.obj("h")
            same(site(s), bare(opsPaper(h, db.ledger(), db.obj("pst_wh").mapValues { it.value as Doc }, db.str("today"), Lang(c.str("tr")), db["deny"] == null).text()), "تقرير التسليم $i ${c.str("tr")}")
            if (c.str("tr") == "ar") { val li = Regex("<li>(.*?): (.*?)</li>").findAll(s.jsonPrimitive.content.substringAfter("scr-only", "")).map { it.groupValues[1] to it.groupValues[2] }.toList(); val app = incomplete(h); gaps += app.size; assertEquals(li, app.map { (x, l) -> x.str("cust") to l.joinToString("، ") }, "نواقص $i") } }
        assertTrue(gaps > 60)
    }

    @Test fun `profit report and summary`() {
        val db = List(300, ::books); val one = db.mapIndexed { i, d -> doc("kind" to "profit", "h" to d.rows("pst_ship").getValue(if (i % 2 == 0) "SH-1" else "SH-2"), "tr" to pick("ar", "en", "tr"), "db" to d) }
        site(one).forEachIndexed { i, s -> val c = one[i]; val g = c.str("tr"); val p = profitPaper(c.obj("h"), db[i].fin(c.obj("h")), db[i].str("today"), Lang(g))
            // التنبيه الأخير بلا ترجمة كاملة في الموقع، فيُقارن بالعربية وحدها
            if (g == "ar") same(site(s), bare(p.text()), "ربحية $i") else same(site(JsonPrimitive(s.jsonPrimitive.content.substringBefore("<div class=\"st-ft\""))), bare(p.text().removeSuffix(p.note)), "ربحية $i $g") }
        val all = db.map { doc("kind" to "profits", "tr" to pick("ar", "en", "tr"), "db" to it) }
        site(all).forEachIndexed { i, s -> same(site(s), bare(profitsPaper(db[i].rows("pst_ship").values.map { it to db[i].fin(it) }, db[i].str("today"), Lang(all[i].str("tr"))).text()), "ملخص $i ${all[i].str("tr")}") }
        same(site(site(listOf(doc("kind" to "profits", "db" to doc("today" to "2025-01-01"))))[0]), bare(profitsPaper(emptyList(), "2025-01-01", Lang("ar")).text()), "بلا شحنات")
    }

    @Test fun `costs ledger, suppliers and filters`() {
        val spans = listOf("m", "q", "y", "a")
        val cases = List(400) { n -> doc("kind" to "ledger", "tr" to pick("ar", "en", "tr"), "db" to books(n), "f" to doc("ship" to pick("", "", "@inv", "SH-1"), "type" to pick("", "", "", COST_TYPES[1]), "sup" to pick("", "", "ميرس", "MAERSK"), "st" to pick("", "", "paid", "unpaid"), "per" to pick(*spans.toTypedArray(), "a"))) }
        site(cases).forEachIndexed { i, s0 -> val s = s0.jsonObject; val c = cases[i]; val f = c.obj("f"); val all = c.obj("db").costs()
            val l = all.filtered(CostFilter(f.str("ship").replace("@inv", "inv:"), f.str("type"), f.str("sup"), when (f.str("st")) { "paid" -> true; "unpaid" -> false; else -> null }, Span.entries[spans.indexOf(f.str("per"))]), today)
            assertEquals(s.strs("list"), l.map { it.target + "/" + it.x.str("id") }, "بنود $i $f"); same(html(s["html"]!!), bare(ledgerPaper(l, c.obj("db").str("today"), Lang(c.str("tr"))).text()), "سجل $i")
            val sup = Regex("data-sup=\"(.*?)\".*?<td class=\"num\">(\\d+)</td>").findAll(s.str("sup")).map { it.groupValues[1] to it.groupValues[2].toInt() }.toList(); assertEquals(sup, suppliersOf(all).map { it.name to it.lines.size }, "موردون $i")
            val rows = ledgerRows(l); assertTrue(rows.all { it.size == 14 }); assertEquals(l.size + 1, rows.size) }

        val pick = List(300) { n -> doc("kind" to "picked", "cur" to pick("$", "€"), "per" to pick(*spans.toTypedArray(), "a", "a", "a"), "q" to pick("", "", "", "", "", "bl77", "النور", "SH-1", "لا شيء"), "sort" to pick("new", "best", "worst"), "db" to books(n).let { b -> b.with("pst_inv" to JsonObject(b.obj("pst_inv").mapValues { (_, v) -> (v as Doc).let { if (rnd.nextInt(3) > 0) it.with("ship" to "", "cons" to "") else it } }), "pst_icost" to JsonObject(List(5) { k -> "i$k" to doc("id" to "i$k", "inv" to pick(*b.obj("pst_inv").keys.toTypedArray(), "PST-0099"), "type" to COST_TYPES[1], "amt" to plain(amt(400)), "cur" to pick("", "", "$", "€"), "fx" to pick("", "1.3"), "date" to near(), "pays" to pick(emptyList(), listOf(doc("id" to "p", "date" to near(), "amt" to "20")))) }.toMap())) }) }
        var seen = 0
        site(pick).forEachIndexed { i, s0 -> val s = s0.jsonObject; val c = pick[i]; val db = c.obj("db"); val l = db.rows("pst_ship").values.filter { curOf(it) == s.str("cu") }.map { it to db.fin(it) }
            assertEquals(s.strs("list"), l.picked(Span.entries[spans.indexOf(c.str("per"))], c.str("q"), ProfitOrder.entries[listOf("new", "best", "worst").indexOf(c.str("sort"))], today).map { it.first.str("code") }, "تصفية $i")
            val all = db.costs(); assertEquals(s.strs("curs"), profitCurrencies(db.rows("pst_ship").values, all), "عملات $i")
            val nets = invoiceNets(all, db.rows("pst_inv"), s.str("cu"), db.str("pst_revpol") == "cash", Span.entries[spans.indexOf(c.str("per"))], c.str("q"), today); seen += nets.size
            assertEquals(s.strs("nets").map(::bare), nets.map { n -> bare(listOf(n.code, n.invoice.str("rcv").ifEmpty { "—" }, amount(n.inv), if (n.col != 0.0) amount(n.col) else "—", amount(n.cost) + if (n.missing) " !" else "", amount(n.net), if (n.unpaid > .004) amount(n.unpaid) else "—").joinToString("|") + "|") }, "فواتير بلا شحنة $i") }
        assertTrue(seen > 100, "$seen")
    }
}
