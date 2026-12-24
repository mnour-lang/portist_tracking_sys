package com.portist.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * التقارير الداخلية كما في الموقع: تقرير التسليم (shOpsReport0 في 50-documents-notes.js)، وربحية الشحنة وملخصها (60-costs-currency.js)،
 * وسجل التكاليف وتصفيته (b0-costs-center.js). الكلمات بالعربية هنا، وترجمتها من قاموس الموقع في Words.kt.
 */

private val byName: Comparator<String> = java.text.Collator.getInstance(java.util.Locale("ar")).let { c -> Comparator { a, b -> c.compare(a, b) } }
private fun Lang.stage(k: String) = STAGES.getValue(k).let { w(it.first, it.second, it.third) }
private fun Lang.mode(k: String) = MODE[k]?.let { w(it.first, it.second, it.third) } ?: "—"
private fun two(v: Double) = plain(Math.round(v * 100) / 100.0)
private fun percent(v: Double?) = if (v == null) "—" else ltr("${plain(v)}%")

// ---------- مستحقات الحمولة ----------
/** goods: ثمن البضاعة المسجَّل في المستودع، وغيره أجور الشحن المفوترة؛ due فارغ: مدفوعة */
class CargoDue(val goods: Boolean, val due: Map<String, Double>)
/** المتبقي من سعر بيع حمولة المستودع، أو null إن لم يُحدَّد سعرها */
fun goodsLeft(load: Doc): Double? { val p = load.num("pr"); val d = load.num("pd"); return if (p <= 0) null else if (d <= 0) p else if (d >= p - .005) 0.0 else r3(p - d) }
fun duesOf(sh: Doc, i: Int, ledger: Ledger, loads: Map<String, Doc>): List<CargoDue> {
    val c = cargoOf(sh)[i]; val inv = ledger.links(sh).values.filter { l -> l.to.any { it.first == i } && ledger.live(l.invoice) }.map { it.invoice }; val m = LinkedHashMap<String, Double>()
    inv.forEach { m.merge(curOf(it), it.num("t") - it.num("pd"), Double::plus) }
    return listOfNotNull(if (inv.isEmpty()) null else CargoDue(false, m.filterValues { it > .004 }), loads[c.str("wid")]?.let { r -> goodsLeft(r)?.let { left -> CargoDue(true, if (left > 0) mapOf(r.str("pcu").ifEmpty { "$" } to left) else emptyMap()) } })
}
/** ما بقي على الشحنة كلها، أو null إن لم يكن لها فواتير ولا أسعار بيع */
private fun owedOnShip(sh: Doc, cargo: List<Int>, ledger: Ledger, loads: Map<String, Doc>): Map<String, Double>? {
    val m = LinkedHashMap<String, Double>(); val links = ledger.links(sh).values.filter { ledger.live(it.invoice) }
    cargoOf(sh).indices.flatMap { i -> links.filter { l -> l.to.any { it.first == i } } }.distinct().forEach { l -> val v = r2(l.invoice.num("t") - l.invoice.num("pd")); if (v > .004) m.merge(curOf(l.invoice), v) { a, b -> r2(a + b) } }
    val goods = cargo.flatMap { duesOf(sh, it, ledger, loads) }; goods.filter { it.goods }.forEach { g -> g.due.forEach { (cu, v) -> m.merge(cu, v, Double::plus) } }
    return if (goods.isEmpty()) null else m
}

// ---------- تقرير حالة وتوزيع الشحنة ----------
/** ألوان المدن بترتيب ثابت؛ والرمادي لما لم تُحدَّد مدينته */
val CITY_COLORS = listOf(0xFF0F8F86, 0xFFC93650, 0xFF2B5FB4, 0xFFA86A00, 0xFF6D3FC0, 0xFF157A48, 0xFFB8478A, 0xFF3D6A7A).map { it.toInt() }
val NO_CITY = 0xFF7A8A8F.toInt()

/** ما ينقص الحمولة كي تُسلَّم: مدينة ومستلم وهاتف وعنوان */
fun missingFor(c: Doc): List<String> = listOf("rcC" to "مدينة التسليم", "rcN" to "اسم المستلم", "rcP" to "هاتف المستلم", "rcA" to "العنوان التفصيلي").filter { c.str(it.first).isBlank() }.map { it.second }
/** الحمولات التي لم تُسلَّم بعد وبياناتها ناقصة */
fun incomplete(sh: Doc): List<Pair<Doc, List<String>>> = if (rawStage(sh) == "dn") emptyList() else cargoOf(sh).filter { it.str("cust").isNotBlank() && !fullyDelivered(it) }.map { it to missingFor(it) }.filter { it.second.isNotEmpty() }

