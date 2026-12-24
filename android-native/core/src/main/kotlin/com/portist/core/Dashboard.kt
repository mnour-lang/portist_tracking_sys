package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/* مؤشرات اللوحة الرئيسية بحسابات الموقع نفسها (dashData في src/js/a0-live-sync-routing-dashboard.js) */

enum class Span(val label: String) {
    MONTH("هذا الشهر"), QUARTER("آخر 3 أشهر"), YEAR("هذه السنة"), ALL("الكل");
    /** بداية الفترة وبداية الفترة السابقة لها، أو null للكل */
    fun start(today: LocalDate): Pair<String, String>? { val m = today.withDayOfMonth(1); return when (this) { MONTH -> m to m.minusMonths(1); QUARTER -> m.minusMonths(2) to m.minusMonths(5); YEAR -> m.withMonth(1) to m.withMonth(1).minusYears(1); ALL -> return null }.let { "${it.first}" to "${it.second}" } }
}
class Debtor(val customer: Doc, val due: Double, val late: Int)
class Ranked(val id: String, val name: String, val value: Double)
class ShipProfit(val code: String, val net: Double, val margin: Double?)
class MonthSum(val month: YearMonth, val billed: Double, val collected: Double)
/** before: قيمة الفترة السابقة، وnull إن كانت الفترة «الكل» */
class Dash(val cur: String, val billed: Double, val billedBefore: Double?, val collected: Double, val collectedBefore: Double?, val due: Double, val credit: Double, val late: Double, val lateCount: Int,
    val debtors: List<Debtor>, val ages: List<Double>, val top: List<Ranked>, val months: List<MonthSum>, val stages: Map<Stage, Int>, val shipments: Int, val delayed: Int, val profits: List<ShipProfit>, val net: Double, val margin: Double?, val suppliers: Double) { val active get() = shipments - (stages[Stage.DELIVERED] ?: 0) }
val AGES = listOf("لم يحن موعدها", "متأخرة 1-30 يوماً", "متأخرة 31-60 يوماً", "متأخرة 61-90 يوماً", "متأخرة أكثر من 90 يوماً")

private fun issued(i: Doc) = InvStatus.of(i.str("st")).let { it != InvStatus.DRAFT && it != InvStatus.VOID }
private fun counts(r: Doc) = validReceipt(r) && moneyReceipt(r)
/** العملات المستخدمة، الأكثر استخداماً أولاً */
fun currenciesUsed(invoices: Collection<Doc>, receipts: Collection<Doc>, ships: Collection<Doc>): List<String> {
    val n = LinkedHashMap<String, Int>(); (invoices.filter(::issued) + receipts.filter(::counts) + ships).forEach { n.merge(curOf(it), 1, Int::plus) }
    return n.entries.sortedByDescending { it.value }.map { it.key }
}

/** تاريخ الشحنة الذي تُنسب به إلى فترة: يوم الشحن، وإلا أول مرحلة سُجّلت لها، وإلا يوم إنشائها */
fun openedOn(sh: Doc) = sh.str("sd").ifEmpty { sh.docs("hist").firstOrNull()?.str("date").orEmpty().ifEmpty { sh.long("ts").let { if (it > 0) Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() else "" } } }.take(10)

