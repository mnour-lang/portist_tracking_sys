package com.portist.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * إشعارات التسليم كما في الموقع (src/js/e2-delivery-notices.js): إشعار مستقل لكل حمولة يُرسل لموظف التسليم النهائي ليتواصل مع المستلم ويسلّمه.
 * الحالة المالية النهائية يحسبها الخادم ويرسلها جاهزة، لأن موظف التسليم لا يقرأ الفواتير. تظهر دائماً، والمبالغ فقط إن اختار إظهارها من أصدر الإشعار.
 */

/** أين وصل الإشعار. todo: ما المطلوب ممن أُرسل إليه */
enum class NoticeStep(val key: String, val label: String, val todo: String = label) {
    NEW("new", "لم يُفتح بعد", "جديد"), SEEN("seen", "اطّلع عليه الموظف", "بانتظار التواصل مع المستلم"), CALLED("call", "تم التواصل مع المستلم"), PART("part", "تسليم جزئي"), DONE("done", "سُلّمت"), VOID("void", "أُلغي");
    val ended get() = this == DONE || this == VOID
    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } ?: NEW }
}

/** الحالة المالية النهائية لمستحقات الحمولة */
enum class Settled(val key: String, val label: String) {
    PAID("paid", "مدفوعة بالكامل"), PART("part", "باقي جزء لم يُدفع"), UNPAID("unpaid", "غير مدفوعة"), NONE("none", "لم تصدر فاتورة بعد");
    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } ?: NONE }
}
/** goods: ثمن البضاعة المسجَّل في المستودع، وغيره فواتير الحمولة. المبالغ null إن لم يُسمح بإظهارها */
class DueLine(val goods: Boolean, val state: Settled, val cur: String, val total: Double?, val paid: Double, val left: Double) { val label get() = if (goods) "ثمن البضاعة" else "فواتير الحمولة" }
/** at: لحظة حسابها على الخادم */
class FinalDue(val state: Settled, val lines: List<DueLine>, val at: Long) {
    /** هل أرسل الخادم المبالغ؟ */
    val amounts = lines.any { it.total != null }
    val left: Map<String, Double> = LinkedHashMap<String, Double>().apply { lines.forEach { x -> if (x.left > .004) merge(x.cur, x.left) { a, b -> r2(a + b) } } }
    /** المتبقي نصاً، أو فارغ إن لم يبقَ شيء أو لم يُسمح بإظهار المبالغ */
    fun leftText() = left.entries.joinToString(" + ") { money(it.value, it.key) }
    companion object { fun of(d: Doc) = FinalDue(Settled.of(d.str("k")), d.docs("it").map { x -> DueLine(x.str("k") == "goods", Settled.of(x.str("st")), x.str("cur"), if ("t" in x) x.num("t") else null, x.num("pd"), x.num("rem")) }, d.long("at")) }
}

