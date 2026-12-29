package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock

/* الوصولات الكاملة وتحصيلات التسليم كما في الموقع (src/js/30-payments-customers.js و e0-cod.js) */

/** فاتورة غير مسددة؛ left يشمل ما وزّعه عليها الوصل المفتوح نفسه من قبل */
data class Owed(val code: String, val date: String, val total: Double, val cur: String, val left: Double)
/** ما يكتبه المستخدم لفاتورة: المبلغ بعملة الوصل، وسعر الصرف أو المعادل إن كانت الفاتورة بعملة أخرى */
data class Share(val amt: String = "", val rate: String = "", val eq: String = "") {
    /** ما يُسدَّد من الفاتورة بعملتها، أو null إن لم يُعرف السعر */
    fun worth(same: Boolean): Double? = r2(parseNum(amt)).let { a -> if (same) a else if (parseNum(eq) > 0) r2(parseNum(eq)) else if (parseNum(rate) > 0) r2(a * parseNum(rate)) else null }
}
data class SavedReceipt(val no: String, val note: String?)

/** فواتير صاحب الوصل التي يبقى عليها مبلغ، الأقدم أولاً، وقبلها الفاتورة first ثم فواتير الحمولة cargo التي فُتح الوصل منها */
fun Ledger.owed(name: String, old: Doc?, customers: Customers, first: String = "", cargo: List<String> = emptyList()): List<Owed> {
    val mine = old?.let(::allocatedValue).orEmpty(); val k = customers.key(name)
    return invoices.values.filter { live(it) && (customers.key(it.str("rcv")) == k || it.str("code") in mine) }
        .map { Owed(it.str("code"), it.str("date"), it.num("t"), curOf(it), r2(it.num("t") - it.num("pd") - creditOf(it.str("code")) + (mine[it.str("code")] ?: 0.0))) }
        .filter { it.left > .004 }.sortedWith(compareBy({ it.code != first }, { cargo.indexOf(it.code).let { i -> if (i < 0) cargo.size else i } }, { it.date }, { it.code }))
}
/** توزيع تلقائي على الأقدم من فواتير عملة الوصل نفسها */
fun spread(amount: Double, cur: String, rows: List<Owed>): Map<String, Double> {
    var left = r2(amount); val m = LinkedHashMap<String, Double>()
    for (x in rows) if (x.cur == cur) { val a = minOf(left, x.left); if (a > .004) { m[x.code] = r2(a); left = r2(left - a) } }
    return m
}
/** قيمة القبض بعملة الشحنة وقت الحفظ، لحساب فرق العملة: فقط لفاتورة بعملة غير عملة شحنتها */
fun shipWorth(inv: Doc?, amt: Double, cur: String, ships: Map<String, Doc>, rates: Currencies): Doc {
    val h = ships[inv?.str("ship").orEmpty()] ?: return EMPTY; val s = curOf(h)
    if (amt <= 0 || curOf(inv!!) == s) return EMPTY
    if (cur == s) return doc("sv" to r2(amt), "scu" to s)
    return rates.rate(cur, s).let { if (it > 0) doc("sv" to r2(amt * it), "scu" to s, "est" to 1) else EMPTY }
}

