package com.portist.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.*

/** القوالب والختم وأسعار الصرف والنسخ الاحتياطية على خادم المشروع نفسه */
class ToolsTest : WithServer() {
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun currencies() = Currencies(p.kv("pst_curr").getValue("pst_curr"))

    @Test fun `column templates and the stamp`() = boss {
        val mine = defaultColumns() + newColumn().with("l" to "رسوم", "s" to 1)
        fails("اسم القالب") { p.saveTemplate(" ", mine) }; p.saveTemplate(" شحن جوي ", mine)
        assertEquals(mine, p.kv("pst_tpl").getValue("pst_tpl").getValue("شحن جوي").docs("v")); p.deleteTemplate("شحن جوي"); assertTrue(p.kv("pst_tpl").getValue("pst_tpl").isEmpty())
        p.saveStamp("QUJD"); assertEquals("data:image/png;base64,QUJD", p.scalars("pst_stamp")["pst_stamp"]); p.saveStamp(""); assertEquals("", p.scalars("pst_stamp")["pst_stamp"])
        enter("driver", "drive1"); fails("صلاحية") { p.saveStamp("QUJD") }; fails("صلاحية") { p.saveTemplate("x", mine) }
    }

    @Test fun `online rates`() = boss {
        val web = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0); val asked = mutableListOf<String>()
        fun page(path: String, code: Int, body: String) = web.createContext(path) { x -> asked += x.requestHeaders.keys.sorted().joinToString(); val b = body.toByteArray(); x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) } }
        page("/down", 503, "x"); page("/err", 200, "{\"result\":\"error\"}"); page("/few", 200, "{\"result\":\"success\",\"rates\":{\"USD\":1,\"EUR\":0.9}}")
        page("/a", 200, "{\"result\":\"success\",\"time_last_update_unix\":1766534400,\"rates\":{\"USD\":1,\"EUR\":0.8,\"TRY\":40,\"SYP\":13000,\"AED\":3.6725,\"GBP\":0.75,\"SAR\":3.75}}"); page("/b", 200, "{\"base\":\"USD\",\"date\":\"2025-12-23\",\"rates\":{\"EUR\":0.8,\"TRY\":40,\"GBP\":0.75,\"CNY\":7,\"JPY\":150}}"); web.start()
        fun at(x: String) = RateSource(x, "http://127.0.0.1:${web.address.port}/$x", "", "")
        try {
            val a = onlineRates(listOf(at("down"), at("err"), at("few"), at("a"), at("b"))); assertEquals("a", a.source.name); assertEquals("2025-12-24", a.date)
            val b = onlineRates(listOf(at("b"))); assertEquals("2025-12-23", b.date); assertEquals(1.0, b.rates.num("USD")); assertFailsWith<NetworkException> { onlineRates(listOf(at("down"))) }
            // المصدر لا يصله أي شيء يدل على الشركة أو المستخدم
            assertTrue(asked.all { it == "Accept-encoding, Connection, Host, User-agent" }, asked.toString())
            // الجدول القياسي غير محفوظ بعد: يُحفظ كله مع الأسعار الجديدة
            val (l, miss) = rateChanges(currencies(), a.rates); assertEquals(listOf("EGP", "JOD", "CNY"), miss); assertNull(l[0].percent)
            assertEquals(2, p.applyRates(l.filter { it.cur.str("tok") in setOf("€", "₺") }, a.source)); var c = currencies(); assertTrue(c.stored); assertEquals(DEFAULT_CURRENCIES.size, c.all.size); assertEquals("1.25", c.all.getValue("€").str("rate")); assertEquals("0.025", c.all.getValue("₺").str("rate")); assertEquals("0", c.all.getValue("£").str("rate"))
            // تعديل من جهاز آخر أثناء المراجعة لا يضيع
            p.saveCurrency(c.all.getValue("£").with("fix" to 1, "ar" to "جنيه"), c); assertEquals(1, p.applyRates(rateChanges(c, a.rates).first.filter { it.cur.str("tok") == "£" }, a.source)); c = currencies()
            assertEquals("جنيه", c.all.getValue("£").str("ar")); assertEquals("1.333333333", c.all.getValue("£").str("rate")); assertTrue(rateChanges(c, a.rates).first.first { it.cur.str("tok") == "£" }.fixed)
            assertEquals(listOf("QAR", "¤"), unlisted(c, listOf(doc("cur" to "QAR", "cur2" to "€")), listOf(doc("cur" to "$")), listOf(doc("cur" to "", "costs" to listOf(doc("cur" to "¤"))))))
        } finally { web.stop(0) }
    }
}
