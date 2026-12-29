package com.portist.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/* «ما يحتاج إجراء» والبحث في كل السجلات كما في الموقع (src/js/70-closing-backup.js و90-nav-settings-accounting.js) */

enum class Todo(val label: String) {
    SETTLE("شحنات بانتظار تخليص الذمم والترحيل"), CASH("تحصيلات تحتاج متابعة"), UNBILLED("حمولات بلا فاتورة صادرة"), OVERDUE("فواتير متأخرة عن الاستحقاق"),
    DRAFT("مسودات فواتير لم تُصدر"), ARRIVED("شحنات وصلت ولم تُسلَّم"), COSTS("تكاليف غير مدفوعة للموردين"), PAPERS("مستندات مطلوبة لم تُضف بعد")
}
/** id: رقم الشحنة أو الفاتورة، أو معرّف التحصيل، أو مكان المستند الناقص «الشحنة|الحمولة» */
data class TodoItem(val id: String, val title: String, val sub: String)

fun todo(u: User, ships: Collection<Doc>, ledger: Ledger, cash: Collection<Doc>, receipts: Map<String, Doc>, today: String, missing: List<Missing> = emptyList(), loads: Map<String, Doc> = emptyMap()): Map<Todo, List<TodoItem>> {
    fun sum(m: Map<String, Double>) = m.entries.joinToString("، ") { money(it.value, it.key) }
    val open = ships.filter { rawStage(it) != "dn" }; val inv = ledger.invoices.values
    val at = ships.associateBy { it.str("code") }
    return linkedMapOf(
        Todo.PAPERS to missing.mapNotNull { m -> val need = kindsText(m.kinds); val id = "${m.ship}|${m.cid}"
            if (m.ship == "WH") loads[m.cid]?.let { TodoItem(id, it.str("cu").ifEmpty { ltr(it.str("code")) }, "$need، ${ltr(it.str("code"))}") }
            else at[m.ship]?.takeIf(::wants)?.let { h -> val c = cargoOf(h).firstOrNull { it.str("id") == m.cid }; if (m.cid.isNotEmpty() && c == null) null else TodoItem(id, c?.str("cust")?.ifEmpty { "—" } ?: WHOLE, "$need، ${ltr(m.ship)}") } },
        Todo.SETTLE to if (!u.can("post")) emptyList() else ships.filter { stageOf(it) == Stage.SETTLING }.map { TodoItem(it.str("code"), ltr(it.str("code")), cargoOf(it).map { c -> c.str("cust") }.distinct().joinToString("، ") { c -> own(c) }) },
        Todo.CASH to if (!u.can("rc", "deliver", "bal")) emptyList() else cash.filter { codHeld(it) > .004 || lacksReceipt(it, receipts) }.map { r ->
            val held = codHeld(r); TodoItem(r.str("id"), "${term(cashHolder(r))}: ${money(if (held > .004) held else r.num("amt"), r.str("cur"))}", listOf(own(r.str("cust")), ltr(r.str("ship")), if (lacksReceipt(r, receipts)) "بلا وصل استلام" else "").filter { it.isNotEmpty() }.joinToString("، ")) },
        Todo.UNBILLED to if (!u.can("inv")) emptyList() else open.flatMap { h -> cargoOf(h).filter { c -> c.str("cust").isNotBlank() && ledger.ofCargo(h, c).none(ledger::billed) }.map { c -> TodoItem(h.str("code"), c.str("cust"), listOfNotNull(c.str("pk").takeIf { it.isNotEmpty() }?.let { packsText(parseNum(it)) }, ltr(h.str("code"))).joinToString("، ")) } },
        Todo.OVERDUE to if (!u.can("inv") || !u.can("bal")) emptyList() else inv.filter { it.str("due").isNotEmpty() && it.str("due") < today && ledger.remaining(it) > .004 && it.str("st") in setOf("sent", "partial") }.sortedBy { it.str("due") }.map {
            TodoItem(it.str("code"), "${ltr(it.str("code"))} ${own(it.str("rcv"))}".trim(), "المتبقي ${money(ledger.remaining(it), curOf(it))}، متأخرة ${counted(lateDays(it.str("due"), today).toInt(), "يوماً واحداً", "يومين", "أيام", "يوماً")}") },
        Todo.DRAFT to if (!u.can("inv")) emptyList() else inv.filter { ledger.status(it) == InvStatus.DRAFT }.sortedByDescending { it.str("date") }.map { TodoItem(it.str("code"), "${ltr(it.str("code"))} ${it.str("rcv").let { n -> if (n.isEmpty()) "بلا مستلم" else own(n) }}", listOf(money(it.num("t"), curOf(it)), ltr(it.str("ship"))).filter { s -> s.isNotEmpty() }.joinToString("، ")) },
        Todo.ARRIVED to open.filter { rawStage(it) == "ar" || rawStage(it) == "cu" }.mapNotNull { h -> val left = cargoOf(h).count { !fullyDelivered(it) }; if (left == 0) null else TodoItem(h.str("code"), ltr(h.str("code")), "${stageOf(h).label}، ${counted(left, "حمولة واحدة", "حمولتان", "حمولات", "حمولة")} بانتظار التسليم") },
        Todo.COSTS to if (!u.can("cost")) emptyList() else ships.mapNotNull { h -> val m = LinkedHashMap<String, Double>(); costsOf(h).forEach { x -> if (costLeft(x) > .004) m.merge(x.str("cur").ifEmpty { curOf(h) }, costLeft(x)) { a, b -> r2(a + b) } }; if (m.isEmpty()) null else TodoItem(h.str("code"), ltr(h.str("code")), "المتبقي للموردين ${sum(m)}") }
    ).filterValues { it.isNotEmpty() }
}
fun lateDays(due: String, today: String): Long = try { ChronoUnit.DAYS.between(LocalDate.parse(due), LocalDate.parse(today)) } catch (_: java.time.DateTimeException) { 0 }

