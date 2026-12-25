package com.portist.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.*

/** نصوص إشعار التسليم كما يكتبها الموقع نفسه من البيانات ذاتها، بلغاته الثلاث */
class NoticeTextTest : WithSite(23) {
    @Test fun `message, greeting and paper`() {
        val cases = List(400) { val g = pick("ar", "ar", "en", "tr"); val k = pick("new", "seen", "call", "part", "done", "void"); val gone = k == "void" && rnd.nextInt(3) == 0; val fin = pick(true, false); val pk = rnd.nextInt(1, 1500); val got = if (k == "done") pk else if (k == "part") rnd.nextInt(1, pk + 1) else 0
            fun item(what: String): Doc { val st = pick("paid", "part", "unpaid"); val t = amt(); val pd = when (st) { "paid" -> t; "part" -> r2(t / 3); else -> 0.0 }; return doc("k" to what, "st" to st).let { if (fin) JsonMerge(it, doc("cur" to pick("$", "€", "₺"), "t" to t, "pd" to pd, "rem" to r2(t - pd))) else it } }
            val lines = pick(emptyList(), listOf(item("ship")), listOf(item("goods")), listOf(item("ship"), item("goods")), listOf(item("ship"), item("ship")))
            val head = arrayListOf<Pair<String, Any?>>("no" to "DA-00${rnd.nextInt(10, 99)}", "ship" to "SH-0004", "cid" to "k1", "to" to doc("id" to pick("u1", ""), "n" to pick("خالد الأحمد", "Ali Yılmaz"), "p" to pick("", "+963 955 700 800")), "byn" to pick("نور", ""), "ts" to 1700000000000L + rnd.nextInt(900000000), "n" to 1, "note" to pick("", "اتصل قبل الوصول", "سطر\nوسطر"), "fin" to fin, "mine" to pick(true, false), "k" to k)
            if (k == "void") head += "void" to pick(doc("k" to "repl", "no" to "DA-0009"), doc("k" to "gone"), doc("k" to "", "why" to pick("", "تأجّل التسليم")))
            if (k == "done" || k == "part") head += "dl" to doc("no" to "DL-0007", "date" to day(), "by" to "أبو عمر")
            if (!gone) { head += "c" to doc("cust" to pick("شركة النور", "Orient Co."), "goods" to pick("", "أقمشة", "Paper"), "pk" to pk, "got" to got, "left" to pk - got, "cbm" to pick("", "2.5"), "kg" to pick("", "300"), "wcode" to pick("", "RY-01-001"), "nt" to pick("", "قابل للكسر"), "rcN" to pick("", "أبو عمر", "Lina"), "rcP" to pick("", "+963 933 123 456", "0555 12"), "rcC" to pick("", "دمشق"), "rcA" to pick("", "المزة، بناء 4"))
                head += "h" to doc("code" to "SH-0004", "mode" to pick("sea", "air", "land", ""), "bl" to pick("", "MEDU1"), "cont" to pick("", "MSKU1"), "from" to pick("", "مرسين"), "to" to pick("", "اللاذقية"), "st" to pick("ld", "tr", "ar", "cu", "dn", "fs"), "eta" to pick("", day()), "ar" to pick("", day())) }
            if (k != "void") head += "due" to doc("k" to if (lines.isEmpty()) "none" else pick("paid", "part", "unpaid"), "it" to lines, "at" to 1700000000000L + rnd.nextInt(900000000))
            doc("kind" to "notice", "tr" to g, "me" to "سامر", "n" to doc(*head.toTypedArray())) }
        // ما لا حمولة له لا رسالة له: ورقته وحدها تُقارن
        val real = cases.map { c -> if ("c" in c.obj("n")) c else c.with("n" to JsonMerge(c.obj("n"), doc("c" to doc("rcN" to "س", "left" to 1, "got" to 0), "h" to doc("code" to "SH-0004", "st" to "ar")))) }
        val texts = site(real); val papers = site(cases.map { c -> if ("c" in c.obj("n")) c else c.with("kind" to "noticepaper") })
        cases.forEachIndexed { i, c -> val n = DeliveryNotice(c.obj("n")); val g = c.str("tr"); val t: Say = if (g == "ar") { w -> w } else Tongue.of(g)::tr; val s = texts[i].jsonObject; val p = papers[i].let { if (it is JsonObject) it["paper"]!! else it }
            if (n.cargo != null) { assertEquals(s.str("msg"), noticeMessage(n, t), "رسالة $i $g"); assertEquals(s.str("hello"), noticeHello(n, "سامر", g), "ترحيب $i $g") }
            same(html(p), bare(noticePaper(n, Lang(g)).text().replace(" ملغى", "").replace(" VOID", "").replace(" İPTAL", "")), "ورقة $i $g ${n.reach}") }
    }
    @Test fun `every word of the notice is translated`() { for (g in listOf("en", "tr")) (NoticeStep.entries.flatMap { listOf(it.label, it.todo) } + Settled.entries.map { it.label } + listOf("ثمن البضاعة", "فواتير الحمولة", "حلّ محله الإشعار", "حُذفت الحمولة من الشحنة")).forEach { w -> assertTrue(Tongue.of(g).tr(w).none { it in 'ء'..'ي' }, "$g: $w") } }
}

