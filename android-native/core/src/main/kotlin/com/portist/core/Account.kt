package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/* الوصولات وتوزيعها وكشف حساب العميل كما في الموقع (src/js/30-payments-customers.js) */

fun validReceipt(r: Doc) = !(r.bool("void") || r.str("st") == "void")
fun moneyReceipt(r: Doc) = r.str("type") != "goods"
fun curOf(d: Doc) = d.str("cur").ifEmpty { "$" }

/** المبلغ المستلم الموزَّع على كل فاتورة، بعملة الوصل */
fun allocated(r: Doc): Map<String, Double> {
    val m = LinkedHashMap<String, Double>()
    if (r["alApplied"] is kotlinx.serialization.json.JsonArray) r.docs("alApplied").forEach { m[it.str("inv")] = r2((m[it.str("inv")] ?: 0.0) + it.num("amt")) }
    else if (r.bool("applied") && r.str("inv").isNotBlank()) m[r.str("inv").trim()] = receiptTotal(r)   // وصولات قديمة على فاتورة واحدة
    return m
}
private fun receiptTotal(r: Doc) = if (r["t"] == null) r.num("amt") else r.num("t")
/** ما يعادله الموزَّع بعملة كل فاتورة */
fun allocatedValue(r: Doc): Map<String, Double> {
    if (r["alApplied"] !is kotlinx.serialization.json.JsonArray) return allocated(r)
    val m = LinkedHashMap<String, Double>(); r.docs("alApplied").forEach { m[it.str("inv")] = r2((m[it.str("inv")] ?: 0.0) + worth(it)) }
    return m
}
private fun worth(e: Doc) = if (e.str("cv").isNotEmpty()) e.num("cv") else e.num("amt")
internal fun foreignParts(r: Doc) = r.docs("alApplied").filter { it.str("icu").isNotEmpty() && it.str("icu") != curOf(r) }
/** دفعة لم توزَّع على فاتورة: رصيد دائن للعميل */
fun unallocated(r: Doc): Double = if (!validReceipt(r) || !moneyReceipt(r)) 0.0 else maxOf(0.0, r2(r.num("t") - allocated(r).values.sum()))

class CargoAt(val ship: Doc, val cargo: Doc)
/** كل ما يخص عميلاً: receipts وصولات كاملة (rget) وليست عناصر القائمة المختصرة */
class Account(val customer: Doc, val invoices: List<Doc>, val receipts: List<Doc>, val cargo: List<CargoAt>)

fun accountOf(c: Doc, invoices: Collection<Doc>, receipts: Collection<Doc>, ships: Collection<Doc>, customers: Customers): Account {
    val id = c.str("id"); val ck = norm(c.str("code")); val order = compareBy<Doc> { it.str("date") }
    val inv = invoices.filter { customers.key(it.str("rcv")) == id || (ck.isNotEmpty() && norm(it.str("cref")) == ck) }.sortedWith(order); val codes = inv.map { it.str("code") }.toSet()
    val rc = receipts.filter { customers.key(it.str("rcv")) == id || allocated(it).keys.any { k -> k in codes } }.sortedWith(order)
    val cargo = ships.flatMap { h -> cargoOf(h).filter { customers.key(it.str("cust")) == id }.map { CargoAt(h, it) } }.sortedByDescending { it.ship.str("date").ifEmpty { it.ship.str("ts") } }
    return Account(c, inv, rc, cargo)
}