/** id: رقم السجل، أو معرّف العميل وحمولة المستودع */
data class Hit(val kind: Record, val id: String, val title: String, val sub: String)
class Shelf(val ships: Map<String, Doc>, val loads: Map<String, Doc>, val invoices: Map<String, Doc>, val receipts: Map<String, Doc>, val customers: Map<String, Doc>)

/** q فارغ: كل السجلات، الأحدث أولاً */
fun Shelf.find(kind: Record, q: String, max: Int): List<Hit> {
    val k = norm(q)
    fun hit(vararg s: String) = k.isEmpty() || norm(s.joinToString(" ")).contains(k)
    fun paid(x: Doc) = listOf(own(x.str("rcv")), money(x.num("t"), curOf(x))).filter { it.isNotEmpty() }.joinToString("، ")
    return when (kind) {
        Record.SHIPMENT -> ships.values.filter { s -> hit(s.str("code"), s.str("bl"), s.str("cont"), s.str("car"), s.str("from"), s.str("to"), cargoOf(s).joinToString(" ") { "${it.str("cust")} ${it.str("goods")} ${it.str("wcode")}" }) }.sortedByDescending { it.str("code") }.map { s -> Hit(kind, s.str("code"), ltr(s.str("code")), (listOf(stageOf(s).label) + cargoOf(s).map { it.str("cust") }.distinct().take(2)).joinToString("، ")) }
        Record.LOAD -> loads.entries.filter { (_, x) -> hit(x.str("code"), x.str("cu"), x.str("goods"), x.str("rcN")) }.sortedByDescending { it.value.str("date") }.map { (id, x) -> Hit(kind, id, ltr(x.str("code")), listOf(x.str("cu"), x.str("goods")).filter { it.isNotEmpty() }.joinToString("، ") { own(it) }) }
        Record.INVOICE -> invoices.values.filter { hit(it.str("code"), it.str("rcv"), it.str("offno")) }.sortedByDescending { it.str("code") }.map { Hit(kind, it.str("code"), ltr(it.str("code")), paid(it)) }
        Record.RECEIPT -> receipts.values.filter { hit(it.str("code"), it.str("rcv")) }.sortedByDescending { it.str("code") }.map { Hit(kind, it.str("code"), ltr(it.str("code")), paid(it)) }
        Record.CUSTOMER -> customers.entries.filter { (_, c) -> hit(c.str("name"), c.strs("aliases").joinToString(" "), c.str("phone"), c.str("code")) }.sortedBy { it.value.str("name") }.map { (id, c) -> Hit(kind, id, c.str("name"), listOf(ltr(c.str("code")), ltr(c.str("phone"))).filter { it.isNotEmpty() }.joinToString("، ")) }
    }.take(max)
}
