package com.portist.core

import kotlinx.coroutines.sync.withLock

/* الفواتير والعروض والتكاليف والترحيل والمستخدمون والإعدادات على الخادم */


internal fun op(k: String, id: String, v: Any?) = doc("k" to k, "id" to id, "v" to v)
internal fun del(k: String, id: String) = doc("k" to k, "id" to id, "del" to true)

// ---------- الفواتير ----------
/** نتيجة الحفظ: الفاتورة كما على الخادم، وتنبيه إن تعذّر تحديث دليل العملاء أو المنتجات */
data class Saved(val invoice: Doc, val note: String?)

/** d بلا رقم = فاتورة جديدة يحجز لها الخادم رقماً؛ وإلا تعديل على النسخة ver التي فُتحت */
suspend fun Portist.saveInvoice(d0: Doc, st: String = d0.str("st").ifEmpty { "draft" }): Saved = writes.withLock {
    checkInvoice(d0)
    val name = d0.str("rcv").trim(); val customers = Customers(kv("pst_cust").getValue("pst_cust")); val known = customers.find(name)
    if (known == null) customers.byCode(d0.str("cref"))?.let { throw ApiException("الكود ${ltr(d0.str("cref"))} مسجّل للعميل «${own(it.str("name"))}». اختره من الدليل أو امسح الكود") }
    val cols = d0.docs("cols"); val numeric = cols.filter { it.str("t") == "num" || it.str("t") == "pct" }.map { it.str("id") }
    val rows = d0.docs("rows").map { r -> numeric.filter { r.str(it).isNotBlank() }.fold(r) { a, k -> a.with(k to tidy(r.str(k))) } }.filter { r -> r.any { (_, v) -> v.toString().trim('"').isNotBlank() } }
    val fresh = known ?: doc("id" to newId("c"), "name" to name, "phone" to d0.str("rphone"), "code" to d0.str("cref").trim().ifEmpty { customers.nextCode() }, "addr" to "", "notes" to "", "ts" to System.currentTimeMillis())
    var d = d0.with("rcv" to name, "cref" to d0.str("cref").trim().ifEmpty { fresh.str("code") }, "rows" to rows, "t" to invoiceTotal(cols, rows), "st" to st, "ts" to System.currentTimeMillis())
    if (d.str("code").isNotEmpty()) {
        val code = d.str("code"); val j = api.call("save", "code" to code, "d" to d.without("ver"), "isNew" to false, "bv" to d0.long("ver"))
        d = d.with("ver" to j.long("ver"), "st" to j.str("st").ifEmpty { st }, "pd" to (j["pd"] ?: d["pd"]))
    } else {
        var ok = false
        for (i in 0 until 3) {
            d = d.with("code" to api.call("next").str("code"))
            try { val j = api.call("save", "code" to d.str("code"), "d" to d, "isNew" to true); d = d.with("ver" to j.long("ver")); ok = true; break } catch (_: ExistsException) {} catch (e: NetworkException) {
                // انقطع الرد بعد الإرسال: قد تكون حُفظت، وإعادة المحاولة وقتها تنشئ فاتورة ثانية
                val there = try { invoice(d.str("code")) } catch (_: NetworkException) { throw ApiException("انقطع الاتصال أثناء الحفظ، وربما حُفظت الفاتورة ${ltr(d.str("code"))}. تحقق من قائمة الفواتير قبل إعادة المحاولة") } catch (_: ApiException) { throw e }
                if (there.long("ts") != d.long("ts") || there.str("rcv") != d.str("rcv")) throw e
                d = d.with("ver" to there.long("ver")); ok = true; break
            }
        }
        if (!ok) throw ApiException("تعذر حجز رقم للفاتورة. أعد المحاولة")
    }
    log("حفظ فاتورة", "${d.str("code")} · ${d.str("st")}")
    // بيانات الجهة تكمل الحقول الفارغة في الدليل ولا تستبدل الموجود، والبنود تُحفظ لاقتراحها لاحقاً
    var c = fresh; for ((f, k) in listOf("raddr" to "addr", "rphone" to "phone", "rmail" to "email", "rtax" to "tax")) if (c.str(k).isBlank() && d.str(f).isNotBlank()) c = c.with(k to d.str(f))
    val ops = (if (c != known) listOf(op("pst_cust", c.str("id"), c)) else emptyList()) + rows.filter { titleOf(it).isNotEmpty() }.associateBy(::titleOf).map { (n, r) -> op("pst_prod", n, r.without("name")) }
    val note = try { if (ops.isNotEmpty()) put(ops); null } catch (e: ApiException) { "حُفظت الفاتورة ${ltr(d.str("code"))}، لكن تعذّر تحديث دليل العملاء والمنتجات" }
    Saved(d, note)
}
/** يغيّر حالة الفاتورة أو قفلها على أحدث نسخة منها */
internal suspend fun Portist.patchInvoice(code: String, change: (Doc) -> Doc): Doc = writes.withLock {
    val d = invoice(code); val n = change(d).with("ts" to System.currentTimeMillis())
    val j = api.call("save", "code" to code, "d" to n.without("ver"), "isNew" to false, "bv" to d.long("ver"))
    n.with("ver" to j.long("ver"), "st" to j.str("st").ifEmpty { n.str("st") })
}
suspend fun Portist.issueInvoice(code: String): Doc = patchInvoice(code) { d ->
    if (d.str("st").ifEmpty { "draft" } != "draft") throw ApiException("الفاتورة صادرة من قبل")
    checkInvoice(d); if (invoiceTotal(d.docs("cols"), d.docs("rows")) <= 0) throw ApiException("لا تُصدر فاتورة إجماليها صفر"); d.with("st" to "sent")
}.also { log("حفظ فاتورة", "$code · ${it.str("st")}") }
/** فك القفل يُحفظ تاريخه داخل الفاتورة مع أول تعديل */
suspend fun Portist.unlockInvoice(code: String): Doc {
    if (!user().can("inv_unlock")) throw ApiException("لا تملك صلاحية فك قفل الفواتير")
    return invoice(code).also { if (it.str("st") == "void") throw ApiException("الفاتورة ملغاة") }.with("ul" to System.currentTimeMillis()).also { log("فك قفل فاتورة", code) }
}
suspend fun Portist.voidInvoice(code: String) {
    val all = invoices(); val i = all[code] ?: throw ApiException("الفاتورة غير موجودة")
    if (all.values.any { it.str("ref") == code && it.str("note").isNotEmpty() && it.str("st") != "void" }) throw ApiException("على هذه الفاتورة إشعارات. ألغِ الإشعارات أولاً")
    patchInvoice(code) { d ->
        if (d.num("pd") > .004 || d.strs("rcs").isNotEmpty()) throw ApiException("على الفاتورة دفعات. أزل توزيع وصولاتها عنها أولاً")
        if (d.str("st").ifEmpty { "draft" } == "draft") throw ApiException("المسودة تُحذف ولا تُلغى"); d.with("st" to "void")
    }
    log("إلغاء فاتورة", code)
    if (i.str("note").isNotEmpty() && i.str("ref").isNotEmpty()) restate(i.str("ref"))?.let { throw ApiException("أُلغي الإشعار، $it") }
}
suspend fun Portist.deleteDraft(code: String) = writes.withLock {
    if (invoice(code).str("st").ifEmpty { "draft" } != "draft") throw ApiException("تُحذف المسودات فقط. الفاتورة الصادرة تُلغى")
    api.call("del", "code" to code); log("حذف مسودة", code)
}