/** حسابات كل العملاء بمرور واحد على السجلات؛ نتيجته نتيجة accountOf لكل عميل */
fun accountsOf(customers: Customers, invoices: Collection<Doc>, receipts: Collection<Doc>, ships: Collection<Doc>): Map<String, Account> {
    val codes = HashMap<String, MutableList<String>>(); customers.all.forEach { (id, c) -> norm(c.str("code")).let { if (it.isNotEmpty()) codes.getOrPut(it) { ArrayList() } += id } }
    val inv = HashMap<String, MutableList<Doc>>(); val rc = HashMap<String, MutableList<Doc>>(); val cargo = HashMap<String, MutableList<CargoAt>>(); val owners = HashMap<String, Set<String>>(); val order = compareBy<Doc> { it.str("date") }
    invoices.forEach { i -> val ids = setOf(customers.key(i.str("rcv"))) + codes[norm(i.str("cref"))].orEmpty(); owners[i.str("code")] = ids; ids.forEach { inv.getOrPut(it) { ArrayList() } += i } }
    receipts.forEach { r -> (setOf(customers.key(r.str("rcv"))) + allocated(r).keys.flatMap { owners[it].orEmpty() }).forEach { rc.getOrPut(it) { ArrayList() } += r } }
    ships.forEach { h -> cargoOf(h).forEach { cargo.getOrPut(customers.key(it.str("cust"))) { ArrayList() } += CargoAt(h, it) } }
    return customers.all.mapValues { (id, c) -> Account(c, inv[id].orEmpty().sortedWith(order), rc[id].orEmpty().sortedWith(order), cargo[id].orEmpty().sortedByDescending { it.ship.str("date").ifEmpty { it.ship.str("ts") } }) }
}

/**
 * يجلب وصولات العميل كاملةً. وصل باسم آخر وُزّع على فاتورته يظهر من نقص تغطية «المدفوع» في تلك الفاتورة،
 * فتُفتح الفاتورة وحدها بدل جلب كل وصولات الشركة.
 */
suspend fun Portist.account(c: Doc, invoices: Collection<Doc>, list: Map<String, Doc>, ships: Collection<Doc>, customers: Customers): Account = coroutineScope {
    val gate = Semaphore(6); suspend fun full(codes: Collection<String>) = codes.map { k -> async { gate.withPermit { receipt(k).with("code" to k) } } }.awaitAll()
    val mine = accountOf(c, invoices, emptyList(), ships, customers).invoices
    val got = full(list.values.filter { customers.key(it.str("rcv")) == c.str("id") }.map { it.str("code") }).toMutableList(); val covered = HashMap<String, Double>()
    got.forEach { r -> if (validReceipt(r) && moneyReceipt(r)) allocatedValue(r).forEach { (k, v) -> covered.merge(k, v) { a, b -> a + b } } }
    val open = mine.filter { Ledger(emptyMap(), customers).live(it) && it.num("pd") - (covered[it.str("code")] ?: 0.0) > .004 }.map { it.str("code") }
    val more = open.map { k -> async { gate.withPermit { invoice(k).strs("rcs") } } }.awaitAll().flatten().distinct() - got.map { it.str("code") }.toSet()
    got += full(more.filter { it in list })
    accountOf(c, invoices, got, ships, customers)
}

class Balance { var invoiced = 0.0; var paid = 0.0; var received = 0.0; var credit = 0.0; val due get() = r2(invoiced - paid - credit) }
fun balances(a: Account): Map<String, Balance> {
    val m = LinkedHashMap<String, Balance>(); fun of(d: Doc) = m.getOrPut(curOf(d)) { Balance() }
    a.invoices.forEach { val st = InvStatus.of(it.str("st")); if (st != InvStatus.DRAFT && st != InvStatus.VOID) of(it).let { b -> b.invoiced += it.num("t"); b.paid += it.num("pd") } }
    a.receipts.forEach { if (validReceipt(it) && moneyReceipt(it)) of(it).let { b -> b.received += it.num("t"); b.credit += unallocated(it) } }
    return m
}

class Entry(val date: String, val k: Int, val code: String, val desc: String, val sub: String, val debit: Double, val credit: Double, val muted: Boolean = false, val void: Boolean = false) { var balance = 0.0 }

