package com.portist.core

import java.time.LocalDate

/* فحص التطابق المحاسبي (runAudit في src/js/50-documents-notes.js) وملفات المحاسب (src/js/90-nav-settings-accounting.js) */

/** ref: المستند الذي يفتحه السطر إن وُجد؛ bad: خلل يحتاج تصحيحاً، وغيره للعلم */
class Finding(val text: String, val ref: String = "", val receipt: Boolean = false, val bad: Boolean = false)
/** ok: ما يُقال إن خلا القسم من الملاحظات */
class AuditPart(val title: String, val ok: String, val list: List<Finding>)

/** أرقام ناقصة بين أول مستند وآخره؛ يتوقف العد عند 16 كي لا تطول القائمة */
private fun gaps(codes: Collection<String>, pre: String): List<String> {
    val re = Regex("^$pre-(\\d+)$", RegexOption.IGNORE_CASE); val n = codes.mapNotNull { re.find(it)?.groupValues?.get(1)?.toLongOrNull() }.sorted(); val out = ArrayList<String>()
    for (i in 1 until n.size) { var x = n[i - 1] + 1; while (x < n[i] && out.size <= 15) { out += "$pre-" + x.toString().padStart(4, '0'); x++ } }
    return out
}

/** receipts: الوصولات كاملةً، لأن القائمة لا تحمل التوزيع */
fun audit(invoices: Map<String, Doc>, receipts: Map<String, Doc>): List<AuditPart> {
    fun missing(l: List<String>, what: String) = if (l.isEmpty()) null else Finding("$what: ${l.joinToString("، ") { ltr(it) }}" + if (l.size > 15) " …" else "")
    val covered = HashMap<String, Double>(); val orphan = ArrayList<Finding>(); val dead = ArrayList<Finding>(); val credit = LinkedHashMap<String, Double>()
    for ((no, r) in receipts) {
        if (!validReceipt(r) || !moneyReceipt(r)) continue
        val worth = allocatedValue(r)
        for ((c, v) in allocated(r)) {
            covered[c] = r2((covered[c] ?: 0.0) + (worth[c] ?: v)); val t = invoices[c]
            fun say(why: String) = Finding("${ltr(no)} موزَّع على ${ltr(c)} ($why)", no, receipt = true, bad = true)
            if (t == null) orphan += say("غير موجودة") else when (InvStatus.of(t.str("st"))) { InvStatus.VOID -> dead += say("ملغاة"); InvStatus.DRAFT -> dead += say("مسودة"); else -> {} }
        }
        val un = unallocated(r); if (un > .004) credit[curOf(r)] = r2((credit[curOf(r)] ?: 0.0) + un)
    }
    val manual = ArrayList<Finding>(); val bad = ArrayList<Finding>()
    for ((c, d) in invoices) {
        val st = InvStatus.of(d.str("st")); if (st == InvStatus.DRAFT || st == InvStatus.VOID) continue
        val pd = d.num("pd"); val al = covered[c] ?: 0.0; val df = r2(pd - al)
        if (df > .004) manual += Finding("${ltr(c)}: المدفوع ${ltr(amount(pd))} والموزَّع من الوصولات ${ltr(amount(al))}، والفرق ${ltr(amount(df))} دفعة يدوية بدون وصل", c)
        else if (df < -.004) bad += Finding("${ltr(c)}: الموزَّع من الوصولات ${ltr(amount(al))} أكبر من المدفوع ${ltr(amount(pd))}. خلل يحتاج تصحيحاً", c, bad = true)
    }
    return listOf(
        AuditPart("فجوات التسلسل", "لا فجوات في تسلسل الفواتير والوصولات", listOfNotNull(missing(gaps(invoices.keys, "PST"), "فواتير مفقودة من التسلسل"), missing(gaps(receipts.keys, "RC"), "وصولات مفقودة من التسلسل"))),
        AuditPart("تطابق الوصولات مع «المدفوع» في الفواتير", "كل مبالغ «المدفوع» مطابقة لتوزيعات الوصولات", bad + manual),
        AuditPart("توزيعات على فواتير غير صالحة", "كل التوزيعات تشير إلى فواتير قائمة", orphan + dead),
        AuditPart("دفعات غير موزعة", "لا مبالغ غير موزعة", if (credit.isEmpty()) emptyList() else listOf(Finding("إجمالي غير الموزَّع ${credit.entries.joinToString(" و") { money(it.value, it.key) }}. يظهر رصيداً دائناً في كشوف أصحابه"))))
}

// ---------- ملفات CSV ----------
/** علامة الترميز في البداية كي يقرأ Excel العربية، وكل خانة بين علامتي تنصيص */
fun csv(rows: List<List<Any?>>): String = "\uFEFF" + rows.joinToString("\r\n") { r -> r.joinToString(",") { v -> "\"" + (when (v) { null -> ""; is Double -> plain(v); else -> v.toString() }).replace("\"", "\"\"") + "\"" } }

enum class Export(val file: String, val label: String) { INVOICES("invoices", "الفواتير"), RECEIPTS("receipts", "الوصولات"), BALANCES("customer-balances", "أرصدة العملاء"), COSTS("shipment-costs", "تكاليف الشحنات") }
fun Export.fileName(today: String) = "portist-$file-$today.csv"