/** بنود التوزيع بصيغة الموقع بعد التحقق من كل مبلغ */
fun allocation(amount: Double, cur: String, shares: Map<String, Share>, rows: List<Owed>): List<Doc> {
    val by = rows.associateBy { it.code }; val want = shares.filter { r2(parseNum(it.value.amt)) > .004 }
    if (r2(want.values.sumOf { r2(parseNum(it.amt)) }) > r2(amount) + .004) throw ApiException("الموزَّع على الفواتير أكبر من المبلغ المستلم")
    return want.map { (k, s) ->
        val x = by[k] ?: throw ApiException("الفاتورة ${ltr(k)} لم يبق عليها مبلغ"); val same = x.cur == cur
        val cv = s.worth(same) ?: throw ApiException("اكتب سعر الصرف أو المعادل للفاتورة ${ltr(k)}")
        if (cv > x.left + .004) throw ApiException("المبلغ الموزَّع على ${ltr(k)} أكبر من المتبقي فيها ${money(x.left, x.cur)}")
        doc("inv" to k, "amt" to r2(parseNum(s.amt))).let { if (same) it else it.with("icu" to x.cur, "cv" to cv).let { e -> if (parseNum(s.eq) > 0) e.with("eq" to tidy(s.eq)) else e.with("rate" to tidy(s.rate)) } }
    }
}
fun blankReceipt(cur: String): Doc = doc("no" to "", "date" to java.time.LocalDate.now().toString(), "from" to "", "phone" to "", "type" to "money", "amt" to "", "cur" to cur, "method" to "cash", "ref" to "", "for" to "", "inv" to "", "bl" to "", "emp" to "", "notes" to "", "why" to "", "void" to false, "items" to listOf(EMPTY), "lang" to Tongue.docLang)
/** الرقم الذي يلي آخر وصل. لا يُحجز لأحد: من يحفظ أولاً يأخذه */
suspend fun Portist.nextReceipt(): String = api.call("rnext").str("code")
/** الفاتورة التي تُسدَّد أولاً: أول رقم مكتوب في «الفاتورة المرتبطة» */
fun leadInvoice(inv: String): String = inv.trim().split(',', '،', '+', ' ').first()
/** وصل جديد ببيانات وصل سابق: بلا رقم ولا توزيع، وبتاريخ اليوم. اسم المستلم من الشركة يكتبه من ينسخه */
fun copyReceipt(r: Doc): Doc = JsonMerge(blankReceipt(curOf(r)), JsonPick(r, "from", "phone", "type", "amt", "method", "ref", "for", "bl", "notes", "items", "lang")).let { if (it.str("amt").isEmpty() && r.num("t") > 0) it.with("amt" to plain(r2(r.num("t")))) else it }
private fun checkReceipt(d: Doc) {
    if (d.str("date").isBlank()) throw ApiException("اختر تاريخ الوصل")
    if (d.str("from").isBlank()) throw ApiException("اكتب اسم من استلمت منه")
    if (moneyReceipt(d) && r2(d.num("amt")) <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
    if (d.str("type") != "money" && d.docs("items").none { it.str("d").isNotBlank() }) throw ApiException("أضف صنفاً واحداً على الأقل")
}

/** إعادة عملية لا يضرّ تكرارها إن انقطع الاتصال */
private suspend fun <T> Portist.again(b: suspend () -> T): T { for (i in 1..2) try { return b() } catch (_: NetworkException) { delay(api.pause * i) }; return b() }

/**
 * يكتب الوصل ثم يحدّث «المدفوع» في كل فاتورة تغيّر نصيبها، ثم يثبّت في الوصل ما نُفّذ فعلاً.
 * الحفظ الأول يحمل التوزيع القديم، فلا يدّعي الوصل دفعة لم تصل إلى فاتورتها إن انقطع العمل في منتصفه.
 * later: عملية تُعاد من قائمة الإرسال: يُكتب التوزيع المطلوب في الوصل (alPlan)، وانقطاع الاتصال يوقفها لتكملها resumeCash من حيث توقفت.
 */
private suspend fun Portist.writeReceipt(d0: Doc, parts: List<Doc>, old: Doc?, paid: Map<String, Doc>, later: Boolean = false, linked: suspend (String) -> Unit = {}): SavedReceipt {
    val ask = d0.str("no").trim(); val was = old?.let { o -> if (o["alApplied"] is kotlinx.serialization.json.JsonArray) o.docs("alApplied") else allocated(o).map { (k, v) -> doc("inv" to k, "amt" to v) } }.orEmpty()
    val haveCv = old?.let(::allocatedValue).orEmpty(); val notes = ArrayList<String>()
    var d = d0.without("ver").with("rcv" to d0.str("from"), "t" to r2(d0.num("amt")), "st" to if (d0.bool("void")) "void" else "valid", "pd" to 0, "ts" to System.currentTimeMillis(), "alApplied" to was, "applied" to was.isNotEmpty()).let { if (later && parts.isNotEmpty()) it.with("alPlan" to parts) else it }
    if (old != null) api.call("rsave", "code" to d.str("no"), "d" to d, "isNew" to false, "bv" to old.long("ver"))
    else {
        // الرقم المكتوب في الوصل أولاً، فإن سبق إليه وصل آخر أُعطي الرقم التالي كما في الموقع
        var ok = false
        for (i in 0..3) {
            val no = if (i == 0 && ask.isNotEmpty()) ask else nextReceipt(); d = d.with("no" to no, "code" to no)
            try { api.call("rsave", "code" to no, "d" to d, "isNew" to true); ok = true } catch (_: ExistsException) {} catch (e: NetworkException) {
                // انقطع الرد بعد الإرسال: قد يكون الوصل حُفظ، وإعادة المحاولة وقتها تسجّل المبلغ مرتين
                val there = try { receipt(no) } catch (_: NetworkException) { throw NetworkException("انقطع الاتصال أثناء الحفظ، وربما حُفظ الوصل ${ltr(no)}. تحقق من قائمة الوصولات قبل إعادة المحاولة") } catch (_: ApiException) { throw e }
                if (there.long("ts") != d.long("ts") || there.str("from") != d.str("from")) throw e
                ok = true
            }
            if (ok) break
        }
        if (!ok) throw ApiException("تعذر حجز رقم للوصل. أعد المحاولة")
        if (ask.isNotEmpty() && ask != d.str("no")) notes += "الرقم ${ltr(ask)} مستخدم لوصل آخر، فأُعطي هذا الوصل الرقم ${ltr(d.str("no"))}"
    }
    val no = d.str("no"); try { again { linked(no) } } catch (e: ApiException) { if (later && e is NetworkException) throw e; notes += "لم يُربط الوصل بالتحصيل: ${e.message}" }
    return share(d, parts, was, haveCv, paid, notes, later)
}

/** يوزّع الوصل على الفواتير ثم يثبّت فيه ما وصلها فعلاً. was و haveCv: توزيعه السابق */
private suspend fun Portist.share(d0: Doc, parts: List<Doc>, was: List<Doc>, haveCv: Map<String, Double>, paid: Map<String, Doc>, notes: MutableList<String>, later: Boolean): SavedReceipt {
    var d = d0; val no = d.str("no")
    val want = parts.associateBy { it.str("inv") }; val done = was.groupBy { it.str("inv") }.mapValues { it.value }.toMutableMap()
    fun cvOf(e: Doc) = if (e.str("cv").isNotEmpty()) e.num("cv") else e.num("amt")
    for (k in want.keys + haveCv.keys) {
        val e = want[k]; val delta = r2((e?.let(::cvOf) ?: 0.0) - (haveCv[k] ?: 0.0))
        if (Math.abs(delta) >= .005) try { adjust(k, delta, no, e != null, paid[k]) } catch (x: SessionExpired) { throw x } catch (x: ApiException) { if (later && x is NetworkException) throw x; notes += "لم تُحدَّث الفاتورة ${ltr(k)}: ${x.message}"; continue }
        if (e != null) done[k] = listOf(e) else done.remove(k)
    }
    val fin = done.values.flatten()
    if (fin != was || "alPlan" in d) {
        d = d.without("alPlan").with("alApplied" to fin, "applied" to fin.isNotEmpty(), "ts" to System.currentTimeMillis()).let { x -> if (fin.isEmpty()) x else x.with("inv" to fin.joinToString(", ") { it.str("inv") }) }
        try { again { api.call("rsave", "code" to no, "d" to d, "isNew" to false) } } catch (e: NetworkException) { throw NetworkException("حُدّثت الفواتير، لكن انقطع الاتصال قبل تثبيت التوزيع في الوصل ${ltr(no)}. راجع الوصل من الموقع قبل تعديله") }
    }
    log(if (d.bool("void")) "إلغاء وصل" else "حفظ وصل", "$no · ${money(d.num("t"), curOf(d))}")
    return SavedReceipt(no, notes.joinToString("\n").ifEmpty { null })
}
/** «adj» تضيف فرقاً، فلا تُعاد بعد انقطاع إلا بعد التأكد من أنها لم تصل */
private suspend fun Portist.adjust(code: String, delta: Double, no: String, keep: Boolean, before: Doc?) {
    try { api.call("adj", "code" to code, "delta" to delta, "no" to no, "keep" to keep) } catch (e: NetworkException) {
        val i = try { again { invoice(code) } } catch (_: NetworkException) { throw NetworkException("انقطع الاتصال قبل التأكد من تحديثها. راجع المدفوع فيها") }
        if (before == null || Math.abs(i.num("pd") - maxOf(0.0, r2(before.num("pd") + delta))) > .005 || (no in i.strs("rcs")) != keep) throw e
    }
}

/** old: النسخة التي فُتحت للتعديل، أو null لوصل جديد: برقمه المكتوب إن لم يُستخدم، وإلا بالرقم التالي */
suspend fun Portist.saveReceipt(d0: Doc, shares: Map<String, Share>, old: Doc?): SavedReceipt = writes.withLock {
    val void = d0.bool("void"); val cur = curOf(d0)
    // إعادة وصل ملغى إلى العمل تحتاج الصلاحية نفسها
    if ((void || old?.let(::validReceipt) == false) && !user().can("rc_void")) throw ApiException("لا تملك صلاحية إلغاء الوصولات"); if (!void) checkReceipt(d0)
    val (k, inv) = coroutineScope { val a = async { kv("pst_cust", "pst_curr") }; val b = async { invoices() }; a.await() to b.await() }
    val customers = Customers(k.getValue("pst_cust")); val rates = Currencies(k.getValue("pst_curr")); val name = d0.str("from").trim()
    var parts = if (void || !moneyReceipt(d0)) emptyList() else allocation(d0.num("amt"), cur, shares, Ledger(inv, customers).owed(name, old, customers))
    if (parts.any { inv[it.str("inv")]?.str("ship").orEmpty().isNotEmpty() }) {
        // قيمة القبض بعملة الشحنة تثبت وقت القبض: لا يعيد تعديل لاحق للوصل حسابها ما لم يتغيّر المبلغ
        val ships = shipments(); val prev = old?.docs("alApplied").orEmpty().associateBy { it.str("inv") }
        parts = parts.map { e -> val o = prev[e.str("inv")]
            if (o != null && o.str("sv").isNotEmpty() && same(o, e, "amt") && same(o, e, "cv")) JsonMerge(e, JsonPick(o, "sv", "scu", "est")) else JsonMerge(e, shipWorth(inv[e.str("inv")], e.num("amt"), cur, ships, rates)) }
    }
    val items = d0.docs("items").filter { it.str("d").isNotBlank() || it.str("q").isNotBlank() || it.str("w").isNotBlank() }.map { x -> listOf("q", "w").filter { x.str(it).isNotBlank() }.fold(x) { a, f -> a.with(f to tidy(x.str(f))) } }
    val r = writeReceipt(d0.with("from" to name, "amt" to tidy(d0.str("amt")), "items" to items.ifEmpty { listOf(EMPTY) }, "emp" to d0.str("emp").trim()), parts, old, inv)
    val c = customers.find(name); val ph = d0.str("phone").trim()
    val n = if (void) null else if (c == null) doc("id" to newId("c"), "name" to name, "phone" to ph, "code" to customers.nextCode(), "addr" to "", "notes" to "", "ts" to System.currentTimeMillis()) else if (ph.isNotEmpty() && c.str("phone").isEmpty()) c.with("phone" to ph) else null
    if (n == null) r else try { put(doc("k" to "pst_cust", "id" to n.str("id"), "v" to n)); r } catch (_: ApiException) { r.copy(note = listOfNotNull(r.note, "تعذّر تحديث دليل العملاء").joinToString("\n")) }
}
private fun same(a: Doc, b: Doc, k: String) = Math.abs((if (a.str(k).isEmpty()) a.num("amt") else a.num(k)) - (if (b.str(k).isEmpty()) b.num("amt") else b.num(k))) < .005
private fun JsonPick(d: Doc, vararg k: String): Doc = Doc(d.filterKeys { it in k })

/** يعكس أثر الوصل على الفواتير ويبقيه مسجلاً بختم «ملغى» */
suspend fun Portist.voidReceipt(no: String, why: String): SavedReceipt { val r = receipt(no).with("no" to no, "code" to no); return saveReceipt(r.with("void" to true, "why" to why.trim()), emptyMap(), r) }

/** دفعة على فاتورة واحدة وبعملتها */
suspend fun Portist.payInvoice(inv: Doc, amount: Double, method: String, notes: String, phone: String = ""): SavedReceipt {
    val code = inv.str("code"); val amt = plain(r2(amount))
    if (amount <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
    return saveReceipt(blankReceipt(curOf(inv)).with("from" to inv.str("rcv"), "phone" to phone, "amt" to amt, "method" to method, "for" to Tongue.write("دفعة على الفاتورة $code"), "inv" to code, "emp" to user().name, "notes" to notes.trim()), mapOf(code to Share(amt)), null)
}

// ---------- تحصيلات التسليم ----------
fun cashHolder(r: Doc): String = if (r.str("holder") == "car") r.str("car").ifEmpty { "الناقل" } else r.str("by").ifEmpty { "الموظف" }
fun feeWaiting(r: Doc) = r.docs("rems").any { it.num("fee") > 0 && !it.bool("costed") }
fun receiptVoided(r: Doc, receipts: Map<String, Doc>) = receipts[r.str("rc")]?.let { !validReceipt(it) } ?: false
fun lacksReceipt(r: Doc, receipts: Map<String, Doc>) = r.str("rc").isEmpty() || receiptVoided(r, receipts)
fun cashOpen(r: Doc, receipts: Map<String, Doc>) = codHeld(r) > .004 || lacksReceipt(r, receipts) || feeWaiting(r)

fun Ledger.owedOn(sh: Doc, c: Doc): List<Owed> = ofCargo(sh, c).map { Owed(it.str("code"), it.str("date"), it.num("t"), curOf(it), remaining(it)) }.filter { it.left > .004 }.sortedWith(compareBy({ it.date }, { it.code }))
/** توزيع المقبوض على فواتير الحمولة؛ eq ما يعادله كامل المبلغ بعملة أول فاتورة مختلفة */
fun splitCash(rows: List<Owed>, amt: Double, cur: String, eq: Double, rates: Currencies): List<Doc> {
    var left = r2(amt); val out = ArrayList<Doc>(); val other = rows.firstOrNull { it.cur != cur }?.cur
    for (x in rows) {
        if (left <= .004) break
        val same = x.cur == cur; val byEq = x.cur == other && eq > 0; val rate = if (same) 1.0 else if (byEq) eq / amt else rates.rate(cur, x.cur); if (rate <= 0) continue
        val take = minOf(left, r2(x.left / rate)); var cv = if (same) take else r2(take * rate)
        if (!same && Math.abs(cv - x.left) <= maxOf(.01, x.left * .002)) cv = x.left
        cv = minOf(cv, x.left); val e = doc("inv" to x.code, "amt" to r2(take))
        out += if (same) e else e.with("icu" to x.cur, "cv" to r2(cv)).let { if (byEq && take >= amt - .004) it.with("eq" to plain(eq)) else it.with("rate" to plain(rate)) }
        left = r2(left - take)
    }
    return out
}
/** المتبقي على فواتير الحمولة بعد توزيع المقبوض */
fun dueAfter(rows: List<Owed>, parts: List<Doc>): Map<String, Double> {
    val paid = parts.associate { it.str("inv") to if (it.str("cv").isEmpty()) it.num("amt") else it.num("cv") }; val m = LinkedHashMap<String, Double>()
    for (x in rows) { val v = r2(x.left - (paid[x.code] ?: 0.0)); if (v > .004) m.merge(x.cur, v) { a, b -> r2(a + b) } }
    return m
}

private suspend fun Portist.cash(id: String) = kv("pst_cod").getValue("pst_cod")[id] ?: throw ApiException("هذا التحصيل غير موجود")
private suspend fun Portist.putCash(r: Doc) = put(doc("k" to "pst_cod", "id" to r.str("id"), "v" to r))

/** وصل استلام للعميل بما قُبض عند التسليم، موزَّعاً على فواتير الحمولة. إعادتها بعد انقطاع تكمل الوصل نفسه ولا تُنشئ غيره */
suspend fun Portist.receiptForCash(id: String): SavedReceipt = writes.withLock {
    val r = cash(id); receiptOf(r)?.let { return@withLock resumeCash(r, it) }
    val k = kv("pst_cust", "pst_curr"); val customers = Customers(k.getValue("pst_cust")); val rates = Currencies(k.getValue("pst_curr")); val inv = invoices(); val ships = shipments()
    val h = ships[r.str("ship")]; val c = h?.let(::cargoOf)?.firstOrNull { it.str("id") == r.str("cid") }; val cur = curOf(r)
    val parts = (if (c == null) emptyList() else splitCash(Ledger(inv, customers).owedOn(h, c), r.num("amt"), cur, r.num("eq"), rates)).map { JsonMerge(it, shipWorth(inv[it.str("inv")], it.num("amt"), cur, ships, rates)) }
    writeReceipt(blankReceipt(cur).with("date" to r.str("date"), "from" to r.str("cust"), "phone" to customers.find(r.str("cust"))?.str("phone").orEmpty(), "amt" to plain(r.num("amt")), "ref" to r.str("dl"), "for" to Tongue.write("تحصيل عند التسليم — ${r.str("ship")}"),
        "bl" to h?.str("bl").orEmpty(), "emp" to user().name, "notes" to if (r.str("holder") == "car") Tongue.write("قبضه الناقل: ${term(cashHolder(r))}") else ""), parts, null, inv, true) { no -> putCash(r.with("rc" to no)) }
}
/** وصل هذا التحصيل: المربوط به، أو الذي أُنشئ له وانقطع الرد قبل ربطه (مرجعه رقم التسليم، وللعميل نفسه وبالمبلغ نفسه) */
private suspend fun Portist.receiptOf(r: Doc): Doc? {
    suspend fun open(no: String) = try { receipt(no).takeIf(::validReceipt) } catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e } catch (_: ApiException) { null }
    if (r.str("rc").isNotEmpty()) open(r.str("rc"))?.let { return it }
    return receipts().values.firstOrNull { validReceipt(it) && r.str("dl").isNotEmpty() && it.str("ref") == r.str("dl") && it.str("rcv") == r.str("cust") && curOf(it) == curOf(r) && Math.abs(it.num("t") - r.num("amt")) < .005 }?.let { open(it.str("code")) }
}
/** ver = 1: لم يمسّه أحد بعد إنشائه، فتوزيعه المكتوب فيه لم يكتمل. فاتورة تحمل رقم الوصل وصلها نصيبها من قبل */
private suspend fun Portist.resumeCash(r: Doc, d: Doc): SavedReceipt {
    val no = d.str("no"); if (r.str("rc") != no) again { putCash(r.with("rc" to no)) }
    val plan = d.docs("alPlan"); if (d.long("ver") != 1L || plan.isEmpty()) return SavedReceipt(no, null)
    val now = plan.associate { it.str("inv").let { k -> k to invoice(k) } }; val all = Ledger(invoices(), Customers(emptyMap())); val notes = ArrayList<String>()
    fun cvOf(e: Doc) = if (e.str("cv").isNotEmpty()) e.num("cv") else e.num("amt")
    val (had, rest) = plan.partition { no in now.getValue(it.str("inv")).strs("rcs") }
    val fit = rest.filter { e -> val i = now.getValue(e.str("inv")); (all.live(i) && r2(i.num("t") - i.num("pd") - all.creditOf(e.str("inv"))) >= cvOf(e) - .004).also { if (!it) notes += "تغيّر المتبقي في الفاتورة ${ltr(e.str("inv"))} فلم يُوزَّع عليها الوصل" } }
    return share(d, had + fit, had, had.associate { it.str("inv") to cvOf(it) }, now, notes, true)
}

/** استلام المبلغ ممن قبضه. rid: رقم يحجزه النموذج كي لا يتكرر التوريد عند إعادة المحاولة. يعيد تنبيهاً إن لم تُسجَّل الأجرة تكلفة */
suspend fun Portist.remitCash(id: String, rid: String, net0: Double, fee0: Double, method: String, date: String): String? {
    val net = r2(net0); val fee = r2(fee0)
    val r = writes.withLock {
        val r = cash(id); if (r.docs("rems").any { it.str("id") == rid }) return@withLock r
        if (net < 0 || fee < 0 || net + fee <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
        if (net + fee > codHeld(r) + .004) throw ApiException("المجموع أكبر من المبلغ الباقي عند ${term(cashHolder(r))}، وهو ${money(codHeld(r), curOf(r))}")
        r.with("rems" to r.docs("rems") + doc("id" to rid, "date" to date.ifEmpty { today() }, "net" to net, "fee" to fee, "method" to method, "by" to user().name)).also { putCash(it) }
    }
    log("توريد تحصيل", "${r.str("ship")} · ${r.str("cust")} · ${money(net, curOf(r))}" + if (fee > 0) " + ${money(fee, curOf(r))}" else "")
    if (fee <= 0) return null
    if (!user().can("cost")) return "حُفظ التوريد. أجرة الناقل يسجّلها تكلفةً من يملك صلاحية التكاليف"
    return try { chargeFees(id); null } catch (e: SessionExpired) { throw e } catch (e: ApiException) { "حُفظ التوريد، ولم تُسجَّل أجرة الناقل تكلفة: ${e.message}" }
}
/** أجرة الناقل المخصومة من التحصيل بند تكلفة مسدَّد على الشحنة */
suspend fun Portist.chargeFees(id: String) {
    val r = cash(id); val cur = curOf(r); val rates = Currencies(kv("pst_curr").getValue("pst_curr"))
    for (x in r.docs("rems").filter { it.num("fee") > 0 && !it.bool("costed") }) {
        patchFinance(r.str("ship")) { d ->
            val kid = "kc" + x.str("id"); if (d.docs("costs").any { it.str("id") == kid }) return@patchFinance d
            val o = doc("id" to kid, "type" to "نقل داخلي", "desc" to "أجرة الناقل (خُصمت من التحصيل) — ${r.str("dl")}", "sup" to cashHolder(r), "date" to x.str("date"), "amt" to plain(x.num("fee")), "cur" to cur, "cid" to if (cargoOf(d).any { it.str("id") == r.str("cid") }) r.str("cid") else "", "pays" to emptyList<Doc>())
            val rate = if (cur == curOf(d)) 0.0 else rates.rate(cur, curOf(d)); d.with("costs" to d.docs("costs") + costSettle(if (rate > 0) o.with("fx" to plain(rate)) else o, x.str("date")))
        }
        writes.withLock { val n = cash(id); putCash(n.with("rems" to n.docs("rems").map { if (it.str("id") == x.str("id")) it.with("costed" to true) else it })) }
    }
}
