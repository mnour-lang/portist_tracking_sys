package com.portist.core

/* عمليات على السجلات: الموردون، ربط الفواتير بالحمولات، المستودع، العملاء ومستلموهم، تواريخ المراحل، والتحقق من الفاتورة المطبوعة */

// ---------- التكاليف ----------
/** يسدّد كل المتبقي لمورد واحد بتاريخ اليوم، ويعيد عدد البنود المسدَّدة. البند المدفوع لا يُمسّ */
suspend fun Portist.settleSupplier(name: String, lines: List<CostAt>, date: String = today()): Int {
    var n = 0
    fun pay(x: Doc) = if (costLeft(x) > .004) costSettle(x, date).also { n++ } else x
    for ((target, l) in lines.filter { norm(it.x.str("sup")) == norm(name) && costLeft(it.x) > .004 }.groupBy { it.target }) {
        val ids = l.map { it.x.str("id") }.toSet()
        if (target.startsWith("inv:")) ids.forEach { id -> patchCost(target, id) { it?.let(::pay) } }
        else { val before = n; patchFinance(target) { d -> n = before; d.with("costs" to d.docs("costs").map { if (it.str("id") in ids) pay(it) else it }) } } // يعاد عند التعارض، فيُعاد العدّ معه
    }
    if (n > 0) log("تسديد تكاليف مورد", name.ifBlank { "—" })
    return n
}
suspend fun Portist.deletePayment(target: String, id: String, payment: String): Doc? = patchCost(target, id) { old ->
    val x = old ?: throw GONE
    if (x.docs("pays").none { it.str("id") == payment }) throw ApiException("حُذفت هذه الدفعة من جهاز آخر")
    costSync(x.with("pays" to x.docs("pays").filter { it.str("id") != payment }))
}.also { log("حذف دفعة مورد", target) }

/** أجرة الشحن المكتوبة في الشحنة محسوبة تلقائياً ولا بند لها بعد */
fun freightIsAuto(sh: Doc) = sh.num("freight") > 0 && cargoOf(sh).all { it.str("sm").isBlank() } && sh.docs("costs").none { it.str("type") == COST_TYPES[0] }
/** يحوّل أجرة الشحن إلى بند تكلفة عادي كي يُسجَّل مورّده ودفعاته */
suspend fun Portist.freightToCost(code: String): Doc = patchFinance(code) { d ->
    if (!freightIsAuto(d)) throw ApiException("لأجرة الشحن بند مسجّل من قبل")
    d.with("costs" to d.docs("costs") + doc("id" to newId("k"), "type" to COST_TYPES[0], "desc" to "أجرة الشحن الدولي", "sup" to "", "date" to today(), "amt" to plain(d.num("freight")), "cur" to curOf(d), "cid" to "", "pd" to false, "pdDate" to ""))
}.also { log("تحويل أجرة الشحن إلى بند", code) }

// ---------- ربط الفواتير بالحمولات ----------
enum class LinkIssue(val label: String) { NAME("مرتبطة بالاسم فقط"), LOST("الحمولة المرتبطة لم تعد موجودة"), MANY("أكثر من حمولة لنفس العميل"), NONE("لا حمولة بهذا الاسم في الشحنة") }
/** cargo: الحمولة المطابقة بوضوح، حين يكفي تثبيتها */
class LinkCase(val invoice: Doc, val ship: Doc?, val issue: LinkIssue, val cargo: Doc?)

