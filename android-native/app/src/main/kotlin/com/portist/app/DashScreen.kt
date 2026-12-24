package com.portist.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private fun YearMonth.label(style: TextStyle = TextStyle.SHORT) = month.getDisplayName(style, Ui.locale)
/** سلسلتان: المفوتر والمحصَّل. لونان يفرّق بينهما المصابون بعمى الألوان في الوضعين الفاتح والداكن */
@Composable private fun series() = if (isSystemInDarkTheme()) Color(0xFF2FA394) to Color(0xFF9A83DC) else Color(0xFF009082) to Color(0xFF7C6BC9)

@Composable fun DashScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var span by rememberSaveable { mutableStateOf(Span.MONTH) }; var pick by rememberSaveable { mutableStateOf("") }; var ready by remember { mutableStateOf(false) }; var full by remember { mutableStateOf<Map<String, Doc>>(emptyMap()) }; var whole by remember { mutableStateOf(true) }; var x by remember { mutableStateOf<Dash?>(null) }
    val money = u.can("inv", "bal"); val costs = u.can("cost"); val seesRc = u.can("rc", "cust", "audit")  // من لا يطلع على الوصولات لا يعيدها له الخادم
    LaunchedEffect(d.syncedAt, d.receipts) { val (all, ok) = model.fullReceipts(); full = all; whole = ok; ready = true }
    val curs = remember(d.invoices, full, d.ships) { currenciesUsed(d.invoices.values, full.values, d.ships.values) }; val cur = pick.takeIf { it in curs } ?: curs.firstOrNull() ?: "$"
    LaunchedEffect(d.invoices, d.ships, d.customers, d.policy, full, ready, cur, span) { if (ready) x = withContext(Dispatchers.Default) { dashboard(d.invoices.values, full.values, d.ships.values, d.customers, d.policy, cur, span, LocalDate.now(), costs) } }
    Page("لوحة المؤشرات", { nav.popBackStack() }, busy = false) { p -> Refresh(model, d) { Column(Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 24.dp), Arrangement.spacedBy(10.dp)) {
        SyncNote(model, d); Chips(Span.entries.map { Triple(it, it.label, null) }, span) { span = it }
        if (curs.size > 1) Chips(curs.map { Triple(it, it, null) }, cur) { pick = it }
        val s = x; if (s == null) { Column(Modifier.fillMaxWidth().padding(top = 64.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { CircularProgressIndicator(); Muted("جارٍ حساب المؤشرات…") }; return@Column }
        if (d.invoices.isEmpty() && full.isEmpty() && d.ships.isEmpty()) { Empty("لا بيانات بعد", "تظهر المؤشرات بعد أول فاتورة أو شحنة"); return@Column }

        if (!whole && !d.offline) Notice("", listOf("لم تكتمل الوصولات، فقد تنقص أرقام التحصيل والأرصدة. اسحب للأسفل للتحديث."))
        // من يرى الفواتير والوصولات معاً: ما فُوتر في الفترة، وما قُبض منه على الشريط تحته
        val lead = money && seesRc; if (lead) change(s.billed, s.billedBefore).let { ch -> DeepSum("إيرادات الفترة", brief(s.billed, cur), note = ch?.first?.takeIf { _ -> ch.second > 0 } ?: if (ch == null) "فواتير صادرة" else "", bad = ch?.first?.takeIf { _ -> ch.second < 0 }.orEmpty(), part = if (s.billed > 0) s.collected / s.billed else null,
            facts = listOf("المحصَّل في الفترة" to brief(s.collected, cur), "نسبة التحصيل" to if (s.billed > 0) pct(s.collected / s.billed * 100) else "")) }
        val cards = buildList<@Composable (Modifier) -> Unit> {
            if (money && !lead) add { Kpi("إيرادات الفترة", s.billed, cur, it, change(s.billed, s.billedBefore) ?: "فواتير صادرة" to 0) }
            if (seesRc && !lead) add { Kpi("المحصَّل في الفترة", s.collected, cur, it, if (money && s.billed > 0) "نسبة التحصيل ${pct(s.collected / s.billed * 100)}" to 0 else change(s.collected, s.collectedBefore) ?: "وصولات مستلمة" to 0) }
            if (money) add { Kpi("المتبقي للتحصيل", s.due, cur, it, if (s.lateCount > 0) "متأخر ${money(s.late, cur)}" to -1 else if (s.credit > 0) "أرصدة دائنة ${money(s.credit, cur)}" to 0 else "لا متأخرات" to 0) { nav.go("customers") } }
            if (costs) add { Kpi("صافي ربح الشحنات", s.net, cur, it, (listOfNotNull(s.margin?.let { m -> "الهامش ${pct(m)}" }, counted(s.profits.size, "شحنة واحدة", "شحنتان", "شحنات", "شحنة").takeIf { s.profits.isNotEmpty() }).joinToString("، ").ifEmpty { "لا شحنات في الفترة" }) to 0, bad = s.net < 0) }
            if (costs) add { Kpi("التزامات للموردين", s.suppliers, cur, it, "المتبقي من تكاليف الشحنات" to 0) }
            if (u.can("ship", "deliver")) add { Kpi("الشحنات النشطة", s.active.toDouble(), null, it, if (s.delayed > 0) "${s.delayed} متأخرة عن موعدها" to -1 else "${s.stages[Stage.TRANSIT] ?: 0} في الطريق" to 0) }
        }
        cards.chunked(2).forEach { row -> Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) { row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }; if (row.size == 1) Spacer(Modifier.weight(1f)) } }

        if (money || seesRc) Trend(s, cur, money, seesRc)
        if (money && s.ages.any { it > 0 }) Board("أعمار الديون", "المتبقي على كل فاتورة حسب تاريخ استحقاقها، أو تاريخها إن لم يُحدد") { val top = s.ages.max(); s.ages.forEachIndexed { i, v -> Bar(AGES[i], if (v > 0) money(v, cur) else "—", v / top, bad = i >= 3 && v > 0) } }
        if (money || u.can("cust")) Board("أعلى الذمم المستحقة", if (seesRc) "" else "قبل خصم الدفعات غير الموزعة، لأن حسابك لا يطلع على الوصولات") { if (s.debtors.isEmpty()) Muted("لا ذمم مستحقة"); s.debtors.forEach { x -> Bar(x.customer.str("name"), money(x.due, cur), x.due / s.debtors[0].due, sub = if (x.late > 0) counted(x.late, "فاتورة واحدة متأخرة", "فاتورتان متأخرتان", "فواتير متأخرة", "فاتورة متأخرة") else "") { nav.go("customer", x.customer.str("id")) } } }
        if (money) Board("أفضل العملاء بالإيراد", span.label) { if (s.top.isEmpty()) Muted("لا إيرادات في هذه الفترة"); s.top.forEach { x -> Bar(x.name, money(x.value, cur), x.value / s.top[0].value, onClick = if (x.id.isEmpty()) null else ({ nav.go("customer", x.id) })) } }
        if (costs) Board("ربحية الشحنات", span.label) { val l = if (s.profits.size > 5) s.profits.take(3) + s.profits.takeLast(2) else s.profits; val top = l.maxOfOrNull { Math.abs(it.net) } ?: 0.0
            if (l.isEmpty()) Muted("لا شحنات فيها إيرادات أو تكاليف في هذه الفترة"); l.forEach { x -> Bar(ltr(x.code), money(x.net, cur), if (top > 0) Math.abs(x.net) / top else 0.0, bad = x.net < 0, sub = x.margin?.let { "الهامش ${pct(it)}" }.orEmpty()) { nav.go("shipfin", x.code) } }
            if (s.profits.size > 5) Muted("أعلى 3 شحنات ربحاً وأدنى شحنتين من ${s.profits.size}") }
        if (u.can("ship", "deliver") && d.ships.isNotEmpty()) Board("مسار الشحنات", counted(s.shipments, "شحنة واحدة", "شحنتان", "شحنات", "شحنة")) { val l = Stage.entries.map { it to (s.stages[it] ?: 0) }; val top = l.maxOf { it.second }.coerceAtLeast(1); l.forEach { (k, n) -> Bar(k.label, "$n", n / top.toDouble()) } }
    } } }
}
private fun pct(v: Double) = ltr("${plain(Math.round(v * 10) / 10.0)}%")
private fun change(now: Double, before: Double?): Pair<String, Int>? = if (before == null || before <= 0) null else Math.round((now - before) / before * 100).let { "${if (it >= 0) "▲" else "▼"} ${ltr("${Math.abs(it)}%")} عن الفترة السابقة" to if (it >= 0) 1 else -1 }