/** receipts: الوصولات كاملةً، لأن القائمة لا تحمل نوع الوصل ولا توزيعه */
fun dashboard(invoices: Collection<Doc>, receipts: Collection<Doc>, ships: Collection<Doc>, customers: Customers, policy: String, cur: String, span: Span, today: LocalDate, costs: Boolean): Dash {
    val ledger = Ledger(invoices.associateBy { it.str("code") }, customers); val range = span.start(today); val from = range?.first.orEmpty(); val now = today.toString()
    fun day(d: Doc) = d.str("date").take(10)
    fun current(d: String) = d.isNotEmpty() && d >= from
    fun before(d: String) = range != null && d >= range.second && d < range.first
    val inv = invoices.filter { issued(it) && curOf(it) == cur }; val rc = receipts.filter { counts(it) && curOf(it) == cur }
    fun total(l: List<Doc>, w: (String) -> Boolean) = r2(l.filter { w(day(it)) }.sumOf { it.num("t") })
    fun left(i: Doc) = r2(i.num("t") - i.num("pd") - ledger.creditOf(i.str("code")))

    // الذمم على مستوى العميل كما في كشف الحساب: فواتيره بالاسم أو بالكود، ووصولاته بالاسم أو بتوزيعها على فواتيره
    val byCode = customers.all.entries.filter { it.value.str("code").isNotEmpty() }.groupBy({ norm(it.value.str("code")) }, { it.key })
    val owner = HashMap<String, Set<String>>(); invoices.forEach { i -> owner[i.str("code")] = byCode[norm(i.str("cref"))].orEmpty().toSet() + customers.key(i.str("rcv")) }
    val invOf = HashMap<String, ArrayList<Doc>>(); val rcOf = HashMap<String, ArrayList<Doc>>()
    inv.forEach { i -> owner.getValue(i.str("code")).forEach { invOf.getOrPut(it) { ArrayList() } += i } }
    rc.forEach { r -> (allocated(r).keys.flatMap { owner[it].orEmpty() } + customers.key(r.str("rcv"))).toSet().forEach { rcOf.getOrPut(it) { ArrayList() } += r } }
    var due = 0.0; var credit = 0.0; var late = 0.0; var lateCount = 0; val debt = ArrayList<Debtor>()
    for ((id, c) in customers.all) {
        val mine = invOf[id].orEmpty(); val got = rcOf[id].orEmpty(); if (mine.isEmpty() && got.isEmpty()) continue
        val bal = r2(mine.sumOf { it.num("t") } - mine.sumOf { it.num("pd") } - got.sumOf(::unallocated))
        if (bal > .004) {
            val od = mine.filter { it.str("st").let { s -> s == "sent" || s == "partial" } && it.str("due").let { d -> d.isNotEmpty() && d < now } && left(it) > .004 }
            due += bal; late += minOf(bal, od.sumOf(::left)); lateCount += od.size; debt += Debtor(c, bal, od.size)
        } else if (bal < -.004) credit -= bal
    }
    val ages = DoubleArray(5)
    for (i in inv) { val v = left(i); if (v <= .004) continue; val days = i.str("due").ifEmpty { i.str("date") }.let { if (it.isEmpty()) 0L else runCatching { ChronoUnit.DAYS.between(LocalDate.parse(it.take(10)), today) }.getOrDefault(999L) }
        val k = if (days <= 0) 0 else if (days <= 30) 1 else if (days <= 60) 2 else if (days <= 90) 3 else 4; ages[k] = r2(ages[k] + v) }
    val top = inv.filter { current(day(it)) }.groupBy { customers.key(it.str("rcv")) }.map { (k, l) -> val c = customers.all[k]; Ranked(c?.str("id").orEmpty(), c?.str("name") ?: l[0].str("rcv").ifEmpty { "—" }, r2(l.sumOf { it.num("t") })) }.sortedByDescending { it.value }.take(6)
    val months = (5 downTo 0).map { k -> val m = YearMonth.from(today).minusMonths(k.toLong()); MonthSum(m, total(inv) { it.take(7) == "$m" }, total(rc) { it.take(7) == "$m" }) }

    val stages = ships.groupingBy(::stageOf).eachCount(); val profits = ArrayList<ShipProfit>(); var net = 0.0; var rev = 0.0; var owed = 0.0
    if (costs) {
        for (h in ships) {
            if (curOf(h) == cur && current(openedOn(h))) finance(h, ledger, policy, receipts).total.let { t -> if (t.rev != 0.0 || t.cost != 0.0) { net += t.net; rev += t.rev; profits += ShipProfit(h.str("code"), t.net, t.margin) } }
            h.docs("costs").forEach { if (it.str("cur").ifEmpty { curOf(h) } == cur) owed += costLeft(it) }
        }
    }
    return Dash(cur, total(inv, ::current), range?.let { total(inv, ::before) }, total(rc, ::current), range?.let { total(rc, ::before) }, r2(due), r2(credit), r2(late), lateCount, debt.sortedByDescending { it.due }.take(6), ages.toList(), top, months,
        stages, ships.size, ships.count { isLate(it, now) }, profits.sortedByDescending { it.net }, r2(net), if (rev > 0) Math.round(r2(net) / r2(rev) * 1000) / 10.0 else null, r2(owed))
}

/** وصولات كاملة: يجلب ما تغيّر وحده، وhave ما جُلب من قبل. ts في القائمة يتغير مع كل حفظ */
suspend fun Portist.fullReceipts(list: Map<String, Doc>, have: Map<String, Doc>): Map<String, Doc> = coroutineScope {
    val gate = Semaphore(6); val changed = list.filter { (k, x) -> have[k]?.str("lts") != x.str("ts") }
    val got = changed.map { (k, x) -> async { gate.withPermit { k to receipt(k).with("code" to k, "lts" to x.str("ts")) } } }.awaitAll().toMap()
    list.keys.mapNotNull { k -> (got[k] ?: have[k])?.let { k to it } }.toMap()
}
