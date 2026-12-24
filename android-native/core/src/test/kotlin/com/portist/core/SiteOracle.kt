package com.portist.core

import kotlinx.serialization.json.*
import java.io.File
import java.util.Locale
import kotlin.random.Random
import kotlin.test.*

/** يشغّل دوال الموقع نفسها على بيانات عشوائية ليقارن بها التطبيق (oracle.js) */
abstract class WithSite(seed: Int) {
    protected val rnd = Random(seed)
    protected fun amt(max: Int = 5000) = rnd.nextInt(1, max * 100) / 100.0
    protected fun <T> pick(vararg x: T) = x[rnd.nextInt(x.size)]
    protected fun day() = String.format(Locale.US, "2025-%02d-%02d", rnd.nextInt(1, 13), rnd.nextInt(1, 28))
    protected val langs = arrayOf("ar", "ae", "at", "en", "tr")

    protected fun site(cases: List<Doc>): List<JsonElement> {
        val inp = File.createTempFile("cases", ".json"); val out = File.createTempFile("res", ".json"); inp.writeText(js(cases).toString())
        val pr = ProcessBuilder("node", "src/test/js/oracle.js", inp.path, out.path).redirectErrorStream(true).start(); val log = pr.inputStream.bufferedReader().readText()
        assertEquals(0, pr.waitFor(), log); return Json.parseToJsonElement(out.readText()).jsonArray.also { inp.delete(); out.delete() }
    }
    /** النص المقروء وحده: بلا وسوم ولا مسافات ولا رموز اتجاه ولا شرطات الخانات الفارغة */
    protected fun bare(s: String) = s.replace(Regex("[\\s\u00A0\u2066-\u2069—]"), "").replace('،', ',').replace(Regex("PortistLojistik·Import&Export·?"), "")
    protected fun html(e: JsonElement) = bare(e.jsonPrimitive.content.replace(Regex("<small class=\"sb\">(.*?)</small>"), " / $1").replace(Regex("<[^>]*>"), " ").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&"))
    protected fun same(site: String, app: String, m: String) { if (site != app) { val i = site.zip(app).indexOfFirst { it.first != it.second }.let { if (it < 0) minOf(site.length, app.length) else it }; fail("$m\nالموقع: …${site.drop(maxOf(0, i - 60)).take(160)}\nالتطبيق: …${app.drop(maxOf(0, i - 60)).take(160)}") } }

    protected val names = listOf("شركة النور", "النور", "مؤسسة الأمل", "شركة النّور")
    protected val customers = mapOf("k1" to doc("id" to "k1", "name" to "شركة النور", "aliases" to listOf("النور"), "code" to "C-0001", "phone" to "+90 555", "addr" to "إسطنبول"), "k2" to doc("id" to "k2", "name" to "مؤسسة الأمل", "code" to "C-0002"))

    protected fun world(n: Int): Doc {
        val inv = List(rnd.nextInt(9)) { k ->
            val note = pick("", "", "", "", "cr", "db"); val t = amt()
            "PST-000$k" to doc("rcv" to pick(*names.toTypedArray()), "cref" to pick("", "", "C-0001", "c-0002"), "date" to day(), "cur" to pick("$", "$", "€", "₺"), "t" to if (note == "cr") -t else t, "pd" to if (note == "cr") 0.0 else pick(0.0, t, r2(t / 3)), "st" to pick("sent", "paid", "partial", "sent", "draft", "void"), "note" to note, "ref" to if (note.isEmpty()) "" else "PST-0000", "ship" to pick("", "SH-1", "SH-2"), "cons" to "")
        }.toMap()
        val rc = List(rnd.nextInt(7)) { k ->
            val cur = pick("$", "$", "€", "₺"); val t = amt()
            val al = List(rnd.nextInt(4)) { val c = "PST-000${rnd.nextInt(8)}"; val a = r2(t / 4); val ic = inv[c]?.str("cur") ?: cur; doc("inv" to c, "amt" to a).let { if (ic == cur) it else it.with("icu" to ic, "cv" to r2(a * 1.3), "rate" to "1.3") } }.distinctBy { it.str("inv") }
            var d = doc("rcv" to pick(*names.toTypedArray()), "date" to day(), "cur" to cur, "t" to t, "amt" to plain(t), "type" to pick("money", "money", "both", "goods"), "method" to pick("cash", "transfer", "sham", "", "x"), "void" to (rnd.nextInt(6) == 0))
            d = if (rnd.nextInt(6) == 0) d.with("applied" to true, "inv" to "PST-0001") else d.with("alApplied" to al)
            "RC-000$k" to d.with("st" to if (d.bool("void")) "void" else "valid")
        }.toMap()
        val ships = List(3) { k ->
            val cons = List(rnd.nextInt(4)) { j -> val pk = rnd.nextInt(1, 40); doc("id" to "c$n-$k-$j", "cust" to pick(*names.toTypedArray()), "goods" to pick("أقمشة", "", "قطع غيار"), "pk" to "$pk", "cbm" to pick("", "2.5", "4"), "kg" to pick("", "120"), "inv" to pick("", "", "PST-0002"), "sm" to "", "dl" to List(rnd.nextInt(3)) { doc("no" to "DL-000$it", "date" to day(), "pk" to rnd.nextInt(1, pk + 1), "by" to pick("أحمد", ""), "idn" to pick("", "0555"), "note" to pick("", "سليمة"), "paid" to pick("", "100.00 $")) }) }
            "SH-$k" to doc("code" to "SH-$k", "ts" to 1700000000000 + rnd.nextInt(99999), "st" to pick("ld", "tr", "ar", "cu", "dn"), "posted" to pick(true, false), "mode" to pick("sea", "air", ""), "bl" to pick("", "BL77"), "cont" to pick("", "MSKU1"), "from" to pick("", "Yiwu"), "to" to pick("", "Mersin"), "car" to pick("", "MSC"), "eta" to pick("", "2025-06-01"), "cur" to pick("$", "€"), "freight" to pick("", "900"), "cons" to cons, "hist" to listOf(doc("st" to "ld", "date" to "2025-01-01"), doc("st" to "tr", "date" to "2025-01-09")).take(rnd.nextInt(3)))
        }.toMap()
        return doc("pst_inv" to inv, "pst_rc" to rc, "pst_ship" to ships, "pst_cust" to customers, "today" to java.time.Instant.now().toString().take(10))
    }
    protected fun Doc.rows(k: String) = obj(k).mapValues { (it.value as Doc).with("code" to it.key) }
}