/** amounts: المبالغ لمن يطلع على الأرصدة، وغيره يرى الحالة فقط */
fun opsPaper(sh: Doc, ledger: Ledger, loads: Map<String, Doc>, today: String, g: Lang, amounts: Boolean): Paper {
    val st = rawStage(sh); val keys = STAGES.keys.toList(); val at = keys.indexOf(st); val all = cargoOf(sh); val cs = all.indices.filter { all[it].str("cust").isNotBlank() }; val hist = sh.docs("hist"); val eta = sh.str("eta"); val b = ArrayList<Block>()
    fun day(k: String) = hist.firstOrNull { it.str("st") == k }?.str("date").orEmpty()
    class Sum(l: List<Int>) { val n = l.size; val pk = l.sumOf { all[it].num("pk") }; val done = l.sumOf { minOf(all[it].num("pk"), deliveredPk(all[it])) }; val cbm = l.sumOf { all[it].num("cbm") }; val kg = l.sumOf { all[it].num("kg") }; val left get() = pk - done }
    val t = Sum(cs); val late = if (eta.isNotEmpty() && (st == "ld" || st == "tr")) runCatching { ChronoUnit.DAYS.between(LocalDate.parse(eta.take(10)), LocalDate.parse(today)) }.getOrDefault(0L) else 0L
    b += Facts(listOfNotNull(Fact(g.x("رقم الشحنة"), side(sh.str("code"))), Fact(g.x("تاريخ التقرير"), ltr(today)), Fact(g.x("حالة الشحنة"), g.stage(st) + if (posted(sh)) " · " + g.r("مُرحَّلة") else ""), Fact(g.x("طريقة الشحن"), g.mode(sh.str("mode"))),
        Fact(g.x("البوليصة BL / AWB"), side(sh.str("bl"))), Fact(g.x("رقم الحاوية"), side(sh.str("cont"))), Fact(g.x("الناقل / الباخرة"), orDash(sh.str("car"))), Fact(g.x("المسار"), routeText(sh, g), 2), Fact(g.x("تاريخ الشحن"), side(sh.str("sd"))),
        Fact(g.x("الوصول المتوقع"), side(eta) + if (late > 0) " (${g.r("متأخرة")} $late ${g.r("يوم")})" else ""), if (sh.str("notes").isEmpty()) null else Fact(g.x("ملاحظات الشحنة"), sh.str("notes"), 3)))

    val now = if (st == "dn") 5 else at; val ready = st == "ar" || st == "cu" || st == "dn"
    b += Heading(g.x("موقف الشحنة"))
    b += Steps(keys.take(4).mapIndexed { i, k -> val d = day(k); if (k == "ar" && i >= now && eta.isNotEmpty()) Stop(g.stage(k), g.r("متوقع") + " " + ltr(eta), true) else Stop(g.stage(k), if (d.isNotEmpty()) ltr(d) else if (i == now) g.r("الآن") else "—") } +
        Stop(g.r("التسليم للعملاء"), if (st == "dn") day("dn").let { if (it.isEmpty()) g.r("اكتمل") else ltr(it) } else if (t.done > 0) "${plain(t.done)} ${g.w("من", "of", "/")} ${plain(t.pk)} ${g.r("طرد")}" else g.r("لم يبدأ"), t.done > 0 && st != "dn"), now)
    b += Para(if (ready) g.r("الشحنة جاهزة للتسليم") + "." else g.r("الشحنة لم تصل بعد") + (if (eta.isEmpty()) "" else " — ${g.r("الوصول المتوقع")} ${ltr(eta)}") + g.r("، والتسليم يبدأ بعد الوصول والتخليص") + ".", style = Style.CENTER, tone = if (ready) MarkTone.GREEN else MarkTone.AMBER)

    val none = g.r("غير محدّدة"); val cities = cs.groupBy { norm(all[it].str("rcC").trim().ifEmpty { none }) }.values.map { l -> l.first().let { all[it].str("rcC").trim().ifEmpty { none } } to l }
        .sortedWith(compareBy<Pair<String, List<Int>>> { it.first == none }.thenByDescending { Sum(it.second).left }.thenBy(byName) { it.first })
    fun color(i: Int) = if (cities[i].first == none) NO_CITY else CITY_COLORS[i % CITY_COLORS.size]
    b += Heading(g.x("ملخص الحمولات"))
    b += Cards(listOf(Card(g.x("الحمولات / العملاء"), "${t.n}"), Card(g.x("مدن التسليم"), "${cities.count { it.first != none }}"), Card(g.x("إجمالي الطرود"), plain(t.pk), sub = "${two(t.cbm)} ${g.r("م")}³ · ${two(t.kg)} ${g.r("كغ")}"), Card(g.x("المُسلَّم"), "${plain(t.done)} ${g.w("من", "of", "/")} ${plain(t.pk)}", Shade.TEAL)))
    b += Progress(if (t.pk > 0) t.done / t.pk else 0.0)
    owedOnShip(sh, cs, ledger, loads)?.let { m -> val l = m.filterValues { it > .004 }; b += Strip(listOf(g.r("المستحقات المالية للشحنة") to if (m.isEmpty()) g.r("مدفوعة") else if (amounts) l.entries.joinToString(" + ") { money(it.value, it.key) } else g.r("يوجد مستحقات غير مسدّدة")), if (m.isEmpty()) MarkTone.GREEN else MarkTone.RED) }
    val note = g.r("تقرير تشغيلي لمسؤول التوزيع والتسليم، ويتضمن حالة مستحقات الحمولات") + "."
    fun paper() = Paper("SHIPMENT DELIVERY REPORT", g.x("تقرير حالة وتوزيع الشحنة"), g, b, note, "${g.r("تقرير حالة وتوزيع الشحنة")} ${sh.str("code")}", "${g.r("تقرير حالة وتوزيع الشحنة")} ${ltr(sh.str("code"))}")
    if (cs.isEmpty()) { b += Para(g.r("لا توجد حمولات مسجلة في هذه الشحنة") + ".", style = Style.SMALL); return paper() }

    b += Heading(g.x("توزيع الحمولات حسب مدينة التسليم"), "(${g.r("الجزء الملوَّن متبقٍ، والفاتح مُسلَّم")})")
    b += Bars(cities.mapIndexed { i, (name, l) -> val s = Sum(l); Bar(name, "(${s.n})", s.left, s.done, "${plain(s.left)} ${g.w("من", "of", "/")} ${plain(s.pk)}", color(i)) })
    b += Heading(g.x("تفاصيل التوزيع"))
    fun dues(i: Int): String { val l = duesOf(sh, i, ledger, loads); return if (l.isEmpty()) "—" else l.joinToString("\n") { o -> (if (l.size > 1) g.r(if (o.goods) /*r*/"البضاعة" else /*r*/"الشحن") + " " else "") + if (o.due.isEmpty()) g.r("مدفوعة") else if (amounts) o.due.entries.joinToString("\n") { money(it.value, it.key) } else g.r("غير مسدّدة") } }
    cities.forEachIndexed { k, (name, l) -> val s = Sum(l)
        b += Band(name, listOf("${s.n} ${g.r("حمولة")}", "${plain(s.pk)} ${g.r("طرد")} · ${two(s.cbm)} ${g.r("م")}³ · ${two(s.kg)} ${g.r("كغ")}", "${g.r("المتبقي")} ${plain(s.left)}"), if (s.pk > 0) s.done / s.pk else 0.0, color(k))
        b += Table(listOf(Tx("#"), g.x("العميل / البضاعة"), g.x("الطرود"), Tx("${g.r("م")}³ / ${g.r("كغ")}"), g.x("المستلم والعنوان"), g.x("مُسلَّم / متبقٍ"), g.x("الحالة"), g.x("المستحقات")), l.sortedWith(compareBy(byName) { all[it].str("cust") }).flatMapIndexed { j, i ->
            val c = all[i]; val pk = c.num("pk"); val done = minOf(pk, deliveredPk(c)); val state = if (fullyDelivered(c)) /*r*/"سُلّمت" else if (deliveredPk(c) > 0) /*r*/"تسليم جزئي" else /*r*/"لم تُسلَّم"
            listOfNotNull(Row(listOf(Cell("${j + 1}"), Cell(c.str("cust"), orDash(c.str("goods")), true), Cell(plain(pk)), Cell(orDash(c.str("cbm")), orDash(c.str("kg"))), Cell(c.str("rcN").ifEmpty { "— " + g.r("اسم المستلم غير مسجَّل") }, listOf(c.str("rcP").let { if (it.isEmpty()) "" else "· " + ltr(it) }, c.str("rcA")).filter { it.isNotEmpty() }.joinToString("\n"), c.str("rcN").isNotEmpty()),
                Cell("${plain(done)} / ${plain(maxOf(0.0, pk - done))}"), Cell(g.r(state), ltr(c.docs("dl").lastOrNull()?.str("date").orEmpty())), Cell(dues(i)))),
                if (listOf("snN", "snP", "snA").all { c.str(it).isEmpty() }) null else Row(listOf(Cell("${g.r("المرسل")}: ${orDash(c.str("snN"))}${c.str("snP").let { if (it.isEmpty()) "" else " · " + ltr(it) }}${c.str("snA").let { if (it.isEmpty()) "" else " — $it" }}")), wide = true),
                if (c.str("nt").isBlank()) null else Row(listOf(Cell("${g.r("ملاحظات")}: ${c.str("nt")}")), wide = true)) }, listOf(.35f, 1.9f, .75f, .9f, 2.2f, .95f, 1.1f, 1.35f), lead = 1, start = setOf(4))
    }
    b += Heading(g.x("سجل التسليم")); val log = cs.flatMap { i -> all[i].docs("dl").map { all[i] to it } }.sortedWith(compareBy({ it.second.str("date") }, { it.second.str("no") }))
    if (log.isEmpty()) b += Para(g.r("لم تُسجَّل أي عملية تسليم بعد") + ".", style = Style.SMALL)
    else b += Table(listOf(g.x("الوصل"), g.x("التاريخ"), g.x("العميل"), g.x("المدينة"), g.x("الطرود"), g.x("المستلم الفعلي"), g.x("ملاحظة")), log.map { (c, d) -> Row(listOf(Cell(side(d.str("no"))), Cell(side(d.str("date"))), Cell(c.str("cust")), Cell(orDash(c.str("rcC").trim())), Cell(plain(d.num("pk"))), Cell(orDash(d.str("by")), d.str("idn").let { if (it.isEmpty()) "" else "(${ltr(it)})" }), Cell(d.str("note")))) },
        listOf(1f, 1.05f, 1.7f, 1f, .7f, 1.4f, 1.5f), start = setOf(2, 3, 5, 6))
    b += Boxes(listOf(/*r*/"مسؤول التوزيع والتسليم", /*r*/"مسؤول العمليات").map { "${g.r(it)}\n${g.r("الاسم: …………………")}\n${g.r("التاريخ: …………………")}" })
    return paper()
}

