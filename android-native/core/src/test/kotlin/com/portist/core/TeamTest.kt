package com.portist.core

import java.time.LocalDate
import kotlin.test.*

class TeamTest : WithServer() {
    private suspend fun fails(part: String, b: suspend () -> Unit) { val m = assertFailsWith<ApiException> { b() }.message!!; assertTrue(part in m, "الرسالة: $m") }
    private suspend fun staffUser(id: String, login: String, vararg perms: String) { api.call("usave", "user" to userDoc(id, login, "pass12", false, perms.toList())) }

    @Test fun `comments, mentions and pins`() = boss {
        staffUser("s1", "sam", "inv", "cm"); staffUser("s2", "lina", "ship", "cm", "tk")
        api.call("save", "code" to "PST-0001", "isNew" to true, "d" to doc("code" to "PST-0001", "rcv" to "x", "t" to 5, "cur" to "$"))
        // الإشارة تصل لمن بقي اسمه في النص فقط
        p.addComment("invoice", "PST-0001", "راجعها @sam", mapOf("s1" to "sam", "s2" to "lina")); enter("lina", "pass12"); assertEquals(0, p.inbox().long("men")); fails("صلاحية") { p.comments("invoice", "PST-0001") }
        enter("sam", "pass12"); assertEquals(1, p.inbox().long("men")); val c = p.comments("invoice", "PST-0001").single(); assertEquals(0, p.inbox().long("men"))
        assertFalse(mayChange(c, p.user())); fails("15 دقيقة") { p.editComment(c.str("id"), "x") }; fails("مدير المهام") { p.pinComment(c.str("id"), true) }
        p.addComment("invoice", "PST-0001", "تمت"); val mine = p.comments("invoice", "PST-0001").last(); assertTrue(mayChange(mine, p.user())); assertFalse(mayChange(mine, p.user(), mine.long("ts") + 16 * 60_000)); p.editComment(mine.str("id"), "تمت المراجعة")
        enter("boss", "secret"); assertTrue(mayChange(mine, p.user(), Long.MAX_VALUE)); p.pinComment(c.str("id"), true); val l = p.comments("invoice", "PST-0001"); assertEquals(listOf(true, false), l.map { it.bool("pin") }); assertEquals("تمت المراجعة", l[1].str("body")); assertTrue(l[1].long("ed") > 0)
        p.deleteComment(c.str("id")); assertEquals(1, p.comments("invoice", "PST-0001").size)
        assertEquals(listOf(Record.INVOICE), Record.entries.filter { it.seenBy(User.of(userDoc("s", "s", "", false, listOf("rcx", "inv")))) }.minus(Record.CUSTOMER))
    }

    @Test fun `tasks on records and automatic rules`() = boss {
        staffUser("s3", "tina", "ship", "tk"); val today = LocalDate.now().toString(); val late = LocalDate.now().minusDays(5).toString()
        p.saveTask(doc("title" to "اتصل بالعميل", "who" to "s3", "due" to late, "prio" to 2, "rt" to "customer", "rid" to "c9")); val t = p.tasksOn("customer", "c9").single(); assertEquals(Due.LATE, dueOf(t, today)); assertEquals("customer", t.str("rt"))
        assertEquals(listOf(Due.TODAY, Due.SOON, Due.NONE, Due.DONE), listOf(doc("due" to today), doc("due" to "2999-01-01"), doc("due" to ""), doc("due" to late, "st" to "done")).map { dueOf(it, today) })
        // المسؤول يغيّر الحالة وحدها
        enter("tina", "pass12"); p.saveTask(t.with("title" to "غيره", "st" to "doing")); p.tasks(false).single().let { assertEquals("اتصل بالعميل", it.str("title")); assertEquals("doing", it.str("st")) }; fails("صلاحية") { p.deleteTask(t.str("id")) }; fails("صلاحية") { p.taskRules() }; enter("boss", "secret")
        val r = p.taskRules(); assertTrue(TaskRule.entries.all { !r.obj(it.key).bool("on") }); assertEquals(14, r.obj("wh").long("days"))
        api.call("save", "code" to "PST-0501", "isNew" to true, "d" to doc("code" to "PST-0501", "rcv" to "شركة النور", "t" to 90, "cur" to "$", "st" to "sent", "due" to late)); api.call("shsave", "code" to "SH-0501", "isNew" to true, "d" to doc("code" to "SH-0501", "st" to "ar", "cons" to emptyList<Doc>()))
        assertEquals(2, p.saveTaskRules(r.with("ar" to doc("on" to 1, "who" to "s3"), "ov" to doc("on" to 1, "who" to ""), "wh" to doc("on" to 0, "who" to "", "days" to 20)))); assertEquals(20, p.taskRules().obj("wh").long("days"))
        assertEquals(0, p.saveTaskRules(p.taskRules())); val auto = p.tasks(true).filter { it.bool("auto") }; assertEquals(setOf("SH-0501" to "s3", "PST-0501" to "u1"), auto.map { it.str("rid") to it.str("who") }.toSet())
    }

    @Test fun `chats, groups and attached records`() = boss {
        staffUser("s4", "rami", "ch"); staffUser("s5", "noor", "ch"); val gen = p.chats().docs("items").first { it.str("kind") == "gen" }; assertEquals("عام", chatName(gen)); p.send(gen.str("id"), "أهلاً", Record.SHIPMENT to "SH-0001"); assertEquals("shipment|SH-0001", p.messages(gen.str("id")).last().str("ref"))
        fails("اسم المجموعة") { p.newGroup(" ", listOf("s4")) }; val g = p.newGroup("المستودع", listOf("s4")); p.send(g, "اجتماع"); enter("noor", "pass12"); fails("غير موجود") { p.messages(g) }; assertEquals(1, p.inbox().long("ch"))
        enter("rami", "pass12"); val x = p.chats().docs("items").first { it.str("id") == g }; assertEquals("المستودع", chatName(x)); assertEquals(setOf("u1", "s4"), x.strs("mem").toSet()); assertEquals(1, x.long("un")); val m = p.messages(g).single(); fails("رسائلك فقط") { p.deleteMessage(g, m.str("id")) }
        p.send(g, "حاضر"); p.deleteMessage(g, p.messages(g).last().str("id")); assertEquals(1, p.messages(g).size); val dm = p.openDm("u1"); p.send(dm, "سؤال"); enter("boss", "secret"); assertEquals(dm, p.openDm("s4")); assertEquals("rami", chatName(p.chats().docs("items").first { it.str("id") == dm }))
    }
}