/** الفواتير التي يعتمد ربطها على الاسم التجاري، فيضيع إن تغيّر الاسم أو تكرّر */
fun linkCases(ships: Map<String, Doc>, ledger: Ledger): List<LinkCase> {
    val ids = ships.values.flatMap(::cargoOf).map { it.str("id") }.toSet(); val links = HashMap<String, Map<String, Link>>()
    return ledger.invoices.values.filter { it.str("st") != "void" }.sortedByDescending { it.str("code") }.mapNotNull { i ->
        val sh = ships[i.str("ship")]
        if (i.str("cons").isNotEmpty()) return@mapNotNull if (i.str("cons") in ids) null else LinkCase(i, sh, LinkIssue.LOST, null)
        if (sh == null) return@mapNotNull null
        val code = i.str("code"); if (cargoOf(sh).any { code in typedInvoices(it) }) return@mapNotNull null
        val l = links.getOrPut(sh.str("code")) { ledger.links(sh) }[code]
        if (l != null && l.to.size == 1) LinkCase(i, sh, LinkIssue.NAME, cargoOf(sh)[l.to[0].first]) else LinkCase(i, sh, if (l != null) LinkIssue.MANY else LinkIssue.NONE, null)
    }
}
/** الربط وحده يتغيّر، ولو كانت الفاتورة صادرة أو مسدّدة */
suspend fun Portist.linkInvoice(code: String, ship: String, cargo: String): Doc = relink(code, ship, cargo).also { log("ربط فاتورة بحمولة", code) }
suspend fun Portist.confirmLinks(l: List<LinkCase>): Int {
    var n = 0
    try { for (c in l) if (c.ship != null && c.cargo != null) { relink(c.invoice.str("code"), c.ship.str("code"), c.cargo.str("id")); n++ } }
    finally { if (n > 0) log("تثبيت ربط الفواتير بالحمولات", "$n") }
    return n
}
private suspend fun Portist.relink(code: String, ship: String, cargo: String) = patchInvoice(code) { it.with("ship" to ship, "cons" to cargo) }

// ---------- المستودع ----------
val UNITS = listOf("كرتون", "باليت", "كيس", "صندوق", "برميل", "لفة", "قطعة")
/** السجل أولاً ثم صوره: إن انقطع الاتصال بينهما فلا تضيع صور حمولة باقية */
suspend fun Portist.deleteLoad(id: String) {
    val r = kv("pst_wh").getValue("pst_wh")[id] ?: return
    if (loadedIn(r, shipments()) != null) throw ApiException("الحمولة محمّلة في الشحنة ${ltr(r.str("ship"))}. احذفها منها أولاً لتعود إلى المستودع")
    put(del("pst_wh", id)); log("حذف حمولة مستودع", r.str("code"))
    try { photos("WH").filter { it.cid == id }.forEach { deletePhoto(it.id) } } catch (e: SessionExpired) { throw e } catch (_: ApiException) {}
}
/** المستحق على الحمولة: السعر والمدفوع والعملة تبقى قابلة للتعديل بعد التحميل */
suspend fun Portist.saveLoadAmounts(id: String, price: String, paid: String, cur: String): Doc {
    val r = kv("pst_wh").getValue("pst_wh")[id] ?: throw ApiException("حُذفت هذه الحمولة من جهاز آخر"); checkAmounts(parseNum(price), parseNum(paid))
    val n = r.with("pr" to tidy(price), "pd" to tidy(paid), "pcu" to cur, "by" to user().name, "ts" to System.currentTimeMillis())
    put(op("pst_wh", id, n)); log("حفظ حمولة مستودع", r.str("code")); return n
}
internal fun checkAmounts(price: Double, paid: Double) {
    if (price < 0 || paid < 0) throw ApiException("المبالغ لا تكون سالبة")
    if (paid > 0 && price <= 0) throw ApiException("اكتب سعر البيع قبل المبلغ المستلم")
    if (price > 0 && paid > price + .005) throw ApiException("المبلغ المستلم أكبر من سعر البيع")
}