// ---------- عروض الأسعار ----------
suspend fun Portist.quotes(): Map<String, Doc> = kv("pst_qt").getValue("pst_qt")
/** base: السجل كما فُتح، أو null لعرض جديد */
suspend fun Portist.saveQuote(q0: Doc, base: Doc?): Doc = writes.withLock {
    val all = quotes(); val now = all[q0.str("id")]
    if (base != null && now == null) throw ApiException("حُذف هذا العرض من جهاز آخر")
    if (base != null && now!!.long("ts") != base.long("ts")) throw ApiException("عُدّل هذا العرض من جهاز آخر. افتحه من جديد ثم أعد التعديل")
    val lines = q0.docs("lines").filter { it.str("n").isNotBlank() || it.num("p") != 0.0 }.map { it.with("q" to tidy(it.str("q")), "p" to tidy(it.str("p"))) }
    var q = q0.with("lines" to lines, "cu" to q0.str("cu").trim(), "disc" to tidy(q0.str("disc")), "taxp" to tidy(q0.str("taxp")))
    if (base == null && all.values.any { it.str("code") == q.str("code") }) q = q.with("code" to nextQuoteCode(all))
    if (lines.any { it.str("n").isBlank() }) throw ApiException("اكتب وصف كل بند له سعر")
    checkQuote(q, all)
    q = q.with("t" to quoteSum(q).total, "by" to user().name, "ts" to System.currentTimeMillis()).without("_new")
    put(op("pst_qt", q.str("id"), q)); log("حفظ عرض سعر", q.str("code")); q
}
suspend fun Portist.deleteQuote(q: Doc) { put(del("pst_qt", q.str("id"))); log("حذف عرض سعر", q.str("code")) }
/** ينشئ مسودة فاتورة من العرض ويربطه بها؛ يعيد رقم الفاتورة */
suspend fun Portist.convertQuote(id: String): String {
    val q = quotes()[id] ?: throw ApiException("العرض غير موجود")
    if (q.str("inv").isNotEmpty()) throw ApiException("حُوّل هذا العرض من قبل إلى الفاتورة ${ltr(q.str("inv"))}")
    if (q.str("st") == "rejected") throw ApiException("العرض مرفوض. غيّر حالته أولاً")
    if (quoteSum(q).total <= 0) throw ApiException("إجمالي العرض صفر")
    val code = saveInvoice(invoiceFromQuote(q), "draft").invoice.str("code")
    try { put(op("pst_qt", id, q.with("inv" to code, "st" to "accepted", "ts" to System.currentTimeMillis()))) }
    catch (e: ApiException) { throw ApiException("أُنشئت الفاتورة ${ltr(code)}، لكن لم يُسجَّل رقمها على العرض. لا تحوّله مرة ثانية") }
    log("تحويل عرض سعر إلى فاتورة", "${q.str("code")} → $code")
    return code
}

