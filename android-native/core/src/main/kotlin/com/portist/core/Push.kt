package com.portist.core

/*
 * التنبيهات الفورية من جهة الخادم (lib/fcm.js): رسالة عبر Google تقول أي نوع من الأخبار استجد وأرقام إشعارات التسليم فقط،
 * والتطبيق يجلب التفاصيل من الخادم بجلسة صاحبه.
 */

/** نوع الخبر كما تكتبه الرسالة. ALL: فحص كل شيء، كالفحص الدوري أو رسالة من خادم أحدث */
enum class Ping(val key: String) {
    NOTICE("dlv"), CHAT("ch"), MENTION("men"), TASK("tk"), OVERDUE("over"), STAGE("sh"), TEST("test"), ALL("");
    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ALL }
}

/** on: لدى الخادم مفتاح Firebase يقبله Google، فسيرسل إلى الجوال فوراً. why: سبب غيابه، يقوله الخادم للمدير وحده */
data class PhoneLine(val on: Boolean, val why: String = "")
/** يسجّل هذا الجوال باسم من دخل */
suspend fun Portist.phoneOn(id: String, version: String): PhoneLine = api.call("pushphone", "id" to id, "v" to version).let { PhoneLine(it.bool("on"), it.str("why")) }
suspend fun Portist.phoneOff(id: String) { api.call("pushphoneoff", "id" to id) }
/** يطلب من الخادم تنبيهاً تجريبياً إلى هذا الجوال وحده. يرمي سبب التعذر كما يقوله الخادم */
suspend fun Portist.phoneTest(id: String) { api.call("pushphonetest", "id" to id) }

/** ما ينتظر من نوع واحد: عدده ووقت أحدثه (صفر من خادم أقدم لا يرسله) */
data class Pile(val count: Long, val at: Long = 0) {
    /** رسالة جديدة بعد قراءة ما قبلها خبر جديد ولو بقي العدد نفسه. old: كما عُرف آخر مرة على هذا الجوال، وtold: قال الخادم إن من هذا النوع جديداً */
    fun newer(old: Pile, told: Boolean = false) = count > 0 && (count > old.count || at > old.at && (told || old.at > 0))
}
fun piles(inbox: Doc): Map<Ping, Pile> { val at = inbox.obj("at"); val tk = inbox.obj("tk")
    return mapOf(Ping.CHAT to Pile(inbox.long("ch"), at.long("ch")), Ping.MENTION to Pile(inbox.long("men"), at.long("men")), Ping.TASK to Pile(tk.long("open"), at.long("tk")), Ping.OVERDUE to Pile(tk.long("over")))
}