/** إشعار كما يرسله الخادم الآن: بيانات الحمولة والشحنة منهما وقت القراءة، لا وقت الإصدار */
class DeliveryNotice(val d: Doc) {
    val no = d.str("no"); val ship = d.str("ship"); val cid = d.str("cid"); val at = d.long("ts"); val note = d.str("note"); val by = d.str("by"); val byName = d.str("byn")
    /** أُرسل إلى صاحب هذا الحساب */
    val mine = d.bool("mine"); val reach = NoticeStep.of(d.str("k"))
    val toId = d.obj("to").str("id"); val toName = d.obj("to").str("n"); val toPhone = d.obj("to").str("p")
    /** null بعد حذف الحمولة من الشحنة */
    val cargo = d["c"] as? Doc; val head = d["h"] as? Doc
    val due = (d["due"] as? Doc)?.let(FinalDue::of)
    val open get() = !reach.ended
    /** المستلم، وإلا فالعميل صاحب الحمولة */
    val who get() = cargo?.let { it.str("rcN").ifBlank { it.str("cust") } }.orEmpty()
    val phone get() = cargo?.str("rcP").orEmpty().trim()
    val address get() = cargo?.let { listOf(it.str("rcC"), it.str("rcA")).map(String::trim).filter { x -> x.isNotEmpty() }.joinToString(" — ") }.orEmpty()
    /** من تاريخ آخر إصدار له: لم يفتحه الموظف بعد */
    val fresh get() = open && d.long("seen") == 0L
    /** للموظف: ما المطلوب منه، ولغيره: أين وصل الإشعار */
    val status get() = if (mine) reach.todo else reach.label
    /** المتبقي من الطرود، ومعه العدد كله إن سُلّم بعضها */
    fun packs(): String { val c = cargo ?: return ""; return wh(c.num("left"), 0) + if (c.num("got") > 0) " / " + wh(c.num("pk"), 0) else "" }
    /** سبب انتهائه دون تسليم */
    fun why(t: Say = { it }): String { val v = d.obj("void"); return when (v.str("k")) { "repl" -> "${t("حلّ محله الإشعار")} ${v.str("no")}"; "gone" -> t("حُذفت الحمولة من الشحنة"); else -> v.str("why") } }
}
/** موظف يملك صلاحية التسليم، أو شخص بلا حساب (id فارغ). phone: آخر رقم واتساب أُرسل إليه */
data class Agent(val id: String, val name: String, val phone: String)
/** ما تحتاجه نافذة الإصدار. bal: يملك من يصدره الاطلاع على المبالغ. open: الإشعار المفتوح لكل حمولة ومن أُرسل إليه */
class NoticeSetup(val staff: List<Agent>, val others: List<Agent>, val bal: Boolean, val due: Map<String, FinalDue>, val open: Map<String, Pair<String, Agent>>)

// ---------- الخادم ----------
private fun agent(d: Doc) = Agent(d.str("id"), d.str("name").ifEmpty { d.str("n") }, d.str("p"))
/** إشعاراتي، وكل الإشعارات لمن يدير الشحنات أو يطلع على الأرصدة: المفتوحة، وما انتهى خلال 60 يوماً */
suspend fun Portist.notices(): List<DeliveryNotice> = api.call("dlvlist").docs("items").map(::DeliveryNotice)
/** إشعار واحد مهما مضى عليه، أو null إن لم يعد موجوداً أو لم يكن مرسلاً إلى صاحب الحساب */
suspend fun Portist.notice(no: String): DeliveryNotice? = api.call("dlvlist", "no" to no).docs("items").firstOrNull()?.let(::DeliveryNotice)
suspend fun Portist.noticeSetup(ship: String): NoticeSetup { val j = api.call("dlvprep", "ship" to ship); val c = j.docs("cons")
    return NoticeSetup(j.docs("staff").map(::agent), j.docs("out").map(::agent), j.bool("bal"), c.associate { it.str("id") to FinalDue.of(it.obj("due")) }, c.filter { it["open"] is Doc }.associate { it.str("id") to it.obj("open").let { o -> o.str("no") to agent(o.obj("to")) } }) }
/** إشعار لكل حمولة برقمه. إعادة الإصدار للموظف نفسه تحدّث إشعاره، ولغيره تلغي السابق */
suspend fun Portist.issueNotices(ship: String, cargo: List<String>, to: Agent, amounts: Boolean, note: String): List<DeliveryNotice> {
    val l = api.call("dlvsend", "ship" to ship, "cids" to cargo, "to" to if (to.id.isEmpty()) doc("n" to to.name.trim(), "p" to to.phone.trim()) else doc("id" to to.id, "p" to to.phone.trim()), "fin" to amounts, "note" to note.trim()).docs("items").map(::DeliveryNotice)
    log("إصدار إشعار تسليم", l.joinToString(" ") { it.no } + " · $ship · ${l.firstOrNull()?.toName.orEmpty()}"); return l
}
suspend fun Portist.openedNotices(nos: List<String>) { api.call("dlvseen", "nos" to nos) }
suspend fun Portist.contacted(no: String, note: String): DeliveryNotice = DeliveryNotice(api.call("dlvcall", "no" to no, "note" to note.trim()).obj("d")).also { log("تواصل مع مستلم", no + tail(note)) }
suspend fun Portist.cancelNotice(no: String, why: String): DeliveryNotice = DeliveryNotice(api.call("dlvvoid", "no" to no, "why" to why.trim()).obj("d")).also { log("إلغاء إشعار تسليم", no + tail(why)) }
private fun tail(s: String) = if (s.isBlank()) "" else " · ${s.trim()}"