// ---------- التكاليف ----------
/** يعدّل الجزء المالي وحده على أحدث نسخة من الشحنة، فلا يمسّ تعديلات غيره */
internal suspend fun Portist.patchFinance(code: String, change: (Doc) -> Doc): Doc = writes.withLock {
    for (i in 0 until 3) {
        val old = shipments()[code] ?: throw ApiException("الشحنة غير موجودة")
        try { return@withLock change(old.with("costs" to costsOf(old))).let { d -> val j = api.call("shsave", "code" to code, "d" to d, "isNew" to false, "fin" to 1); d.with("ver" to j.long("ver"), "ts" to j.long("ts")) } } catch (_: ConflictException) {}
    }
    throw ApiException("تعذر الحفظ لأن الشحنة تُعدَّل من جهاز آخر. أعد المحاولة")
}
/** بنود التكلفة إما داخل الشحنة، أو سجلات مستقلة لفاتورة بلا شحنة (target = "inv:رقمها") */
internal suspend fun Portist.patchCost(target: String, id: String, change: (Doc?) -> Doc?): Doc? {
    if (target.startsWith("inv:")) {
        val old = kv("pst_icost").getValue("pst_icost")[id]; val n = change(old)
        if (n == null) put(del("pst_icost", id)) else put(op("pst_icost", id, n.with("inv" to target.substring(4))))
        return null
    }
    return patchFinance(target) { d -> val l = d.docs("costs"); val old = l.firstOrNull { it.str("id") == id }; val n = change(old); d.with("costs" to if (n == null) l.filter { it.str("id") != id } else if (old == null) l + n else l.map { if (it.str("id") == id) n else it }) }
}
internal val GONE get() = ApiException("حُذف هذا البند من جهاز آخر")