// ---------- تقرير ربحية الشحنة ----------
private val ALLOC_WORDS = mapOf("cbm" to /*r*/"حسب الحجم CBM", "pk" to /*r*/"حسب عدد الطرود", "eq" to /*r*/"بالتساوي", "rev" to /*r*/"حسب الإيراد")
/** ملاحظات التقرير عمّا لا يدخل في الحساب أو يحتاج استكمالاً */
fun profitNotes(sh: Doc, f: Fin, g: Lang): List<String> = listOfNotNull(
    if (f.unbilled.isEmpty()) null else g.r("حمولات لم تُفوتَر بعد (إيرادها صفر وتكلفتها محسوبة)") + ": " + f.unbilled.joinToString(g.r("،") + " "),
    if (f.other.isEmpty()) null else g.r("مبالغ بعملة أخرى بلا سعر صرف (غير محتسبة في الربح) — أدخل سعر الصرف لكل مبلغ") + ": " + f.other.joinToString(" · ") { "$it ${amount(f.revBy[it] ?: 0.0)} / ${amount(f.costBy[it] ?: 0.0)}" } + " (${g.r("إيراد")} / ${g.r("تكلفة")})",
    if (f.autoFreight) g.r("أجرة الشحن الدولي محسوبة تلقائياً من حقل أجرة الشحنة وموزَّعة حسب حصص الحمولات. سجّل بنداً بنفس النوع لتعديلها") else null,
    if (f.total.pt > .004) g.r("تتضمن الشحنة رسوماً مدفوعة نيابة عن العميل: إيرادها يُفصل عن إيراد الخدمات والهامش محسوب على إيراد الخدمات فقط") else null,
    if (f.total.unpaid > .004) g.r("تكاليف غير مدفوعة بعد (التزامات)") + ": " + money(f.total.unpaid, f.cur) else null,
    if (cargoOf(sh).isEmpty() && f.total.cost != 0.0) g.r("لا حمولات: لا يمكن توزيع التكاليف") else null)