/** note: السطر الصغير ودلالته (1 جيد، -1 يحتاج انتباهاً) */
@Composable private fun Kpi(label: String, value: Double, cur: String?, m: Modifier, note: Pair<String, Int>, bad: Boolean = false, onClick: (() -> Unit)? = null) = Panel(m, onClick, 14) {
    Muted(label); val c = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface; val style = MaterialTheme.typography.headlineSmall
    Figure(if (cur == null) "${value.toInt()}" else brief(value, cur), style, c)
    Text(note.first, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = when (note.second) { 1 -> LocalSignals.current.done; -1 -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant })
}
/** المبلغ كاملاً ما دام يتسع له نصف الشاشة: دون كسور من المليون، ومختصراً من 100 مليون */
private fun brief(v: Double, cur: String) = Math.abs(v).let { if (it < 1e6) money(v, cur) else ltr((if (it < 1e8) qty(Math.round(v).toDouble()) else qty(Math.round(v / 1e4) / 100.0) + "M") + " $cur") }

@Composable private fun Board(title: String, hint: String, content: @Composable ColumnScope.() -> Unit) = Panel { Title(title); if (hint.isNotEmpty()) Muted(hint); Spacer(Modifier.height(8.dp)); content() }
@Composable private fun Bar(name: String, value: String, part: Double, bad: Boolean = false, sub: String = "", onClick: (() -> Unit)? = null) {
    val c = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column((if (onClick != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(12.dp)); Text(value, style = MaterialTheme.typography.titleSmall, color = if (bad) c else MaterialTheme.colorScheme.onSurface) }
        if (sub.isNotEmpty()) Muted(sub)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) { if (part > 0) Box(Modifier.fillMaxWidth(part.coerceIn(.01, 1.0).toFloat()).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(c)) }
    }
}