/** حمولة يصدر لها إشعار: لها طرود لم تُسلَّم كلها */
fun noticeable(c: Doc) = c.num("pk") > 0 && !fullyDelivered(c)

// ---------- ما استجد ----------
/** خبر واحد يظهر على الجوال */
class News(val no: String, val title: String, val text: String)
/** الإشعارات كما يعرفها هذا الجوال: ما أُرسل إلى صاحبه، وما أصدره لموظف له حساب فيتابعه */
fun List<DeliveryNotice>.known(me: User): Map<String, String> = filter { it.mine || follows(it, me) }.associate { it.no to state(it) }
private fun follows(n: DeliveryNotice, me: User) = !n.mine && n.by == me.id && n.toId.isNotEmpty()
private fun state(n: DeliveryNotice) = if (n.mine) if (n.open) "in${n.at}" else n.reach.key else n.reach.key + if (n.reach == NoticeStep.PART) n.packs() else ""
/** ما تغيّر عن old. لا شيء معروف بعد (null): يُخبَر بما لم يفتحه فقط */
fun List<DeliveryNotice>.news(old: Map<String, String>?, me: User): List<News> = mapNotNull { n -> val was = old?.get(n.no); val now = state(n); val c = n.cargo
    fun tell(title: String, vararg text: String?) = News(n.no, "$title ${ltr(n.no)}", text.filterNot { it.isNullOrBlank() }.joinToString("، "))
    val who = own(n.who); val city = c?.str("rcC").orEmpty().let { if (it.isEmpty()) "" else own(it) }
    when {
        was == now -> null
        n.mine -> if (n.fresh) tell("إشعار تسليم", who, city, packsText(c?.num("left") ?: 0.0)) else if (n.reach == NoticeStep.VOID && was != null) tell("أُلغي إشعار التسليم", who, n.why().let { if (n.d.obj("void").str("k").isEmpty()) own(it) else it }) else null
        old == null || !follows(n, me) -> null
        n.reach == NoticeStep.CALLED -> n.d.obj("call").let { x -> if (x.str("by") == me.name) null else tell("تم التواصل مع المستلم", who, x.str("note").let { if (it.isEmpty()) "" else own(it) }) }
        n.reach == NoticeStep.PART -> tell("تسليم جزئي", who, ofPacks(c!!.num("got"), c.num("pk")))
        n.reach == NoticeStep.DONE -> tell("سُلّمت الحمولة", who, n.toName.let { if (it.isEmpty()) "" else "سلّمها ${own(it)}" })
        else -> null
    }
}

// ---------- النصوص ----------
private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", java.util.Locale.US)
fun noticeTime(ts: Long): String = if (ts <= 0) "" else Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).format(STAMP)
private fun stageWord(k: String) = if (k == "fs") "تخليص الذمم المالية" else Stage.of(k).label