/** دورة الإشعار كاملة عبر عمليات التطبيق ضد خادم المشروع */
class NoticeServerTest : WithServer() {
    @Test fun `issue, contact, deliver and cancel`() = boss {
        api.call("usave", "user" to userDoc("d1", "khaled", "pass11", false, listOf("deliver")))
        api.call("usave", "user" to userDoc("d2", "rami", "pass22", false, listOf("deliver")))
        fun cargo(id: String, cust: String, pk: Int, city: String) = doc("id" to id, "cust" to cust, "goods" to "أقمشة", "pk" to "$pk", "cbm" to "2", "kg" to "10", "dl" to emptyList<Doc>(), "rcN" to "أبو $id", "rcP" to "+963933000001", "rcC" to city, "rcA" to "المزة")
        val code = p.createShipment(doc("st" to "ar", "from" to "مرسين", "to" to "دمشق")).let { p.saveShipment(it.with("cons" to listOf(cargo("k1", "شركة النور", 40, "دمشق"), cargo("k2", "مؤسسة الأمل", 6, "حلب")))) }.str("code")
        api.call("save", "code" to "PST-0001", "isNew" to true, "d" to doc("code" to "PST-0001", "rcv" to "شركة النور", "date" to "2026-01-01", "t" to 1000, "cur" to "$", "st" to "sent", "pd" to 0, "ship" to code, "cons" to "k1", "cols" to emptyList<Doc>(), "rows" to emptyList<Doc>()))
        api.call("adj", "code" to "PST-0001", "delta" to 400, "no" to "", "keep" to false)

        val s = p.noticeSetup(code); assertTrue(s.bal); assertEquals(setOf("khaled", "rami", "driver", "boss"), s.staff.map { it.name }.toSet()); assertEquals(Settled.PART, s.due.getValue("k1").state); assertEquals(mapOf("$" to 600.0), s.due.getValue("k1").left); assertEquals(Settled.NONE, s.due.getValue("k2").state); assertTrue(s.open.isEmpty())
        val khaled = s.staff.first { it.id == "d1" }
        // إشعار لكل حمولة برقمه، والمبالغ لمن اختار إظهارها
        val l = p.issueNotices(code, listOf("k1", "k2"), khaled.copy(phone = "+963955700800"), true, "اتصل قبل الوصول"); assertEquals(listOf("DA-0001", "DA-0002"), l.map { it.no }); assertEquals(NoticeStep.NEW, l[0].reach); assertFalse(l[0].mine)
        p.noticeSetup(code).let { x -> assertEquals("DA-0001" to Agent("d1", "khaled", "+963955700800"), x.open.getValue("k1")); assertEquals("+963955700800", x.staff.first { it.id == "d1" }.phone) }

        enter("khaled", "pass11"); assertEquals(2, p.inbox().long("dlv")); val mine = p.notices(); assertEquals(2, mine.size); val a = mine.first { it.cid == "k1" }
        assertTrue(a.mine); assertEquals("جديد", a.status); assertEquals("أبو k1", a.who); assertEquals("دمشق — المزة", a.address); assertEquals("40", a.packs()); assertEquals(Settled.PART, a.due!!.state); assertTrue(a.due.amounts); assertEquals("\u2066600.00 $\u2069", a.due.leftText())
        assertFailsWith<ApiException> { p.noticeSetup(code) }; assertFailsWith<ApiException> { p.issueNotices(code, listOf("k1"), khaled, true, "") }
        p.openedNotices(listOf(a.no)); assertEquals(1, p.inbox().long("dlv")); assertEquals("بانتظار التواصل مع المستلم", p.notice(a.no)!!.status)
        assertEquals(NoticeStep.CALLED, p.contacted(a.no, " غداً 11 ").reach); assertEquals("غداً 11", p.notice(a.no)!!.d.obj("call").str("note"))
        // التسليم من نموذجه المعتاد يحدّث الإشعار وحده
        p.deliver(code, "k1", DeliveryInput(10.0, "2026-02-02", "أبو k1", "", ""), ""); p.notice(a.no)!!.let { assertEquals(NoticeStep.PART, it.reach); assertEquals("30 / 40", it.packs()); assertTrue(it.open) }
        p.deliver(code, "k1", DeliveryInput(30.0, "2026-02-03", "أبو k1", "", ""), ""); p.notice(a.no)!!.let { assertEquals(NoticeStep.DONE, it.reach); assertFalse(it.open); assertEquals("2026-02-03", it.d.obj("dl").str("date")) }

        enter("rami", "pass22"); assertTrue(p.notices().isEmpty()); assertNull(p.notice("DA-0002"))
        // موظف آخر: رقم جديد والسابق يُلغى، ثم الإلغاء بسببه
        enter("boss", "secret"); val b = p.issueNotices(code, listOf("k2"), Agent("", " سائق خارجي ", "+90 555 111 2233"), false, "").single(); assertEquals("DA-0003", b.no); assertEquals("سائق خارجي", b.toName); assertEquals("", b.toId); assertFalse(b.due!!.amounts)
        p.notice("DA-0002")!!.let { assertEquals(NoticeStep.VOID, it.reach); assertEquals("حلّ محله الإشعار DA-0003", it.why()) }
        assertEquals("سائق خارجي", p.noticeSetup(code).others.single().name)
        p.cancelNotice("DA-0003", "تأجّل").let { assertEquals(NoticeStep.VOID, it.reach); assertEquals("تأجّل", it.why()); assertNull(it.due) }
        assertFailsWith<ApiException> { p.issueNotices(code, listOf("k1"), khaled, true, "") }
        val acts = api.call("kvget", "since" to 0, "keys" to listOf("pst_log")).docs("items").map { it.obj("v").str("a") }; assertTrue(acts.containsAll(listOf("إصدار إشعار تسليم", "تواصل مع مستلم", "إلغاء إشعار تسليم")), "$acts")
    }
}