// ---------- العملاء ----------
suspend fun Portist.deleteCustomer(id: String) {
    val cs = Customers(kv("pst_cust").getValue("pst_cust")); val c = cs.all[id] ?: return
    val a = accountOf(c, invoices().values, receipts().values, shipments().values, cs)
    if (a.invoices.isNotEmpty() || a.receipts.isNotEmpty() || a.cargo.isNotEmpty()) throw ApiException("لا يمكن حذف عميل له فواتير أو وصولات أو حمولات")
    if (kv("pst_wh")["pst_wh"].orEmpty().values.any { it.str("ci") == id }) throw ApiException("لا يمكن حذف عميل له حمولات في المستودع")
    put(del("pst_cust", id)); log("حذف عميل", c.str("name"))
}
/** كود لكل عميل بلا كود، الأقدم أولاً. يعيد عددهم */
suspend fun Portist.generateCodes(): Int {
    val all = kv("pst_cust").getValue("pst_cust"); val re = Regex("^C-(\\d+)$", RegexOption.IGNORE_CASE)
    var n = all.values.mapNotNull { re.find(it.str("code").trim())?.groupValues?.get(1)?.toLongOrNull() }.maxOrNull() ?: 0
    val ops = all.values.filter { it.str("code").isBlank() }.sortedBy { it.long("ts") }.map { op("pst_cust", it.str("id"), it.with("code" to "C-" + (++n).toString().padStart(4, '0'))) }
    ops.chunked(400).forEach { put(it) }; if (ops.isNotEmpty()) log("توليد أكواد العملاء", "${ops.size}")
    return ops.size
}

/**
 * بيانات المرسل من بطاقة العميل المختار (now)، وقد كانت من بطاقة سابقه (before): المكتوب يدوياً لا يتغيّر.
 * في الشحنة قد يكون المرسل غير العميل، فلا تُملأ إلا وهي فارغة كلها. وفي المستودع المرسل هو العميل، فيُملأ كل فارغ.
 */
fun senderFrom(c: Doc, before: Doc?, now: Doc?, warehouse: Boolean = false): Doc {
    if (now == null) return c
    val card = listOf("snN" to "name", "snP" to "phone", "snA" to "addr").drop(if (warehouse) 1 else 0); val none = card.all { (k, _) -> c.str(k).isBlank() }
    return card.fold(c) { a, (k, f) -> val v = c.str(k).trim(); if (none || (warehouse && v.isEmpty()) || (v.isNotEmpty() && v == before?.str(f)?.trim())) a.with(k to now.str(f)) else a }
}
/** اختيار مستلم محفوظ يملأ الفارغ من بياناته، ولا يغيّر المكتوب */
fun fillReceiver(c: Doc, l: List<Receiver>): Doc { val r = l.firstOrNull { norm(it.name) == norm(c.str("rcN")) } ?: return c; return listOf("rcP" to r.phone, "rcC" to r.city, "rcA" to r.address).fold(c) { a, (k, v) -> if (v.isNotEmpty() && a.str(k).isBlank()) a.with(k to v) else a } }

/** مستلم محفوظ عند عميل */
data class Receiver(val name: String, val phone: String = "", val city: String = "", val address: String = "") { val hint get() = listOf(own(city), ltr(phone)).filter { it.isNotEmpty() }.joinToString("، ") }
fun receiversOf(c: Doc?): List<Receiver> = c?.docs("recv").orEmpty().map { Receiver(it.str("n"), it.str("p"), it.str("c"), it.str("a")) }
fun withReceivers(c: Doc, l: List<Receiver>): Doc = c.with("recv" to l.map { doc("n" to it.name, "p" to it.phone, "c" to it.city, "a" to it.address) })
/** يضيف المستلم أو يكمّل بياناته؛ الفارغ لا يمحو المحفوظ. null: لا جديد */
fun addReceiver(c: Doc, r0: Receiver): Doc? {
    val r = Receiver(r0.name.trim(), r0.phone.trim(), r0.city.trim(), r0.address.trim()); if (r.name.isEmpty()) return null
    val l = receiversOf(c); val i = l.indexOfFirst { norm(it.name) == norm(r.name) }; if (i < 0) return withReceivers(c, (l + r).takeLast(200))
    val o = l[i]; val m = o.copy(phone = r.phone.ifEmpty { o.phone }, city = r.city.ifEmpty { o.city }, address = r.address.ifEmpty { o.address })
    return if (m == o) null else withReceivers(c, l.toMutableList().also { it[i] = m })
}
/** يتبع حفظ حمولة؛ تعذّره لا يُفشلها. later: عملية تُعاد من قائمة الإرسال، فانقطاع الاتصال يُكمَل لاحقاً */
suspend fun Portist.rememberReceiver(customer: String, r: Receiver, later: Boolean = false) {
    if (r.name.isBlank()) return
    try { Customers(kv("pst_cust").getValue("pst_cust")).let { it.find(customer) ?: it.byCode(customer) }?.let { addReceiver(it, r) }?.let { put(op("pst_cust", it.str("id"), it.with("ts" to System.currentTimeMillis()))) } }
    catch (e: SessionExpired) { throw e } catch (e: ApiException) { if (later && e is NetworkException) throw e }
}

