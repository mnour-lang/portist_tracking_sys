package com.portist.core

/** بوابة العميل: قراءة فقط. الخادم يرسل بيانات العملاء المربوطين بالحساب وحدهم، ولا يقبل من حساب العميل غير هذه الطلبات */
suspend fun Portist.portal(): Doc = api.call("ptl")
suspend fun Portist.portalInvoice(code: String): Doc = api.call("ptlinv", "code" to code).obj("d")

/** بيانات البوابة كما تُعرض للعميل */
class Portal(raw: Doc) {
    val customers = raw.docs("cust")
    /** يرى فواتيره ورصيده */
    val accounts = raw.bool("fin")
    val ships = raw.docs("ships")
    /** ما استُلم منه ولم يُحمَّل في شحنة بعد، الأحدث أولاً */
    val stock = raw.docs("wh")
    val invoices = raw.docs("inv").sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") })
    val receipts = raw.docs("rc").sortedWith(compareByDescending<Doc> { it.str("date") }.thenByDescending { it.str("code") })
    /** لكل عملة: إجمالي الفواتير والمدفوع منها */
    val balance = raw.obj("bal").entries.map { (cur, v) -> Triple(cur, r2((v as Doc).num("t")), r2(v.num("pd"))) }
    fun stages() = ships.associate { it.str("code") to it.str("st") }

    companion object {
        /** حصة العميل من الشحنة سُلّمت كلها، ولو بقيت فيها بضاعة لغيره */
        fun received(sh: Doc) = cargoOf(sh).let { l -> l.isNotEmpty() && l.all { it.num("pk") > 0 && it.num("done") >= it.num("pk") } }
        fun stage(sh: Doc) = if (received(sh)) Stage.DELIVERED else Stage.of(sh.str("st"))
        /** cr: مجموع الإشعارات الدائنة على الفاتورة كما يرسله الخادم */
        fun remaining(i: Doc) = r2(i.num("t") - i.num("pd") - i.num("cr"))
        fun hit(q: String, sh: Doc) = norm(q).let { k -> k.isEmpty() || norm((listOf("code", "bl", "cont", "from", "to").map(sh::str) + cargoOf(sh).flatMap { c -> listOf("goods", "cust", "wcode", "rcN").map(c::str) }).joinToString(" ")).contains(k) }
        fun hitLoad(q: String, w: Doc) = norm(q).let { k -> k.isEmpty() || norm(listOf("code", "goods", "cust", "rcN", "rcC").joinToString(" ", transform = w::str)).contains(k) }
        /** تغيّر حالة الشحنات منذ آخر مرة رآها العميل: شحنة جديدة أو مرحلة جديدة */
        fun changes(old: Map<String, String>, now: Map<String, String>) = now.filter { (k, v) -> v.isNotEmpty() && old[k] != v }.map { (k, v) -> "شحنتك ${ltr(k)}: ${Stage.of(v).label}" }
    }
}