private val STATE = mapOf("draft" to "Draft", "sent" to "Sent", "partial" to "Partial", "paid" to "Paid", "void" to "Void")
/** بند تكلفة مع مكانه: رقم الشحنة أو inv:رقم الفاتورة، وعملة ذلك المكان، وحمولات الشحنة */
class CostAt(val target: String, val base: String, val x: Doc, val cons: List<Doc>) { val invoice get() = target.startsWith("inv:"); val code get() = target.removePrefix("inv:"); val cur get() = x.str("cur").ifEmpty { base } }
fun costsAt(ships: Collection<Doc>, icosts: Map<String, Doc>, invoices: Map<String, Doc>): List<CostAt> =
    ships.flatMap { h -> costsOf(h).map { CostAt(h.str("code"), curOf(h), it, cargoOf(h)) } } + icosts.filter { it.value.str("inv").isNotEmpty() }.map { (id, x) -> CostAt("inv:" + x.str("inv"), invoices[x.str("inv")]?.let(::curOf) ?: "$", x.with("id" to id), emptyList()) }
/** اسم صاحب الحمولة التي تُحمَّل عليها التكلفة، أو فارغ إن لم تعد موجودة */
fun CostAt.bearer(): String = cons.firstOrNull { it.str("id") == x.str("cid") }?.str("cust").orEmpty()

class Books(val invoices: Map<String, Doc>, val receipts: Map<String, Doc>, val ships: Collection<Doc>, val customers: Customers, val icosts: Map<String, Doc>)
/** from وto اختياريان؛ وأرصدة العملاء لا تتأثر بالفترة كما في الموقع */
fun Books.rows(kind: Export, from: String = "", to: String = ""): List<List<Any?>> {
    fun within(d: String) = (from.isEmpty() || d >= from) && (to.isEmpty() || d <= to)
    val order = compareBy<Doc>({ it.str("date") }, { it.str("code") })
    return when (kind) {
        Export.INVOICES -> listOf(listOf("Invoice No", "Official Invoice No", "Date", "Due Date", "Customer", "Customer Code", "Status", "Currency", "Total", "Paid", "Balance", "Shipment", "Doc Type", "Ref Invoice")) +
            invoices.map { (k, d) -> d.with("code" to k) }.filter { within(it.str("date")) }.sortedWith(order).map { d ->
                val st = d.str("st").ifEmpty { "draft" }; val t = d.num("t"); val pd = d.num("pd")
                listOf(d.str("code"), d.str("offno"), d.str("date"), d.str("due"), d.str("rcv"), d.str("cref"), STATE[st] ?: st, curOf(d), t, pd, if (st != "draft" && st != "void") r2(t - pd) else 0.0, d.str("ship"), when (d.str("note")) { "cr" -> "Credit note"; "db" -> "Debit note"; else -> "Invoice" }, d.str("ref")) }
        Export.RECEIPTS -> listOf(listOf("Receipt No", "Date", "Received From", "Method", "Reference", "Currency", "Amount", "Status", "Applied To", "Unallocated Credit")) +
            receipts.map { (k, d) -> d.with("code" to k) }.filter { moneyReceipt(it) && within(it.str("date")) }.sortedWith(order).map { d ->
                val worth = allocatedValue(d); val far = foreignParts(d).reversed().associate { it.str("inv") to it.str("icu") }
                listOf(d.str("code"), d.str("date"), d.str("from").ifEmpty { d.str("rcv") }, d.str("method"), d.str("ref"), curOf(d), d.num("t"), if (validReceipt(d)) "Valid" else "Void",
                    allocated(d).entries.joinToString(" | ") { (k, v) -> "$k:${plain(v)}" + (far[k]?.let { "→${plain(worth[k] ?: 0.0)} $it" } ?: "") }, unallocated(d)) }
        Export.BALANCES -> accountsOf(customers, invoices.map { (k, d) -> d.with("code" to k) }, receipts.map { (k, d) -> d.with("code" to k) }, emptyList()).let { acc -> listOf(listOf("Customer", "Customer Code", "Currency", "Invoiced", "Paid on Invoices", "Unallocated Receipts (credit)", "Balance Due (+) / Credit (-)")) +
            customers.all.values.sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("ar"))) { it.str("name") }).flatMap { c ->
                balances(acc.getValue(c.str("id"))).filter { (_, b) -> Math.abs(b.invoiced) + Math.abs(b.paid) + Math.abs(b.credit) > .004 }
                    .map { (cu, b) -> listOf(c.str("name"), c.str("code"), cu, r2(b.invoiced), r2(b.paid), r2(b.credit), b.due) } } }
        Export.COSTS -> listOf(listOf("Date", "Shipment", "Type", "Description", "Supplier", "Amount", "Currency", "Equivalent in shipment currency", "Shipment currency", "Allocated to", "On behalf of customer", "Re-billed amount", "Paid (full)", "Paid amount", "Remaining", "Paid date")) +
            costsAt(ships, icosts, invoices).filter { within(it.x.str("date")) }.sortedBy { it.x.str("date") }.map { l -> val x = l.x; val rb = x.bool("rb")
                listOf(x.str("date"), l.target, x.str("type"), x.str("desc"), x.str("sup"), x.num("amt"), x.str("cur").ifEmpty { l.base }, costIn(x, l.base), l.base, if (x.str("cid").isEmpty()) "Shared" else l.bearer(), if (rb) "yes" else "no",
                    if (!rb) "" else if (x.str("rba").isEmpty()) x.num("amt") else x.num("rba"), if (x.bool("pd")) "yes" else "no", costPaid(x), costLeft(x), x.str("pdDate")) }
    }
}
suspend fun Portist.logExport(kinds: List<Export>) = log("تصدير للمحاسب", kinds.joinToString(",") { when (it) { Export.INVOICES -> "inv"; Export.RECEIPTS -> "rc"; Export.BALANCES -> "bal"; Export.COSTS -> "cost" } })

/** أول يوم من الشهر الماضي وآخره، وهو أكثر ما يطلبه المحاسب */
fun lastMonth(today: LocalDate): Pair<String, String> = today.withDayOfMonth(1).let { "${it.minusMonths(1)}" to "${it.minusDays(1)}" }