/** رسالة واتساب للموظف بلغة الواجهة */
fun noticeMessage(n: DeliveryNotice, t: Say = { it }): String {
    val c = n.cargo ?: EMPTY; val h = n.head ?: EMPTY; val all = ArrayList<ArrayList<String>>()
    fun part(vararg first: String) { all += arrayListOf(*first) }; fun add(k: String, v: String) { if (v.isNotBlank()) all.last() += "${t(k)}: ${v.trim()}" }
    part("${t("إشعار تسليم")} ${n.no}"); add("موجَّه إلى", n.toName)
    part(); add("المستلم", c.str("rcN")); add("الهاتف", c.str("rcP")); add("العنوان", n.address)
    part(); add("العميل", c.str("cust")); add("البضاعة", c.str("goods")); add("الطرود للتسليم", n.packs()); add("الحجم", c.str("cbm").let { if (it.isEmpty()) "" else "$it ${t("م³")}" }); add("الوزن", c.str("kg").let { if (it.isEmpty()) "" else "$it ${t("كغ")}" }); add("كود الحمولة", c.str("wcode")); add("ملاحظات الحمولة", c.str("nt"))
    part(); add("الشحنة", "${h.str("code")} (${t(stageWord(h.str("st")))})"); add("الحاوية", h.str("cont")); add("البوليصة", h.str("bl"))
    n.due?.let { d -> part(); add("الحالة المالية النهائية", t(d.state.label)); if (d.amounts) add("المتبقي للتحصيل", d.leftText()) else if (d.lines.size > 1) d.lines.forEach { add(it.label, t(it.state.label)) } }
    if (n.note.isNotEmpty()) { part(); add("ملاحظة", n.note) }
    part(t("تواصل مع المستلم لتحديد الموعد، ثم سجّل التسليم في النظام بعد إتمامه") + "."); return all.filter { it.isNotEmpty() }.joinToString("\n\n") { it.joinToString("\n") }
}
/** رسالة واتساب للمستلم بلغة المستندات، بلا أي بيانات مالية. me: اسم الموظف */
fun noticeHello(n: DeliveryNotice, me: String, lang: String): String {
    val g = Lang(lang); val c = n.cargo ?: EMPTY; val a = n.address; val who = c.str("rcN"); val what = listOf(c.str("goods"), "${wh(c.num("left"), 0)} ${if (g.rtl) "طرد" else Tongue.of(g.key).tr("طرد")}").filter { it.isNotEmpty() }.joinToString(if (g.rtl) "، " else ", ")
    fun line(s: String) = if (a.isEmpty()) "" else "\n$s: $a."
    return g.w("السلام عليكم $who،\nمعكم $me من Portist Lojistik. لديكم بضاعة جاهزة للتسليم: $what.${line("العنوان المسجّل لدينا")}\nنرجو تأكيد العنوان والوقت المناسب للتسليم.",
        "Hello $who,\nthis is $me from Portist Lojistik. Your goods are ready for delivery: $what.${line("The address we have")}\nPlease confirm the address and a suitable time for the delivery.",
        "Merhaba $who,\nben Portist Lojistik'ten $me. Teslime hazır yükünüz var: $what.${line("Kayıtlı adres")}\nLütfen adresi ve size uygun teslim saatini onaylayın.")
}

