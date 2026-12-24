package com.portist.core

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlin.test.*

/** النسخ والاستعادة والتصفير على خادم اختبار محلي فقط */
class BackupTest : WithServer() {
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun full(k: String): Map<String, Doc> = when (k) { "inv" -> p.invoices().keys.associateWith { api.call("get", "code" to it).obj("d") }; "rc" -> p.receipts().keys.associateWith { p.receipt(it) }; else -> p.shipments() }.mapValues { it.value.without("ver", "ts") }
    private val keys = arrayOf("pst_cust", "pst_wh", "pst_qt", "pst_tpl", "pst_curr", "pst_prod")
    private suspend fun world() = mapOf("inv" to full("inv"), "rc" to full("rc"), "sh" to full("sh")) + p.kv(*keys) + mapOf("ones" to mapOf("" to doc(*p.scalars("pst_foot", "pst_revpol").toList().toTypedArray())))
    private fun size(l: ImportPlan) = l.parts.associate { it.label to it.missing.size }

    @Test fun `backup, reset, import and restore`() = boss {
        val c = p.saveCustomer(doc("name" to "شركة النور", "phone" to "0555"), Customers(emptyMap())); p.saveCustomer(doc("name" to "مؤسسة الأمل"), p.kv("pst_cust").getValue("pst_cust").let(::Customers))
        for (i in 1..3) api.call("save", "code" to "PST-000$i", "isNew" to true, "d" to doc("code" to "PST-000$i", "rcv" to "شركة النور", "date" to "2026-01-0$i", "t" to 100 * i, "cur" to "$", "st" to if (i == 3) "draft" else "partial", "pd" to if (i == 1) 40 else 0, "rows" to listOf(doc("name" to "شحن", "pr" to "100")), "rcs" to if (i == 1) listOf("RC-0001") else emptyList<String>()))
        api.call("rsave", "code" to "RC-0001", "isNew" to true, "d" to doc("no" to "RC-0001", "rcv" to "شركة النور", "date" to "2026-01-05", "t" to 40, "cur" to "$", "inv" to "PST-0001"))
        api.call("shsave", "code" to "SH-0001", "isNew" to true, "d" to doc("code" to "SH-0001", "st" to "tr", "from" to "مرسين", "to" to "عدن", "cons" to listOf(doc("id" to "a", "cust" to "شركة النور", "pk" to 5)), "costs" to listOf(doc("id" to "x", "type" to "شحن", "amt" to "50"))))
        p.saveTemplate("بحري", defaultColumns()); p.saveFooter("شكراً"); p.savePolicy("inv"); p.saveCurrency(DEFAULT_CURRENCIES.getValue("€").with("id" to "€", "rate" to "1.1"), Currencies(emptyMap()))
        api.call("xssave", "k" to "inv", "d" to doc("no" to "1", "supplier" to "مورد", "customer" to "مشترٍ", "date" to "2026-01-01", "total" to 5, "cur" to "$"))
        val was = world(); assertEquals(3, was.getValue("inv").size)

        // ملف النسخة: بصيغة الموقع، بلا حسابات ولا سجل، ويعود كما كان
        val id = p.takeSnapshot(); val file = p.snapshotFile(id); assertEquals(setOf("PST-0001", "PST-0002", "PST-0003"), file.rows("pst_inv").keys); assertFalse("pst_log" in file.data || "pst_users" in file.data)
        val back = readBackup(file.text().byteInputStream()); assertEquals(file.data, back.data); assertEquals(file.at, back.at)
        // الملف المضغوط الذي ينزّله الموقع يُقرأ مثله
        val gz = Base64.getDecoder().decode(api.call("snapget", "id" to id).str("gz")); assertEquals(file.data, readBackup(gz.inputStream()).data)
        // لا ينقص شيء الآن
        assertEquals(0, p.planImport(back).size)
        for (x in listOf("", "abc", "[1]", "{}", "{\"app\":\"portist\"}", "{\"app\":\"other\",\"data\":{}}")) assertFailsWith<ApiException>(x) { readBackup(x.byteInputStream()) }
        assertFailsWith<ApiException> { readBackup(ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write("x".toByteArray()) } }.toByteArray().inputStream()) }

        // التصفير للمدير فقط، ويأخذ الخادم نسخة أمان قبله
        enter("driver", "drive1"); fails("صلاحية") { p.resetAll(true) }; enter("boss", "secret")
        p.resetAll(true); assertTrue(world().filterKeys { it != "ones" }.values.all { it.isEmpty() }); assertEquals(emptyMap(), p.scalars("pst_foot", "pst_revpol")); assertEquals("pre-reset", p.snapshots().first().str("kind"))
        assertTrue(p.activity().any { it.str("a") == "تصفير البيانات" })

        // الاستيراد يعيد كل شيء، حتى ما بقي له أثر محذوف على الخادم
        val plan = p.planImport(back); assertEquals(mapOf("الفواتير" to 3, "الوصولات" to 1, "الشحنات" to 1, "العملاء" to 2, "قوالب الأعمدة" to 1, "العملات" to DEFAULT_CURRENCIES.size, "الختم والتذييل والسياسة" to 2), size(plan))
        val steps = mutableListOf<Int>(); val r = p.importBackup(plan) { synchronized(steps) { steps += it } }; assertEquals(plan.size, r.added); assertEquals(0, r.existing); assertEquals(emptyList(), r.failed); assertEquals(plan.size, steps.max())
        assertEquals(was, world())
        assertEquals(0, p.planImport(back).size)

        // لا يغيّر الموجود: ما عُدّل بعد النسخة يبقى، وما نقص يعود
        val list = Customers(p.kv("pst_cust").getValue("pst_cust")); p.saveCustomer(c.with("name" to "شركة النور الجديدة"), list); api.call("del", "code" to "PST-0003")
        val again = p.planImport(back); assertEquals(1, again.size); assertEquals(1, p.importBackup(again).added); assertEquals("شركة النور الجديدة", p.kv("pst_cust").getValue("pst_cust").getValue(c.str("id")).str("name"))

        // الاستعادة تستبدل كل شيء، وللمدير فقط
        p.saveUser(userDoc("", "keeper", "", false, listOf("backup", "inv")).without("id", "salt", "hash"), "keeper1", UserRules(p.users(), p.user()))
        enter("keeper", "keeper1"); fails("للمدير فقط") { p.restoreSnapshot(p.snapshots().first { it.str("id") == id }) }
        val mine = p.planImport(back); assertEquals(setOf("الفواتير", "العملاء", "قوالب الأعمدة"), mine.parts.filter { it.allowed }.map { it.label }.toSet())
        enter("boss", "secret"); p.restoreSnapshot(p.snapshots().first { it.str("id") == id }); assertEquals(was, world()); assertEquals("pre-restore", p.snapshots().first().str("kind"))
    }

    @Test fun `site file and system log`() = boss {
        // ملف من الموقع: فيه مفاتيح جهاز لا تخص الخادم، ومستند تالف
        val f = readBackup("""{"app":"portist","v":1,"at":"2026-01-02T03:04:05.000Z","data":{"pst_users":{"u9":{"user":"x"}},"pst_seq":4,"pst_dseq":7,"pst_lang":"ar","pst_pw":"zzz","pst_cust":{"c1":{"name":"أ","code":"A"},"":{"name":"b"},"c2":null},"pst_inv":{"PST-0100":{"code":"PST-0100","rcv":"أ","t":5,"cur":"$","date":"2026-01-01"}}},"xs":{"v":1}}""".byteInputStream())
        assertTrue(f.stock); val plan = p.planImport(f); assertEquals(2, plan.size); assertEquals(2, p.importBackup(plan).added); assertEquals("أ", p.kv("pst_cust").getValue("pst_cust").getValue("c1").str("name")); assertEquals("7", p.scalars("pst_dseq")["pst_dseq"]); assertTrue(p.users().none { it.str("id") == "u9" })
        // أصغر رقم تسليم لا يُرجع العدّاد إلى الوراء
        p.importBackup(p.planImport(readBackup("""{"app":"portist","data":{"pst_dseq":3}}""".byteInputStream()))); assertEquals("7", p.scalars("pst_dseq")["pst_dseq"])
        p.reportCrash("تطبيق أندرويد 1.0.5: NullPointerException", "at x"); val l = p.systemLog(); assertTrue(l.any { it.str("kind") == "client" && "أندرويد" in it.str("msg") && it.str("who") == "boss" && it.str("info") == "at x" }, l.toString())
        enter("driver", "drive1"); p.reportCrash("x", ""); fails("صلاحية") { p.systemLog() }; fails("صلاحية") { p.clearSystemLog() }; enter("boss", "secret"); p.clearSystemLog(); assertTrue(p.systemLog().isEmpty()); val s = p.fileStorage(); assertFalse(s.on); assertEquals(0, s.old); fails("Blob") { p.moveOldFiles() }
    }
}