/** x: البند كما في النموذج؛ paid: null يُبقي الدفعات كما هي */
suspend fun Portist.saveCost(target: String, x: Doc, base: String, paid: Boolean?, payDate: String): Doc? {
    val amt = x.num("amt"); val cu = x.str("cur").ifEmpty { base }; val isNew = x.str("id").isEmpty(); val id = x.str("id").ifEmpty { x.str("nid").ifEmpty { newId("k") } } // nid: رقم يحجزه النموذج كي لا يتكرر البند عند إعادة المحاولة
    if (amt <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
    if (cu != base && x.num("fx") <= 0 && x.num("eq") <= 0) throw ApiException("اكتب سعر الصرف أو المبلغ المعادل بعملة ${own(base)}")
    var rec = doc("id" to id, "type" to x.str("type"), "desc" to x.str("desc").trim(), "sup" to x.str("sup").trim(), "date" to x.str("date"), "amt" to plain(amt), "cur" to cu, "cid" to x.str("cid"))
    if (cu != base) rec = if (x.num("eq") > 0) rec.with("eq" to tidy(x.str("eq"))) else rec.with("fx" to tidy(x.str("fx")))
    if (x.bool("rb")) rec = rec.with("rb" to true).let { if (x.str("rba").isBlank()) it else it.with("rba" to tidy(x.str("rba"))) }
    val r = patchCost(target, id) { old ->
        if (old == null && !isNew) throw GONE
        val pays = old?.docs("pays")?.ifEmpty { if (old.bool("pd")) listOf(doc("id" to newId("k"), "date" to old.str("pdDate").ifEmpty { today() }, "amt" to plain(old.num("amt")))) else emptyList() }.orEmpty()
        val n = JsonMerge((old ?: EMPTY).without("fx", "eq", "rb", "rba", "pd", "pdDate"), rec).with("pays" to pays)
        when (paid) { true -> costSettle(n, payDate); false -> costUnsettle(n); null -> costSync(n) }
    }
    log(if (isNew) "إضافة تكلفة شحنة" else "تعديل تكلفة شحنة", "$target · ${money(amt, cu)}")
    return r
}
suspend fun Portist.deleteCost(target: String, id: String): Doc? = patchCost(target, id) { null }.also { log("حذف تكلفة شحنة", target) }
suspend fun Portist.payCost(target: String, id: String, amount: Double, date: String, note: String): Doc? = patchCost(target, id) { old ->
    val x = old ?: throw GONE
    if (amount <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
    if (amount > costLeft(x) + .004) throw ApiException("المبلغ أكبر من المتبقي ${money(costLeft(x), x.str("cur"))}")
    costPay(x, amount, date, note)
}.also { log("دفعة لمورد", "$target · ${plain(r2(amount))}") }
suspend fun Portist.unpayCost(target: String, id: String): Doc? = patchCost(target, id) { costUnsettle(it ?: throw GONE) }.also { log("إلغاء تسديد تكلفة", target) }
suspend fun Portist.saveAllocation(code: String, alloc: String): Doc = patchSetup(code) { it.copy(alloc = alloc) }
/** سعر صرف فاتورة بعملة أخرى مقابل عملة الشحنة */
suspend fun Portist.saveInvoiceRate(ship: String, inv: String, rate: Double): Doc { if (rate <= 0) throw ApiException("اكتب سعر الصرف"); return patchSetup(ship) { it.copy(rates = it.rates.with(inv to plain(rate)), equals = it.equals.without(inv)) } }
/** أو المعادل نفسه بعملة الشحنة حين يُعرف المبلغ لا السعر */
suspend fun Portist.saveInvoiceEqual(ship: String, inv: String, equal: Double): Doc { if (equal <= 0) throw ApiException("اكتب المبلغ المعادل"); return patchSetup(ship) { it.copy(equals = it.equals.with(inv to plain(r2(equal))), rates = it.rates.without(inv)) } }
private suspend fun Portist.patchSetup(code: String, f: (FinSetup) -> FinSetup) = patchFinance(code) { d -> val s = f(finSetup(d)); d.with("fin" to doc("alloc" to s.alloc, "fxi" to s.rates, "fxe" to s.equals)).without("alloc", "fxi", "fxe") }

/** وصولات فواتير العملات الأخرى كاملةً، لأن القائمة لا تحمل فرق الصرف المقبوض */
suspend fun Portist.receiptsFor(invoices: Collection<String>): List<Doc> =
    if (!user().can("rc", "cust", "audit")) emptyList() else invoices.flatMap { invoice(it).strs("rcs") }.distinct().map { receipt(it).with("code" to it) }

// ---------- الترحيل ----------
/** يعيد فحص الشحنة بأحدث بيانات الخادم قبل تثبيت قيمها */
suspend fun Portist.postShipment(code: String): Doc {
    val u = user(); val sh = shipments()[code] ?: throw ApiException("الشحنة غير موجودة"); val k = kv("pst_cust", "pst_cod")
    val ledger = Ledger(invoices(), Customers(k.getValue("pst_cust"))); val policy = scalars("pst_revpol")["pst_revpol"].orEmpty()
    if (posted(sh)) throw ApiException("الشحنة مُرحَّلة من قبل")
    if (rawStage(sh) != "dn") throw ApiException("تُرحَّل الشحنة بعد تسليمها بالكامل")
    val foreign = ledger.links(sh).values.map { it.invoice }.filter { ledger.live(it) && it.num("pd") > 0 && it.str("cur").ifEmpty { "$" } != sh.str("cur").ifEmpty { "$" } }.map { it.str("code") }
    val s = settlement(sh, ledger, finance(sh, ledger, policy, receiptsFor(foreign)), u, k.getValue("pst_cod").values)
    if (s.block.isNotEmpty()) throw ApiException(s.block.first())
    return saveShipment(postedShipment(sh, s, ledger, u), "تخليص وترحيل شحنة").also { check(it) }
}
private suspend fun Portist.check(d: Doc) { if (!posted(shipments()[d.str("code")] ?: EMPTY)) throw ApiException("لم يقبل الخادم الترحيل. تحقق من صلاحية الترحيل") }
suspend fun Portist.reopenShipment(code: String): Doc {
    val u = user(); val sh = shipments()[code] ?: throw ApiException("الشحنة غير موجودة"); val done = rawStage(sh) == "dn"
    if (!posted(sh)) throw ApiException("الشحنة غير مُرحَّلة")
    if (done && !u.admin) throw ApiException("إعادة فتح شحنة مسلّمة للمدير فقط")
    return saveShipment(reopenedShipment(sh, u), if (done) "إعادة فتح شحنة" else "إلغاء ترحيل شحنة")
}
suspend fun Portist.deleteShipment(code: String) = writes.withLock {
    val sh = shipments()[code] ?: throw ApiException("الشحنة غير موجودة"); val l = Ledger(if (user().can("inv", "rc", "cust", "bal", "cost", "audit")) invoices() else emptyMap(), Customers(kv("pst_cust").getValue("pst_cust")))
    l.links(sh).values.map { it.invoice }.filter { it.str("st") != "void" }.let { if (it.isNotEmpty()) throw ApiException("الشحنة مرتبطة بفواتير: ${it.joinToString("، ") { i -> ltr(i.str("code")) }}") }
    // حمولات المستودع تعود إليه قبل حذف الشحنة كي لا تضيع
    if (cargoOf(sh).any { it.str("wid").isNotEmpty() }) throw ApiException("في الشحنة حمولات من المستودع. احذفها من الشحنة أولاً لتعود إليه")
    api.call("shdel", "code" to code); log("حذف شحنة", code)
}

// ---------- المستخدمون ----------
val PERMS = listOf(
    "ship" to "الشحنات: إنشاء وتعديل", "deliver" to "تسجيل تسليم الحمولات", "wh" to "المستودع", "ship_del" to "حذف الشحنات", "post" to "ترحيل الشحنات وإلغاء الترحيل",
    "bal" to "رؤية المبالغ المتبقية وأرصدة العملاء", "cost" to "تكاليف الشحنات وأرباحها", "inv" to "الفواتير: إنشاء وحفظ وإصدار", "inv_unlock" to "فك قفل الفواتير الصادرة", "inv_cancel" to "إلغاء الفواتير وحذف المسودات",
    "rc" to "وصولات الاستلام والدفعات", "rc_void" to "إلغاء الوصولات", "qt" to "عروض الأسعار", "cust" to "دليل العملاء وكشوف الحسابات", "audit" to "فحص التطابق المحاسبي",
    "cm" to "التعليقات", "tk" to "المهام", "tkm" to "إدارة المهام", "ch" to "الدردشة", "xs" to "نظام ستوك التصديرات",
    "settings" to "الإعدادات", "users" to "إدارة المستخدمين وسجل العمليات", "backup" to "النسخ الاحتياطي", "reset" to "تصفير جميع البيانات")
val PRESETS = listOf(
    "محاسب" to setOf("bal", "cost", "inv", "inv_unlock", "inv_cancel", "rc", "rc_void", "qt", "cust", "audit", "backup"),
    "عمليات" to setOf("ship", "deliver", "wh", "cm", "tk", "ch"), "كل الصلاحيات" to PERMS.map { it.first }.toSet(), "بلا صلاحيات" to emptySet())

/** ما يُسمح لي بفعله بحساب آخر، بقواعد الخادم نفسها */
class UserRules(val all: List<Doc>, val me: User) {
    private val mineTop = all.any { it.str("id") == me.id && it.bool("super") }
    /** يوجد مدير أعلى وأنا لست هو: المدراء يعدّلهم هو وحده */
    private val locked = !mineTop && all.any { it.bool("super") && active(it) }
    fun active(x: Doc) = x["active"] == null || x.bool("active")
    fun top(x: Doc) = x.bool("super")
    fun isMe(x: Doc) = x.str("id") == me.id
    fun canEdit(x: Doc) = !(top(x) && !isMe(x)) && !(locked && x.bool("admin") && !isMe(x))
    fun canSetAdmin(x: Doc) = !locked && !top(x)
    fun canStop(x: Doc) = !top(x) && !isMe(x)
    fun canDelete(x: Doc) = canEdit(x) && !top(x) && !isMe(x)
    fun lastAdmin(x: Doc) = x.bool("admin") && active(x) && all.none { it.bool("admin") && active(it) && it.str("id") != x.str("id") }
}
private const val PW = "abcdefghjkmnpqrstuvwxyz23456789"
fun newPassword(): String = java.security.SecureRandom().let { r -> (1..9).map { PW[r.nextInt(PW.length)] }.joinToString("") }
private fun salt(): String = java.security.SecureRandom().let { r -> (1..16).map { "0123456789abcdef"[r.nextInt(16)] }.joinToString("") }

suspend fun Portist.users(): List<Doc> = api.call("ulist").docs("items")
/** يعيد رمز دخول جديداً إن كان الحساب المعدَّل هو حسابي */
suspend fun Portist.saveUser(u0: Doc, password: String, rules: UserRules): String? {
    val isNew = u0.str("id").isEmpty(); val name = u0.str("name").trim(); val login = u0.str("user").trim()
    if (name.isEmpty()) throw ApiException("اكتب اسم المستخدم")
    if (login.isEmpty()) throw ApiException("اكتب اسم الدخول")
    if (rules.all.any { it.str("id") != u0.str("id") && it.str("user").equals(login, true) }) throw ApiException("اسم الدخول مستخدم لحساب آخر")
    if (isNew && password.isEmpty()) throw ApiException("اكتب كلمة سر")
    if (password.isNotEmpty() && password.length < 6) throw ApiException("كلمة السر 6 أحرف على الأقل")
    val old = rules.all.firstOrNull { it.str("id") == u0.str("id") }
    if (old != null && rules.lastAdmin(old) && (!u0.bool("admin") || !rules.active(u0))) throw ApiException("لا يمكن إيقاف آخر مدير")
    val cust = u0.str("role") == "cust"
    if (cust && u0.strs("custIds").isEmpty()) throw ApiException("اختر عميلاً واحداً على الأقل لهذا الحساب")
    var u = u0.with("name" to name, "user" to login, "id" to u0.str("id").ifEmpty { newId("c") }, "active" to rules.active(u0), "ts" to System.currentTimeMillis()).without("super", "hash", "hash2")
    if (cust) u = u.with("admin" to false, "perms" to emptyList<String>()) else { u = u.without("role", "custIds", "fin"); if (u.bool("admin")) u = u.with("perms" to emptyList<String>()) }
    if (password.isNotEmpty()) salt().let { s -> u = u.with("salt" to s, "hash" to sha256("$s|$password")) }
    val j = api.call("usave", "user" to u); log(if (isNew) "إضافة مستخدم" else "تعديل مستخدم", login)
    return j.str("tok").ifEmpty { null }
}
suspend fun Portist.deleteUser(u: Doc) { api.call("udel", "id" to u.str("id")); log("حذف مستخدم", u.str("user")) }
/** self: بيانات الحساب من جلسته. حساب العميل لا يصل إلى قائمة المستخدمين فيُرسل بياناته هو */
suspend fun Portist.changePassword(old: String, new: String, self: Doc): String {
    val mine = user(); val me = (if (mine.customer) self else users().firstOrNull { it.str("id") == mine.id }) ?: throw ApiException("الحساب غير موجود")
    if (new.length < 6) throw ApiException("كلمة السر الجديدة 6 أحرف على الأقل")
    try { login(me.str("user"), old) } catch (e: ApiException) { throw if ("غير صحيحة" in e.message!!) ApiException("كلمة السر الحالية غير صحيحة") else e }
    val s = salt(); val tok = api.call("usave", "user" to me.without("super").with("salt" to s, "hash" to sha256("$s|$new"), "ts" to System.currentTimeMillis()), "self" to 1).str("tok")
    if (!mine.customer) log("تغيير كلمة السر", me.str("user"))
    return tok
}
/** سجل عمليات الموظفين، الأحدث أولاً */
suspend fun Portist.activity(): List<Doc> = kv("pst_log").getValue("pst_log").values.sortedByDescending { it.long("t") }.take(300)

// ---------- الإعدادات ----------
suspend fun Portist.saveCurrency(c: Doc, now: Currencies) {
    val tok = c.str("tok").trim(); val old = now.all[tok]
    if (tok.isEmpty()) throw ApiException("اكتب رمز العملة")
    if (c.str("ar").isBlank() && c.str("en").isBlank()) throw ApiException("اكتب اسم العملة")
    if (c.str("id").isEmpty() && old != null) throw ApiException("الرمز ${own(tok)} موجود في الجدول")
    if (c.num("rate") < 0) throw ApiException("السعر لا يكون سالباً")
    val name = c.str("ar").trim().ifEmpty { c.str("en").trim() }
    val n = c.with("id" to tok, "tok" to tok, "iso" to c.str("iso").trim().uppercase(), "ar" to name, "en" to c.str("en").trim().ifEmpty { name }, "tr" to c.str("tr").ifEmpty { c.str("en").trim().ifEmpty { name } }, "rate" to tidy(c.str("rate")), "o" to (c["o"] ?: js(now.all.size)))
    // أول تعديل يحفظ الجدول القياسي كله، وإلا اختفت بقية العملات من الموقع
    put((if (now.stored) emptyMap() else now.all).plus(tok to n).map { (k, v) -> op("pst_curr", k, v) }); log("تعديل العملات", tok)
}
suspend fun Portist.savePolicy(v: String) { put(op("pst_revpol", "", v)); log("تعديل السياسة المحاسبية", v) }
suspend fun Portist.saveFooter(v: String) { put(op("pst_foot", "", v)); log("تعديل تذييل المستندات", "") }