fun profitPaper(sh: Doc, f: Fin, today: String, g: Lang): Paper {
    val t = f.total; val cur = f.cur; val b = ArrayList<Block>()
    fun sum(k: String, v: String, tint: Boolean = false, bold: Boolean = tint) = Row(listOf(Cell(k, bold = bold), Cell(v, bold = bold)), tint = tint)
    fun list(rows: List<Row>) = Table(emptyList(), rows, listOf(2.6f, 1f))
    fun byType(k: Load) = f.lines.filter { it.load == k && it.cur == cur }.groupBy { it.type }.map { (n, l) -> n to l.fold(0.0) { a, x -> r2(a + x.amt) } }
    b += Facts(listOf(Fact(g.x("رقم الشحنة"), side(sh.str("code"))), Fact(g.x("تاريخ التقرير"), ltr(today)), Fact(g.x("المسار"), routeText(sh, g)), Fact(g.x("البوليصة"), side(sh.str("bl"))), Fact(g.x("الحالة"), g.stage(rawStage(sh)) + if (posted(sh)) " · " + g.r("مُرحَّلة") else ""), Fact(g.x("عملة الشحنة"), cur), Fact(g.x("توزيع التكاليف المشتركة"), g.r(ALLOC_WORDS.getValue(f.alloc)))))
    b += Cards(listOf(Card(g.x("الإيرادات"), amount(t.rev)), Card(g.x("التكاليف"), amount(t.cost)), Card(g.x("صافي الربح"), money(t.net, cur), if (t.net < 0) Shade.DUE else Shade.TEAL), Card(g.x("هامش الربح"), percent(t.margin))))
    b += Heading(g.x("قائمة الدخل"))
    b += list(listOfNotNull(sum(if (f.cash) g.r("إيرادات مقبوضة من العملاء (تُعتَرف عند القبض)") else g.r("إيرادات الفواتير الصادرة"), amount(t.rev), bold = true), if (t.ptR > .004) sum("   " + g.r("منها رسوم مُعاد فوترتها (نيابة عن العميل)"), amount(t.ptR)) else null, if (t.ptR > .004) sum("   " + g.r("إيراد الخدمات"), amount(t.svc)) else null,
        if (Math.abs(t.fx) > .004) sum((if (t.fx > 0) "+ " else "− ") + g.r("فروق عملة محققة عند القبض") + if (f.guess) " (${g.r("تقديرية من أسعار الجدول")})" else "", amount(t.fx)) else null) +
        byType(Load.DIRECT).map { (k, v) -> sum("− ${g.r("تكلفة مباشرة")}: ${g.r(k)}", amount(v)) } + byType(Load.SHARED).map { (k, v) -> sum("− ${g.r("تكلفة مشتركة")}: ${g.r(k)}", amount(v)) } +
        sum(g.r("إجمالي التكاليف"), amount(t.cost), bold = true) + sum(if (f.cash) g.r("الربح المُحقَّق") else g.r("صافي الربح"), money(t.net, cur), true))
    b += Heading(g.x("الوضع النقدي"))
    b += list(listOf(sum(g.r("المحصَّل من العملاء"), amount(t.col)), sum(g.r("المتبقي للتحصيل (ذمم مدينة)"), amount(t.out)), sum(g.r("التكاليف المدفوعة"), amount(t.paid)), sum(g.r("تكاليف غير مدفوعة (التزامات)"), amount(t.unpaid)), sum(g.r("صافي النقد حتى الآن"), money(t.cashNow, cur), true), sum(g.r("الربح المتوقع بعد تحصيل المتبقي"), money(t.expected, cur))))
    if (f.per.isNotEmpty()) { b += Heading(g.x("ربحية الحمولات"))
        b += Table(listOf(g.x("العميل"), Tx("CBM"), g.x("الإيراد"), g.x("المحصَّل"), g.x("تكلفة مباشرة"), g.x("حصة مشتركة"), g.x("الربح"), g.x("الهامش")), f.per.map { p -> Row(listOf(Cell(orDash(p.cargo.str("cust"))), Cell(p.cargo.str("cbm").ifEmpty { "0" }), Cell(if (p.billed) amount(p.rev) else "—"), Cell(amount(p.col)), Cell(amount(p.direct)), Cell(amount(p.shared)), Cell(amount(p.net), bold = true), Cell(percent(p.margin)))) },
            listOf(2f, .6f, 1f, 1f, 1f, 1f, 1f, .8f), listOf(g.r("الإجمالي"), "", amount(t.rev), amount(t.col), amount(t.direct), amount(t.shared), amount(t.net), percent(t.margin))) }
    if (f.lines.isNotEmpty()) { b += Heading(g.x("تفاصيل التكاليف"))
        b += Table(listOf(g.x("البند"), g.x("البيان"), g.x("المورد / الجهة"), g.x("المبلغ"), g.x("تُحمَّل على"), g.x("مدفوعة")), f.lines.map { l -> Row(listOf(Cell(g.r(l.type)), Cell(l.x.str("desc").ifEmpty { if (l.auto) g.r("من حقل أجرة الشحنة") else "" }), Cell(l.x.str("sup").ifEmpty { "—" }), Cell(money(l.amt, l.cur), if (l.orig != 0.0) ltr("${amount(l.orig)} ${l.x.str("cur")} × ${plain(l.rate)}") else ""),
            Cell(when (l.load) { Load.DIRECT -> if (l.auto) g.r("حصص الحمولات") else l.to; Load.SHARED -> g.r("مشتركة"); Load.OUT -> g.r("عملة أخرى") }), Cell(if (l.x.bool("pd")) g.r("نعم") else g.r("لا")))) }, listOf(1.4f, 1.6f, 1.2f, 1.3f, 1.2f, .7f), start = setOf(1, 2)) }
    f.fxInvoices.filter { it.rate > 0 }.let { l -> if (l.isNotEmpty()) { b += Heading(g.x("أسعار الصرف المستخدمة للفواتير"))
        b += Table(listOf(g.x("فاتورة بعملة أخرى"), g.x("العميل"), g.x("المبلغ"), g.x("سعر الصرف"), Tx("${g.r("المعادل")} ($cur)")), l.map { Row(listOf(Cell(ltr(it.code)), Cell(it.cust), Cell(money(it.total, it.cur)), Cell(ltr(plain(Math.round(it.rate * 1e6) / 1e6))), Cell(amount(if (it.byAmount) finSetup(sh).equals.num(it.code) else r2(it.total * it.rate))))) }, listOf(1.2f, 2f, 1.2f, 1f, 1.2f), start = setOf(1)) } }
    profitNotes(sh, f, g).let { if (it.isNotEmpty()) { b += Heading(g.x("ملاحظات")); b += Points(it) } }
    return Paper("SHIPMENT PROFITABILITY REPORT", Tx("${g.r("تقرير ربحية الشحنة")} — ${g.r("داخلي وسري")}"), g, b, g.w("تقرير داخلي: لا يُسلَّم للعملاء. الربح = الإيرادات (فواتير صادرة غير مسودة) − التكاليف المسجلة، ولا يشمل المصاريف العامة غير المسجلة على الشحنة", "Internal report, not for customers. Profit = revenue (issued invoices, drafts excluded) − recorded costs. General expenses not recorded on the shipment are not included",
        "Dahili rapordur, müşterilere verilmez. Kâr = gelirler (taslaklar hariç düzenlenmiş faturalar) − kayıtlı maliyetler. Sevkiyata kaydedilmemiş genel giderler dahil değildir") + ". " +
        (if (f.cash) g.r("سياسة الاعتراف: الإيراد يُعتَرف به عند قبض المبلغ من العميل بغض النظر عن مرحلة الحمولة") else g.r("سياسة الاعتراف: الإيراد يُعتَرف به عند إصدار الفاتورة")) + ".", "${g.r("تقرير ربحية الشحنة")} ${sh.str("code")}", "${g.r("تقرير ربحية الشحنة")} ${ltr(sh.str("code"))}")
}