/** ما يظهر على جوال من أصدر الإشعار وجوال من أُرسل إليه بعد كل خطوة، مرة واحدة لكل خبر */
class NoticeNewsTest : WithServer() {
    @Test fun `what each phone is told`() = boss {
        api.call("usave", "user" to userDoc("d1", "khaled", "pass11", false, listOf("deliver")))
        val code = p.createShipment(doc("st" to "ar")).let { p.saveShipment(it.with("cons" to listOf("k1", "k2").map { id -> doc("id" to id, "cust" to "شركة النور", "pk" to "8", "dl" to emptyList<Doc>(), "rcN" to "أبو $id", "rcC" to "دمشق") })) }.str("code")
        val khaled = p.noticeSetup(code).staff.first { it.id == "d1" }; val told = HashMap<String, Map<String, String>?>()
        /** يفتح التطبيق بهذا الحساب ويقرأ ما استجد منذ آخر مرة */
        suspend fun phone(who: String): List<String> { if (who == "khaled") enter("khaled", "pass11") else enter("boss", "secret"); val l = p.notices(); val u = ses!!.user; val r = l.news(told[who], u); told[who] = l.known(u); return r.map { "${it.title} | ${it.text}".filter { c -> c !in '\u2066'..'\u2069' } } }
        assertEquals(emptyList(), phone("boss")); assertEquals(emptyList(), phone("khaled"))
        enter("boss", "secret"); p.issueNotices(code, listOf("k1", "k2"), khaled, false, "")
        assertEquals(emptyList(), phone("boss"), "من أصدره لا يُخبَر بما فعله"); assertEquals(setOf("إشعار تسليم DA-0001 | أبو k1، دمشق، 8 طرود", "إشعار تسليم DA-0002 | أبو k2، دمشق، 8 طرود"), phone("khaled").toSet()); assertEquals(emptyList(), phone("khaled"), "الخبر مرة واحدة")
        // جوال جديد لا يعرف شيئاً: ما لم يُفتح فقط
        p.openedNotices(listOf("DA-0001")); told["khaled"] = null; assertEquals(listOf("إشعار تسليم DA-0002 | أبو k2، دمشق، 8 طرود"), phone("khaled")); told["boss"] = null; assertEquals(emptyList(), phone("boss"))
        enter("khaled", "pass11"); p.contacted("DA-0001", "غداً 11"); assertEquals(listOf("تم التواصل مع المستلم DA-0001 | أبو k1، غداً 11"), phone("boss"))
        enter("khaled", "pass11"); p.deliver(code, "k1", DeliveryInput(3.0, "2026-02-02", "", "", ""), ""); assertEquals(listOf("تسليم جزئي DA-0001 | أبو k1، 3 من 8 طرود"), phone("boss"))
        enter("khaled", "pass11"); p.deliver(code, "k1", DeliveryInput(2.0, "2026-02-03", "", "", ""), ""); assertEquals(1, phone("boss").size, "كل دفعة تسليم خبر"); assertEquals(emptyList(), phone("boss"))
        enter("khaled", "pass11"); p.deliver(code, "k1", DeliveryInput(3.0, "2026-02-04", "", "", ""), ""); assertEquals(listOf("سُلّمت الحمولة DA-0001 | أبو k1، سلّمها khaled"), phone("boss")); assertEquals(emptyList(), phone("khaled"), "وما سلّمه بنفسه لا يُخبَر به")
        // إعادة الإصدار للموظف نفسه خبر جديد، والإلغاء يصله بسببه
        enter("boss", "secret"); p.issueNotices(code, listOf("k2"), khaled, false, "اتصل قبل الوصول"); assertEquals(listOf("إشعار تسليم DA-0002 | أبو k2، دمشق، 8 طرود"), phone("khaled"))
        enter("boss", "secret"); p.cancelNotice("DA-0002", "تأجّل"); assertEquals(listOf("أُلغي إشعار التسليم DA-0002 | أبو k2، تأجّل"), phone("khaled")); assertEquals(emptyList(), phone("boss"))
        // ما أصدره لشخص بلا حساب يتابعه بنفسه فلا يُخبَر به
        enter("boss", "secret"); val x = p.issueNotices(code, listOf("k2"), Agent("", "سائق", ""), false, "").single(); phone("boss"); p.contacted(x.no, ""); assertEquals(emptyList(), phone("boss"))
    }
}