/** ورقة الإشعار للطباعة أو الإرسال */
fun noticePaper(n: DeliveryNotice, g: Lang): Paper {
    val b = ArrayList<Block>(); val c = n.cargo; val h = n.head; val r: Say = if (g.rtl) { s -> s } else Tongue.of(g.key)::tr; fun x(s: String) = Tx(r(s))
    val title = r("إشعار تسليم"); val time = ltr(noticeTime(n.at))
    fun paper(foot: String) = Paper("DELIVERY NOTICE", Tx(title), g, b, foot, "$title ${n.no}" + (if (n.who.isEmpty()) "" else " - ${n.who}"), if (c == null) "$title ${ltr(n.no)}" else noticeMessage(n, r), mark = if (n.reach == NoticeStep.VOID) Mark(g.l("ملغى", "VOID", "İPTAL"), MarkTone.RED) else null)
    b += Facts(listOf(Fact(x("رقم الإشعار"), side(n.no)), Fact(x("رقم الشحنة"), side(n.ship)), Fact(x("تاريخ الإصدار"), time), Fact(x("موجَّه إلى"), orDash(n.toName)), Fact(x("هاتف موظف التسليم"), side(n.toPhone)), Fact(x("أصدره"), orDash(n.byName))))
    if (n.reach.ended) { val dl = n.d.obj("dl"); val w = if (n.reach == NoticeStep.VOID) n.why(r) else listOf(dl.str("no"), dl.str("date")).filter { it.isNotEmpty() }.joinToString(" · ") { ltr(it) }
        b += Strip(listOf(r("حالة الإشعار") to r(n.reach.label) + if (w.isEmpty()) "" else " ($w)"), if (n.reach == NoticeStep.DONE) MarkTone.GREEN else MarkTone.RED) }
    if (c == null || h == null) return paper(r("وثيقة داخلية لموظف التسليم") + ".")
    b += Person(r("المستلم"), orDash(c.str("rcN")), listOf(Line0(if (n.phone.isEmpty()) r("الهاتف غير مسجَّل") else ltr(n.phone), n.phone.isEmpty()), Line0(n.address.ifEmpty { r("العنوان غير مسجَّل") }, n.address.isEmpty())))
    fun amount(k: String, unit: String) = c.str(k).let { if (it.isEmpty()) "—" else "$it ${r(unit)}" }
    b += Cards(listOf(Card(x("الطرود للتسليم"), ltr(n.packs())), Card(x("الحجم"), amount("cbm", "م³")), Card(x("الوزن"), amount("kg", "كغ"))))
    b += Heading(x("البضاعة والشحنة")); val ar = h.str("ar")
    b += Facts(listOfNotNull(Fact(x("العميل"), orDash(c.str("cust"))), Fact(x("البضاعة"), orDash(c.str("goods"))), Fact(x("كود الحمولة"), side(c.str("wcode"))), Fact(x("حالة الشحنة"), r(stageWord(h.str("st")))), Fact(if (ar.isEmpty()) x("الوصول المتوقع") else x("تاريخ الوصول"), side(ar.ifEmpty { h.str("eta") })), Fact(x("طريقة الشحن"), MODES.firstOrNull { it.first == h.str("mode") }?.let { r(it.second) } ?: "—"),
        Fact(x("المسار"), routeText(h, g)), Fact(x("الحاوية"), side(h.str("cont"))), Fact(x("البوليصة"), side(h.str("bl"))), if (c.str("nt").isEmpty()) null else Fact(x("ملاحظات الحمولة"), c.str("nt"), 3)))
    n.due?.let { d -> val left = d.leftText()
        b += Heading(x("الحالة المالية النهائية")); b += Verdict(r(d.state.label), if (d.state == Settled.NONE) r("راجع الإدارة قبل التسليم") else if (left.isEmpty()) "" else "${r("المتبقي للتحصيل")}: $left", when (d.state) { Settled.PAID -> MarkTone.GREEN; Settled.UNPAID -> MarkTone.RED; else -> MarkTone.AMBER })
        if (d.lines.isNotEmpty() && (d.amounts || d.lines.size > 1)) b += Table(listOf(x("البند")) + (if (d.amounts) listOf(x("الإجمالي"), x("المدفوع"), x("المتبقي")) else emptyList()) + x("الحالة"),
            d.lines.map { x -> Row(listOf(Cell(r(x.label))) + (if (d.amounts) listOf(Cell(money(x.total ?: 0.0, x.cur)), Cell(money(x.paid, x.cur)), Cell(money(x.left, x.cur), bold = true)) else emptyList()) + Cell(r(x.state.label))) }, if (d.amounts) listOf(1.5f, 1f, 1f, 1f, 1.3f) else listOf(1f, 1f)) }
    if (n.note.isNotEmpty()) b += Notes(x("ملاحظة لموظف التسليم"), n.note)
    return paper((n.due?.let { "${r("الحالة المالية كما في النظام بتاريخ")} ${ltr(noticeTime(it.at))}.\n" } ?: "") + r("تواصل مع المستلم لتحديد الموعد، ثم سجّل التسليم في النظام بعد إتمامه") + ".")
}
