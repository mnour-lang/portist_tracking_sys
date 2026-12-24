package com.portist.core

/* التعليقات والمهام والدردشة: للموظفين فقط، والخادم يتحقق من صلاحية كل سجل */

/** السجلات التي يُعلَّق عليها وتُربط بها مهمة أو تُرفق برسالة، ومن يراها */
enum class Record(val key: String, val label: String, private vararg val perms: String) {
    SHIPMENT("shipment", "شحنة", "ship", "deliver", "cost", "wh"), LOAD("wh", "حمولة مستودع", "wh"), INVOICE("invoice", "فاتورة", "inv"), RECEIPT("receipt", "وصل", "rc"), CUSTOMER("customer", "عميل", "cust", "inv", "ship");
    fun seenBy(u: User) = u.can(*perms)
    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } }
}

// ---------- التعليقات ----------
suspend fun Portist.comments(type: String, id: String) = api.call("cmlist", "rt" to type, "rid" to id).docs("items")
/** names: من اختير من قائمة الزملاء. لا يُشار إلا إلى من بقي اسمه في النص */
suspend fun Portist.addComment(type: String, id: String, body: String, names: Map<String, String> = emptyMap()) { api.call("cmadd", "rt" to type, "rid" to id, "body" to body, "men" to names.filter { "@${it.value}" in body }.keys) }
suspend fun Portist.editComment(id: String, body: String) { api.call("cmedit", "id" to id, "body" to body) }
suspend fun Portist.deleteComment(id: String) { api.call("cmdel", "id" to id) }
suspend fun Portist.pinComment(id: String, on: Boolean) { api.call("cmpin", "id" to id, "pin" to on) }
/** الكاتب يعدّل تعليقه أو يحذفه خلال ربع ساعة، والمدير في أي وقت */
fun mayChange(c: Doc, u: User, now: Long = System.currentTimeMillis()) = u.admin || (c.str("uid") == u.id && now - c.long("ts") < 15 * 60_000L)

// ---------- المهام ----------
suspend fun Portist.staff() = api.call("tkstaff").docs("items")
suspend fun Portist.tasks(all: Boolean) = api.call("tklist", "scope" to if (all) "all" else "mine").docs("items")
suspend fun Portist.tasksOn(type: String, id: String) = api.call("tklist", "rt" to type, "rid" to id).docs("items")
suspend fun Portist.saveTask(t: Doc) { api.call("tksave", "task" to t) }
suspend fun Portist.deleteTask(id: String) { api.call("tkdel", "id" to id) }

enum class Due(val label: String) { LATE("متأخرة"), TODAY("اليوم"), SOON("القادمة"), NONE("بلا موعد"), DONE("المنجزة آخر 14 يوماً") }
fun dueOf(t: Doc, today: String): Due { val d = t.str("due"); return if (t.str("st") == "done") Due.DONE else if (d.isEmpty()) Due.NONE else if (d < today) Due.LATE else if (d == today) Due.TODAY else Due.SOON }

/** القواعد التي ينشئ بها الخادم مهاماً من نفسه */
enum class TaskRule(val key: String, val label: String, val hint: String) {
    ARRIVED("ar", "وصول شحنة", "مهمة «تخليص الشحنة» عند وصولها أو دخولها التخليص الجمركي"), OVERDUE("ov", "فاتورة متأخرة", "مهمة تحصيل عند تجاوز استحقاق فاتورة غير مسددة"),
    STORED("wh", "حمولة راكدة في المستودع", "مهمة عند بقاء حمولة في المستودع دون تحميلها"), OWED("dl", "مبلغ غير مسدد بعد التسليم", "مهمة تحصيل عند تسليم حمولة وعليها مبلغ متبقٍّ")
}
suspend fun Portist.taskRules(): Doc = api.call("tkcfg").obj("rules")
/** يحفظ القواعد ويشغّلها الآن، ويعيد عدد المهام التي أُنشئت */
suspend fun Portist.saveTaskRules(r: Doc): Int = api.call("tkcfg", "set" to r, "run" to 1).num("made").toInt()

// ---------- الدردشة ----------
suspend fun Portist.chats() = api.call("chlist")
/** الاسم المحفوظ للمحادثة العامة بالعربية دائماً، والثنائية باسم الطرف الآخر */
fun chatName(c: Doc): String = if (c.str("kind") == "gen") "عام" else c.str("name").ifEmpty { "محادثة" }
suspend fun Portist.messages(id: String) = api.call("chmsgs", "id" to id).docs("items")
suspend fun Portist.send(id: String, body: String, ref: Pair<Record, String>? = null) { api.call("chsend", *listOfNotNull("id" to id, "body" to body, ref?.let { "ref" to doc("rt" to it.first.key, "rid" to it.second) }).toTypedArray()) }
suspend fun Portist.deleteMessage(chat: String, id: String) { api.call("chdel", "id" to chat, "mid" to id) }
suspend fun Portist.openDm(userId: String): String = api.call("chnew", "kind" to "dm", "mem" to listOf(userId)).str("id")
suspend fun Portist.newGroup(name: String, members: Collection<String>): String = api.call("chnew", "kind" to "gp", "name" to name.trim(), "mem" to members).str("id")