/** أعمدة آخر ستة أشهر. لمس شهر يعرض رقميه، والأقدم على اليسار كما في الموقع */
@Composable private fun Trend(s: Dash, cur: String, billed: Boolean, got: Boolean) {
    var at by rememberSaveable { mutableIntStateOf(5) }; val (a, b) = series(); val ink = MaterialTheme.colorScheme.onSurfaceVariant; val strong = MaterialTheme.colorScheme.onSurface; val line = LocalSignals.current.line; val wash = MaterialTheme.colorScheme.surfaceVariant
    val tm = rememberTextMeasurer(); val small = MaterialTheme.typography.labelSmall; val m = s.months[at]
    val peak = s.months.maxOf { maxOf(if (billed) it.billed else 0.0, if (got) it.collected else 0.0) }.coerceAtLeast(1.0); val mag = Math.pow(10.0, Math.floor(Math.log10(peak / 4))); val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it * 4 >= peak - 1e-9 }
    fun tick(v: Double) = if (step * 4 >= 1e6) qty(v / 1e6) + "M" else if (step * 4 >= 1e4) qty(v / 1e3) + "K" else qty(v)
    Panel {
        Text(if (billed && got) "الإيرادات والتحصيل" else if (billed) "إيرادات الفواتير" else "التحصيل", style = MaterialTheme.typography.titleMedium); Muted("آخر 6 أشهر. المس شهراً لعرض أرقامه")
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp)) { Text("${m.month.label(TextStyle.FULL)} ${ltr("${m.month.year}")}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Column(Modifier.weight(2f), Arrangement.spacedBy(2.dp)) { if (billed) Key(a, "إيرادات الفواتير", money(m.billed, cur)); if (got) Key(b, "المحصَّل بالوصولات", money(m.collected, cur)) } }
        val say = s.months.joinToString("، ") { "${it.month.label(TextStyle.FULL)}: " + listOfNotNull("إيرادات ${money(it.billed, cur)}".takeIf { billed }, "محصَّل ${money(it.collected, cur)}".takeIf { got }).joinToString(" و") }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(Modifier.fillMaxWidth().height(196.dp).padding(top = 12.dp).semanticsLabel(say).pointerInput(Unit) { detectTapGestures { o -> val l = 44.dp.toPx(); at = ((o.x - l) / ((size.width - l) / 6)).toInt().coerceIn(0, 5) } }) {
                val l = 44.dp.toPx(); val foot = 26.dp.toPx(); val top = 8.dp.toPx(); val h = size.height - foot - top; val slot = (size.width - l) / 6; val w = minOf(18.dp.toPx(), slot / 2 - 5.dp.toPx()); val gap = 2.dp.toPx(); fun y(v: Double) = top + h * (1 - (v / (step * 4)).toFloat())
                drawRoundRect(wash, Offset(l + slot * at + 2.dp.toPx(), 0f), Size(slot - 4.dp.toPx(), size.height), CornerRadius(8.dp.toPx()), alpha = .6f)
                for (i in 0..4) { val v = step * i; val yy = y(v); drawLine(line, Offset(l, yy), Offset(size.width, yy), 1.dp.toPx()); val t = tm.measure(tick(v), small.copy(color = ink)); drawText(t, topLeft = Offset(l - 6.dp.toPx() - t.size.width, yy - t.size.height / 2f)) }
                s.months.forEachIndexed { i, q -> val mid = l + slot * i + slot / 2
                    fun col(x: Float, v: Double, c: Color) { if (v <= 0) return; val r = CornerRadius(minOf(4.dp.toPx(), y(0.0) - y(v))); drawPath(Path().apply { addRoundRect(RoundRect(x, y(v), x + w, y(0.0), r, r, CornerRadius.Zero, CornerRadius.Zero)) }, c) }
                    if (billed) col(if (got) mid - w - gap / 2 else mid - w / 2, q.billed, a); if (got) col(if (billed) mid + gap / 2 else mid - w / 2, q.collected, b)
                    val t = tm.measure(q.month.label(), small.copy(color = if (i == at) strong else ink), maxLines = 1); drawText(t, topLeft = Offset(mid - t.size.width / 2f, size.height - foot + 5.dp.toPx())) }
            }
        }
    }
}
@Composable private fun Key(c: Color, label: String, value: String) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).background(c, RoundedCornerShape(3.dp))); Spacer(Modifier.width(8.dp)); Muted(label, Modifier.weight(1f)); Text(value, style = MaterialTheme.typography.titleSmall) }