/** حركة الحساب بعملة واحدة مع الرصيد بعد كل حركة */
fun movements(a: Account, cu: String, g: Lang): List<Entry> {
    val out = ArrayList<Entry>(); val covered = HashMap<String, Double>()
    a.receipts.forEach { if (validReceipt(it) && moneyReceipt(it)) allocatedValue(it).forEach { (k, v) -> covered.merge(k, v) { x, y -> x + y } } }
    fun how(r: Doc) = PAY_WAYS[r.str("method")]?.let { " — " + g.l(it.s) }.orEmpty()
    for (i in a.invoices) if (curOf(i) == cu) {
        val st = InvStatus.of(i.str("st")); val void = st == InvStatus.VOID; val off = void || st == InvStatus.DRAFT; val note = i.str("note"); val code = i.str("code")
        out += Entry(i.str("date"), 0, code, when (note) { "cr" -> g.l("إشعار دائن", "Credit note", "Alacak dekontu"); "db" -> g.l("إشعار مدين", "Debit note", "Borç dekontu"); else -> g.l("فاتورة", "Invoice", "Fatura") } +
            (if (i.str("ref").isEmpty()) "" else " · " + ltr(i.str("ref"))) + (if (i.str("ship").isEmpty()) "" else " · " + g.l("شحنة", "Shipment", "Sevkiyat") + " " + ltr(i.str("ship"))),
            if (void) g.l("ملغاة، لا تدخل في الرصيد", "Canceled, not counted", "İptal") else if (off) g.l("مسودة، لا تدخل في الرصيد", "Draft, not counted", "Taslak") else "",
            if (off || note == "cr") 0.0 else i.num("t"), if (!off && note == "cr") Math.abs(i.num("t")) else 0.0, off, void)
        val manual = r2(i.num("pd") - (covered[code] ?: 0.0))
        if (!off && manual > .004) out += Entry(i.str("date"), 1, "", g.l("دفعة مسجلة على الفاتورة", "Payment recorded on invoice", "Faturaya kaydedilen ödeme") + " ${ltr(code)} " + g.l("بدون وصل", "without receipt", "makbuzsuz"), "", 0.0, manual)
    }
    val applied = g.l("موزَّع على", "Applied to", "Dağıtım") + ": "; val sep = if (g.rtl) "، " else ", "
    for (r in a.receipts) {
        if (!moneyReceipt(r)) continue
        val ok = validReceipt(r); val rc = curOf(r); val far = foreignParts(r)
        if (rc != cu) {
            val mine = far.filter { it.str("icu") == cu }
            if (ok && mine.isNotEmpty()) out += Entry(r.str("date"), 2, r.str("code"), g.l("وصل استلام بعملة", "Receipt in", "Makbuz para birimi") + " " + rc + how(r),
                applied + mine.joinToString(sep) { ltr("${it.str("inv")} (${amount(it.num("amt"))} $rc → ${amount(it.num("cv"))} $cu)") }, 0.0, r2(mine.sumOf(::worth)))
            continue
        }
        val un = unallocated(r); val to = allocated(r)
        out += Entry(r.str("date"), 2, r.str("code"), g.l("وصل استلام", "Receipt", "Makbuz") + how(r),
            if (!ok) g.l("ملغى", "Void", "İptal") else (if (to.isEmpty()) "" else applied + to.entries.joinToString(sep) { ltr("${it.key} (${amount(it.value)})") }) +
                (if (un > .004) (if (to.isEmpty()) "" else " · ") + g.l("غير موزَّع", "Unallocated", "Dağıtılmamış") + " " + ltr(amount(un)) + " (" + g.l("رصيد دائن", "credit", "alacak") + ")" else ""),
            0.0, if (ok) r2(r.num("t") - far.sumOf { it.num("amt") }) else 0.0, !ok, !ok)
    }
    out.sortWith(compareBy({ it.date }, { it.k }, { it.code })); var run = 0.0
    out.forEach { run = r2(run + it.debit - it.credit); it.balance = run }
    return out
}
