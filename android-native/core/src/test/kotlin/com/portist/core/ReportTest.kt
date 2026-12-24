package com.portist.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** التدقيق وملفات المحاسب كما يخرجها الموقع من البيانات نفسها */
class ReportTest : WithSite(23) {
    private fun costs(cons: List<Doc>) = List(rnd.nextInt(4)) { k -> doc("id" to "x$k", "type" to pick(*COST_TYPES.toTypedArray()), "desc" to pick("", "رسوم \"خاصة\""), "sup" to pick("", "ميرسك"), "date" to pick("", day()), "amt" to plain(amt(900)), "cur" to pick("", "$", "€"), "fx" to pick("", "1.2"), "eq" to pick("", "", "77"), "cid" to pick("", cons.firstOrNull()?.str("id").orEmpty(), "gone"))
        .let { x -> pick(x, x.with("rb" to true, "rba" to pick("", "30"))) }.let { x -> pick(x, x.with("pd" to true, "pdDate" to day()), x.with("pays" to listOf(doc("id" to "p", "date" to day(), "amt" to "10")))) } }
    private fun books(n: Int): Doc { val w = world(n); val ships = w.obj("pst_ship").mapValues { (_, h) -> (h as Doc).with("costs" to costs(cargoOf(h))) }
        return w.with("pst_ship" to ships, "pst_icost" to doc("i1" to doc("id" to "i1", "inv" to pick("PST-0001", "PST-0099"), "type" to COST_TYPES[1], "amt" to "50", "cur" to pick("", "€"), "eq" to pick("", "55"), "date" to day()))) }
    private fun Doc.books() = Books(rows("pst_inv"), rows("pst_rc"), rows("pst_ship").values, Customers(customers), obj("pst_icost").mapValues { it.value as Doc })

    @Test fun `accounting audit`() {
        val cases = List(400) { doc("kind" to "audit", "db" to world(it).let { w -> if (it % 3 > 0) w else w.with("pst_inv" to w.obj("pst_inv").mapKeys { (k, _) -> if (k == "PST-0003") "PST-0040" else k }) }) }
        var found = 0
        site(cases).forEachIndexed { i, s -> val db = cases[i].obj("db"); val a = audit(db.rows("pst_inv"), db.rows("pst_rc")); found += a.sumOf { it.list.size }
            // الصياغة العربية في التطبيق أوضح قليلاً، فتُقارن الأرقام والرموز بترتيبها
            fun facts(t: String) = Regex("[A-Z]{2,3}-\\d+|-?\\d[\\d,]*\\.\\d\\d|[$€₺]|غير موجودة|ملغاة|مسودة|✓").findAll(t).map { it.value }.toList()
            val site = s.jsonPrimitive.content.replace(Regex("<[^>]*>"), " "); assertEquals(facts(site), a.flatMap { p -> if (p.list.isEmpty()) listOf("✓") else p.list.flatMap { facts(it.text) } }, "تدقيق $i\n$site")
        }
        assertTrue(found > 500)
    }

    @Test fun `accountant files`() {
        val cases = List(250) { doc("kind" to "csv", "from" to pick("", day()), "to" to pick("", day()), "db" to books(it)) }; val keys = listOf("inv" to Export.INVOICES, "rc" to Export.RECEIPTS, "bal" to Export.BALANCES, "cost" to Export.COSTS)
        fun cells(r: JsonElement) = r.jsonArray.map { if (it is JsonNull) "" else it.jsonPrimitive.content }
        site(cases).forEachIndexed { i, s -> val c = cases[i]; val b = c.obj("db").books()
            for ((k, x) in keys) { val app = b.rows(x, c.str("from"), c.str("to")).map { r -> js(r).let(::cells) }; val site = s.jsonObject[k]!!.jsonArray.map(::cells)
                assertEquals(site.first(), app.first(), "$k $i"); assertTrue(app.all { it.size == app[0].size }); if (k == "bal") assertEquals(site.drop(1).sortedBy { it.toString() }, app.drop(1).sortedBy { it.toString() }, "$k $i") else assertEquals(site, app, "$k $i") } }
        assertEquals("\uFEFF\"a\",\"say \"\"hi\"\"\"\r\n\"1.5\",\"\"", csv(listOf(listOf("a", "say \"hi\""), listOf(1.5, null))))
    }
}