/** ملخص أرباح الشحنات، ولكل عملة جدولها */
fun profitsPaper(list: List<Pair<Doc, Fin>>, today: String, g: Lang): Paper {
    val by = list.sortedBy { it.first.str("code") }.filter { it.second.total.rev != 0.0 || it.second.total.cost != 0.0 }.groupBy { it.second.cur }; val b = ArrayList<Block>()
    b += Facts(listOf(Fact(g.x("تاريخ التقرير"), ltr(today)), Fact(g.x("عدد الشحنات"), "${by.values.sumOf { it.size }}")))
    if (by.isEmpty()) b += Para(g.r("لا شحنات فيها إيرادات أو تكاليف مسجلة بعد"), style = Style.SMALL)
    for ((cu, l) in by) {
        fun sum(f: (FinTotals) -> Double) = r2(l.sumOf { f(it.second.total) })
        val rev = sum { it.rev }; val net = sum { it.net }
        b += Heading(Tx("${g.r("شحنات بعملة")} $cu"))
        b += Table(listOf(g.x("الشحنة"), g.x("الحالة"), g.x("الإيراد"), g.x("المحصَّل"), g.x("التكاليف"), g.x("صافي الربح"), g.x("الهامش")), l.map { (sh, f) -> val t = f.total; Row(listOf(Cell(ltr(sh.str("code"))), Cell(g.stage(rawStage(sh))), Cell(amount(t.rev)), Cell(amount(t.col)), Cell(amount(t.cost)), Cell(amount(t.net), bold = true), Cell(percent(t.margin)))) },
            listOf(1.2f, 1.4f, 1f, 1f, 1f, 1f, .8f), listOf(g.r("الإجمالي"), "", amount(rev), amount(sum { it.col }), amount(sum { it.cost }), amount(net), percent(if (rev != 0.0) Math.round(net / rev * 1000) / 10.0 else null)))
    }
    return Paper("SHIPMENTS PROFIT SUMMARY", Tx("${g.r("ملخص أرباح الشحنات")} — ${g.r("داخلي وسري")}"), g, b, if (by.isEmpty()) "" else g.r("تقرير داخلي: لا يُسلَّم للعملاء. كل شحنة بعملتها، ولا تُجمع العملات المختلفة معاً") + ".", "${g.r("ملخص أرباح الشحنات")} $today", "${g.r("ملخص أرباح الشحنات")} ${ltr(today)}")
}

