package com.portist.core

import kotlinx.serialization.json.*
import java.net.URI
import kotlin.test.*

/** التنبيهات الفورية: ما يُعدّ جديداً، وتسجيل الجوال لدى الخادم، وما يصل إليه عبر Google (tests/fake-google.js) */
class PushTest : WithServer() {
    private val phone = "cAbCdEfGhIjKlMnOpQrS01"
    private fun google(set: String = ""): List<Doc> = URI(url.replace("/api", "/google")).toURL().openConnection().run { if (set.isNotEmpty()) { doOutput = true; getOutputStream().use { it.write(set.toByteArray()) } }; Json.parseToJsonElement(getInputStream().bufferedReader().readText()).jsonArray.map { it.jsonObject } }
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }

    @Test fun `what counts as new`() {
        fun chat(n: Int, at: Long) = piles(doc("ch" to n, "men" to 0, "tk" to doc("open" to 0, "over" to 0), "at" to doc("ch" to at))).getValue(Ping.CHAT)
        assertTrue(chat(1, 5).newer(Pile(0))); assertFalse(chat(1, 5).newer(Pile(1, 5))); assertTrue(chat(2, 9).newer(Pile(1, 5))); assertFalse(chat(0, 0).newer(Pile(2, 9)))
        // قرأ الأولى ووصلت غيرها فبقي العدد نفسه، أو قرأ بعضها ولم يصل جديد
        assertTrue(chat(1, 9).newer(Pile(1, 5))); assertFalse(chat(1, 5).newer(Pile(3, 5)))
        // تحديث من إصدار لم يحفظ الوقت: لا يُعاد تنبيه القديم، إلا إن قال الخادم إن فيه جديداً
        assertFalse(chat(1, 9).newer(Pile(1))); assertTrue(chat(1, 9).newer(Pile(1), true)); assertFalse(chat(1, 9).newer(Pile(1, 9), true))
        // خادم أقدم لا يرسل الأوقات
        piles(doc("ch" to 2, "tk" to doc("open" to 3, "over" to 1))).let { assertEquals(mapOf(Ping.CHAT to Pile(2), Ping.MENTION to Pile(0), Ping.TASK to Pile(3), Ping.OVERDUE to Pile(1)), it); assertTrue(it.getValue(Ping.TASK).newer(Pile(2))); assertFalse(it.getValue(Ping.TASK).newer(Pile(3))) }
        assertEquals(listOf(Ping.NOTICE, Ping.TEST, Ping.ALL, Ping.ALL), listOf("dlv", "test", null, "شيء من خادم أحدث").map(Ping::of))
    }

    @Test fun `phone registration, test alert and what the server says`() = boss {
        assertEquals(PhoneLine(true), p.phoneOn(phone, "1.0.10")); p.phoneTest(phone); assertEquals(listOf(phone to doc("k" to "test")), google().map { it.str("to") to it.obj("data") })
        // رسالة في الدردشة من موظف آخر: النوع وحده، والوقت يأتي من الخادم
        api.call("usave", "user" to userDoc("s7", "omar", "pass12", false, listOf("ch"))); val gen = p.chats().docs("items").first { it.str("kind") == "gen" }.str("id")
        enter("omar", "pass12"); p.send(gen, "وصلت الحاوية"); assertEquals(doc("k" to "ch"), google().last().obj("data")); assertFalse("الحاوية" in google().last().str("raw"))
        enter("boss", "secret"); val now = piles(p.inbox()).getValue(Ping.CHAT); assertEquals(1, now.count); assertTrue(System.currentTimeMillis() - now.at in 0..60_000)
        // خرج صاحبه من الحساب، ثم خادم بلا مفتاح
        p.phoneOff(phone); fails("غير مسجّل للتنبيهات الفورية") { p.phoneTest(phone) }; fails("غير مسجّل للتنبيهات الفورية") { p.phoneTest("") }
        assertTrue(p.phoneOn(phone, "1.0.10").on); google("""{"say":[{"code":503,"why":"UNAVAILABLE"},{"code":503,"why":"UNAVAILABLE"}]}"""); fails("خدمة التنبيهات لدى Google لا تستجيب") { p.phoneTest(phone) }
        google("""{"key":0}"""); assertEquals(PhoneLine(false, "لم يُضف مفتاح Firebase إلى إعدادات الخادم بعد"), p.phoneOn(phone, "1.0.10")); fails("لم يُضف مفتاح Firebase") { p.phoneTest(phone) }; enter("omar", "pass12"); assertEquals(PhoneLine(false), p.phoneOn(phone, "1.0.10")); google("""{"key":1}"""); Unit
    }
}