private val FILLER = setOf("شركة", "مؤسسة", "محل", "متجر", "مكتب", "السيد", "ابو", "أبو", "ام", "للتجارة", "التجارية", "العامة", "co", "ltd", "company")
private fun distance(a: String, b: String): Int {
    if (a == b) return 0; if (a.isEmpty() || b.isEmpty()) return a.length + b.length
    var p = IntArray(b.length + 1) { it }
    for (i in 1..a.length) { val c = IntArray(b.length + 1); c[0] = i; for (j in 1..b.length) c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = c }
    return p[b.length]
}
/** عملاء مسجّلون يشبه اسمهم ما كُتب: احتواء، ثم خطأ إملائي، ثم كلمة مشتركة */
fun Customers.near(name: String): List<Doc> {
    val k = norm(name); if (k.length < 3) return emptyList()
    fun words(s: String) = norm(s).split(" ").filter { it.isNotEmpty() && it !in FILLER }
    val kw = words(name)
    return all.values.mapNotNull { c ->
        val ck = norm(c.str("name")); if (ck == k) return@mapNotNull null
        val s = if (k in ck || ck in k) 3 else if (distance(ck, k) <= maxOf(1, maxOf(ck.length, k.length) / 4)) 2 else if (words(c.str("name")).let { w -> kw.any { it in w && it.length >= 3 } }) 1 else 0
        if (s == 0) null else c to s
    }.sortedByDescending { it.second }.take(4).map { it.first }
}

// ---------- تواريخ المراحل ----------
/** أول مرحلة سُجّل لها تاريخ أسبق من مرحلة قبلها */
fun outOfOrder(sh: Doc): Stage? {
    val at = Stage.entries.associateWith { s -> sh.docs("hist").firstOrNull { it.str("st") == s.key }?.str("date").orEmpty() }.filter { it.value.isNotEmpty() }.toList()
    return at.firstOrNull { (s, d) -> at.any { it.first.ordinal < s.ordinal && d < it.second } }?.first
}
suspend fun Portist.saveStageDate(sh: Doc, st: Stage, date: String): Doc {
    if (date.isEmpty()) throw ApiException("اختر التاريخ"); val h = sh.docs("hist")
    return saveShipment(sh.with("hist" to if (h.any { it.str("st") == st.key }) h.map { if (it.str("st") == st.key) it.with("date" to date) else it } else h + doc("st" to st.key, "date" to date)), "تعديل تاريخ مرحلة")
}

// ---------- التحقق من فاتورة مطبوعة ----------
enum class Seal(val label: String) { BAD("هذا الرمز ليس رمز فاتورة من النظام"), MISSING("لا توجد في النظام فاتورة بهذا الرقم"), SAME("الفاتورة مطابقة للمحفوظة في النظام"), DIFFERENT("بيانات الورقة لا تطابق الفاتورة المحفوظة") }
data class Checked(val seal: Seal, val invoice: Doc? = null, val date: String = "", val total: String = "")
/** يقارن نص رمز QR المطبوع بالفاتورة المحفوظة الآن */
suspend fun Portist.verify(text: String): Checked {
    val p = text.trim().split("|"); if (p.size < 5 || p[0] != "PORTIST" || p[1].isBlank()) return Checked(Seal.BAD)
    val d = try { invoice(p[1]) } catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e } catch (e: ApiException) { if (e.message == "غير موجود") return Checked(Seal.MISSING, null, p[2], p[3]) else throw e }
    return Checked(if (qrOf(p[1], d.str("date"), d.num("t"), d.str("cur")) == p.take(5).joinToString("|")) Seal.SAME else Seal.DIFFERENT, d.with("code" to p[1]), p[2], p[3])
}