// ---------- سجل التكاليف ----------
/** target: رقم شحنة، أو inv: لكل الفواتير التي بلا شحنة، أو فارغ للكل */
data class CostFilter(val target: String = "", val type: String = "", val supplier: String = "", val paid: Boolean? = null, val span: Span = Span.ALL) { val on get() = this != CostFilter() }
fun List<CostAt>.filtered(f: CostFilter, today: LocalDate): List<CostAt> {
    val from = f.span.start(today)?.first; val q = norm(f.supplier)
    return filter { l -> (f.target.isEmpty() || (if (f.target == "inv:") l.invoice else l.target == f.target)) && (f.type.isEmpty() || l.x.str("type") == f.type) && (q.isEmpty() || q in norm(l.x.str("sup"))) && (f.paid == null || (costLeft(l.x) <= .004) == f.paid) && (from == null || l.x.str("date").take(10).let { it.isNotEmpty() && it >= from }) }
        .sortedWith(compareByDescending<CostAt> { it.x.str("date") }.thenByDescending(String.CASE_INSENSITIVE_ORDER) { it.target })
}
class CostSum(val cur: String, val all: Double, val left: Double)
fun List<CostAt>.totals(): List<CostSum> = groupBy { it.cur }.map { (cu, l) -> CostSum(cu, r2(l.sumOf { it.x.num("amt") }), r2(l.sumOf { costLeft(it.x) })) }
class Supplier(val name: String, val lines: List<CostAt>) { val sums = lines.totals(); val open = lines.count { costLeft(it.x) > .004 } }
/** الأكثر بنوداً غير مدفوعة أولاً؛ والاسم الفارغ لبنود بلا مورد */
fun suppliersOf(l: List<CostAt>): List<Supplier> = l.groupBy { norm(it.x.str("sup")) }.values.map { Supplier(it[0].x.str("sup").trim(), it) }.sortedWith(compareByDescending<Supplier> { it.open }.thenBy(byName) { it.name })

fun ledgerPaper(l: List<CostAt>, today: String, g: Lang): Paper = Paper("SHIPMENT COSTS LEDGER", Tx("${g.r("سجل تكاليف الشحنات")} — ${g.r("داخلي وسري")}"), g, listOf(
    Facts(listOf(Fact(g.x("تاريخ التقرير"), ltr(today)), Fact(g.x("عدد البنود"), "${l.size}"))),
    Table(listOf(g.x("التاريخ"), g.x("الشحنة"), g.x("البند"), g.x("البيان"), g.x("المورد / الجهة"), g.x("المبلغ"), g.x("مدفوعة")), l.map { Row(listOf(Cell(side(it.x.str("date"))), Cell((if (it.invoice) g.r("فاتورة") + " " else "") + ltr(it.code)), Cell(g.r(it.x.str("type"))), Cell(it.x.str("desc")), Cell(it.x.str("sup").ifEmpty { "—" }), Cell(money(it.x.num("amt"), it.cur)), Cell(if (it.x.bool("pd")) g.r("نعم") else g.r("لا")))) },
        listOf(1f, 1.1f, 1.3f, 1.6f, 1.2f, 1.2f, .7f), start = setOf(2, 3, 4)),
    Heading(g.x("الإجماليات")), Table(listOf(g.x("العملة"), g.x("الإجمالي"), g.x("غير مدفوع")), l.totals().map { Row(listOf(Cell(it.cur), Cell(amount(it.all)), Cell(amount(it.left)))) }, listOf(1f, 1f, 1f))),
    g.r("تقرير داخلي: لا يُسلَّم للعملاء") + ".", "${g.r("سجل تكاليف الشحنات")} $today", "${g.r("سجل تكاليف الشحنات")} ${ltr(today)}")

fun ledgerRows(l: List<CostAt>): List<List<Any?>> = listOf(listOf("Date", "Shipment", "Type", "Description", "Supplier", "Amount", "Currency", "Equivalent", "Shipment currency", "Allocated to", "Paid", "Paid amount", "Remaining", "Paid date")) +
    l.map { a -> val x = a.x; listOf(x.str("date"), if (a.invoice) "INV ${a.code}" else a.target, x.str("type"), x.str("desc"), x.str("sup"), x.num("amt"), a.cur, costIn(x, a.base) ?: "", a.base, if (x.str("cid").isEmpty()) "Shared" else a.bearer(), if (x.bool("pd")) "yes" else "no", costPaid(x), costLeft(x), x.str("pdDate")) }

/** أرباح الشحنات بعد التصفية؛ والبحث في رقم الشحنة وبوليصتها وحاويتها وعملائها */
enum class ProfitOrder(val label: String) { NEW("الأحدث"), BEST("الأعلى ربحاً"), WORST("الأقل ربحاً") }
fun List<Pair<Doc, Fin>>.picked(span: Span, search: String, order: ProfitOrder, today: LocalDate): List<Pair<Doc, Fin>> {
    val from = span.start(today)?.first; val q = norm(search)
    val l = filter { (h, _) -> (from == null || openedOn(h).let { it.isNotEmpty() && it >= from }) && (q.isEmpty() || q in norm((listOf(h.str("code"), h.str("bl"), h.str("cont")) + cargoOf(h).map { it.str("cust") }).joinToString(" "))) }
    return when (order) { ProfitOrder.NEW -> l.sortedByDescending { it.first.str("code") }; ProfitOrder.BEST -> l.sortedByDescending { it.second.total.net }; ProfitOrder.WORST -> l.sortedBy { it.second.total.net } }
}

/** عملات الشحنات والفواتير التي عليها تكاليف، الأكثر استخداماً أولاً */
fun profitCurrencies(ships: Collection<Doc>, costs: List<CostAt>): List<String> = (ships.map(::curOf) + costs.filter { it.invoice }.map { it.base }).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

/** فاتورة بلا شحنة سُجّلت عليها تكاليف مباشرة. missing: بند بعملة أخرى دون سعر صرف فلا يدخل في التكلفة */
class InvoiceNet(val code: String, val invoice: Doc, val inv: Double, val col: Double, val rev: Double, val cost: Double, val unpaid: Double, val missing: Boolean) { val net = r2(rev - cost) }
fun invoiceNets(costs: List<CostAt>, invoices: Map<String, Doc>, cur: String, cash: Boolean, span: Span, search: String, today: LocalDate): List<InvoiceNet> {
    val from = span.start(today)?.first; val q = norm(search)
    return costs.filter { it.invoice && it.base == cur }.groupBy { it.code }.map { (code, l) ->
        val i = invoices[code] ?: EMPTY; val eq = l.map { it.x to costIn(it.x, cur) }; val inv = maxOf(i.num("t"), 0.0); val col = minOf(maxOf(i.num("pd"), 0.0), inv)
        InvoiceNet(code, i, inv, col, if (cash) col else inv, r2(eq.sumOf { it.second ?: 0.0 }), r2(eq.sumOf { (x, e) -> if (x.num("amt") != 0.0) (e ?: 0.0) * costLeft(x) / x.num("amt") else 0.0 }), eq.any { it.second == null })
    }.filter { (from == null || it.invoice.str("date").let { d -> d.isNotEmpty() && d >= from }) && (q.isEmpty() || q in norm("${it.code} ${it.invoice.str("rcv")}")) }.sortedByDescending { it.code }
}
