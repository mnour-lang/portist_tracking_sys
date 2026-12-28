package com.portist.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.portist.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

val DocSaver = Saver<Doc, String>({ it.toString() }, { Json.parseToJsonElement(it).jsonObject })
fun today(): String = LocalDate.now().toString()
fun clock(ts: Long): String = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).let { ltr(if (it.toLocalDate() == LocalDate.now()) it.format(DateTimeFormatter.ofPattern("HH:mm")) else it.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))) }
fun route(sh: Doc): String { val f = sh.str("from").trim(); val t = sh.str("to").trim(); return if (f.isEmpty() && t.isEmpty()) "لم يُحدد المسار" else "${f.ifEmpty { "؟" }} ← ${t.ifEmpty { "؟" }}" }
fun dueText(m: Map<String, Double>) = m.entries.joinToString(" + ") { money(it.value, it.key) }

/** رسائل التطبيق القصيرة: تظهر في الصفحة المفتوحة فوق أزرارها السفلية، ولمسها يخفيها */
val LocalMessages = staticCompositionLocalOf { SnackbarHostState() }
@Composable fun Messages(modifier: Modifier = Modifier) = SnackbarHost(LocalMessages.current, modifier) { s -> Snackbar(s, Modifier.clickable(onClickLabel = tr("إخفاء الرسالة")) { s.dismiss() }, shape = MaterialTheme.shapes.medium) }
/** ما في لوحة سفلية، وتحته الرسائل فوق لوحة المفاتيح: الصفحة وراء اللوحة، فرسالة تظهر هناك وحدها لا يراها من ضغط «حفظ» هنا */
@Composable fun Tray(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.imePadding()) { content(); Box(Modifier.animateContentSize()) { Messages() } }

/** صفحة قسم (بلا back) شريطها MainBar باختصاراته، وما تحتها شريطه سهم الرجوع وأزرار السجل. sub: سطر صغير تحت العنوان، below: ما يلتصق بالشريط */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable fun Page(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, bottom: @Composable () -> Unit = {}, busy: Boolean = false, loading: Boolean = false, sub: String = "", below: (@Composable () -> Unit)? = null, chain: Chain = rememberChain(), content: @Composable (PaddingValues) -> Unit) {
    // busy: حفظ جارٍ فلا رجوع قبل أن ينتهي. loading: جلب فقط
    if (busy) BackHandler {}
    val typing = WindowInsets.isImeVisible; val paper = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        topBar = {
            Column(Modifier.background(paper)) {
                if (back == null) MainBar(title, sub, actions)
                else TopAppBar(title = { Column { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (sub.isNotEmpty()) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) } }, actions = actions,
                    navigationIcon = { IconButton(back, enabled = !busy) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = paper, scrolledContainerColor = paper, actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant))
                below?.invoke()
                Box(Modifier.fillMaxWidth().height(2.dp), Alignment.BottomCenter) { if (busy || loading) LinearProgressIndicator(Modifier.fillMaxSize(), gapSize = 0.dp) else HorizontalDivider(color = LocalSignals.current.line) }
            }
        }, floatingActionButton = { if (!typing) fab() }, bottomBar = bottom, snackbarHost = { Messages() }, contentWindowInsets = WindowInsets.safeDrawing) { p -> Box(Modifier.consumeWindowInsets(p)) { CompositionLocalProvider(LocalChain provides chain) { content(p) } } }
}
/** زر الإضافة العائم */
@Composable fun Fab(text: String, icon: ImageVector = Icons.Outlined.Add, onClick: () -> Unit) = ExtendedFloatingActionButton({ Text(text) }, { Icon(icon, text) }, onClick, shape = MaterialTheme.shapes.large, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, elevation = FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 3.dp))
/** شريط أسفل الصفحة لأزرارها الأساسية */
@Composable fun Dock(content: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Column {
    HorizontalDivider(color = LocalSignals.current.line); Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp), content = content)
} }

/** جلب ما تعرضه الصفحة عند فتحها، ثم كلما تغيّر أحد المفاتيح: لا يمنع الرجوع ولا بقية الأزرار */
@Composable fun loading(model: AppModel, vararg keys: Any?, run: suspend () -> Unit): Boolean {
    var n by remember { mutableIntStateOf(0) }; LaunchedEffect(*keys) { n++; model.act { try { run() } finally { n-- } } }; return n > 0
}

/** نموذج إدخال: الزر ثابت أسفل الشاشة ويبقى ظاهراً فوق لوحة المفاتيح. draft: يسأل قبل ضياع ما كُتب، ويعرض ما لم يكتمل من قبل */
@Composable fun FormPage(title: String, back: () -> Unit, save: String, busy: Boolean, onSave: () -> Unit, enabled: Boolean = true, second: String? = null, onSecond: () -> Unit = {}, summary: (@Composable () -> Unit)? = null, loading: Boolean = false, draft: Draft? = null, chain: Chain = rememberChain(), actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    var leave by remember { mutableStateOf(false) }; val ask = draft?.dirty == true; if (ask && !busy) BackHandler { leave = true }
    val lines = if (second == null) 1 else 2
    Page(title, { if (ask) leave = true else back() }, actions, busy = busy, loading = loading, chain = chain, bottom = { Dock {
        summary?.invoke()
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onSave, Modifier.weight(1f).heightIn(min = 52.dp), enabled = enabled && !busy, shape = MaterialTheme.shapes.medium) { Text(if (busy) "جارٍ الحفظ…" else save, maxLines = lines) }
            if (second != null) OutlinedButton(onSecond, Modifier.weight(1f).heightIn(min = 52.dp), enabled = enabled && !busy, shape = MaterialTheme.shapes.medium) { Text(second, maxLines = lines) }
        }
    } }) { p -> Writing(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp)) { if (draft != null) Unfinished(draft); content() } }
    if (leave && draft != null) Leave(draft, { leave = false }) { leave = false; back() }
}

/** foot: ما يُفتح من أسفل البطاقة */
class Link(val text: String, val open: () -> Unit)
@Composable fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Int = 16, foot: List<Link> = emptyList(), content: @Composable ColumnScope.() -> Unit) {
    val line = LocalSignals.current.line; val shape = MaterialTheme.shapes.large
    val m = modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, line, shape).let { if (onClick != null) it.clickable(onClick = onClick) else it }
    if (foot.isEmpty()) Column(m.padding(pad.dp), content = content)
    else Column(m) {
        Column(Modifier.padding(pad.dp), content = content)
        // رابطان في سطر واحد، وما زاد عنهما فلكل رابط سطر
        if (foot.size > 2) foot.forEach { x -> HorizontalDivider(color = line); More(x.text, onClick = x.open) }
        else { HorizontalDivider(color = line); Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { foot.forEachIndexed { i, x -> if (i > 0) VerticalDivider(color = line); More(x.text, Modifier.weight(1f).fillMaxHeight(), x.open) } } }
    }
}
/** أيقونة في مربع هادئ أول السطر */
@Composable fun Mark(icon: ImageVector, label: String? = null, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small), Alignment.Center) { Icon(icon, label, Modifier.size(22.dp), tint) }
/** رمز قصير في المربع نفسه، كعلامة العملة */
@Composable fun Mark(text: String) = Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small), Alignment.Center) { Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
/** اقتراح يُلمس فيملأ ما تحته */
@Composable fun Hint(text: String, go: () -> Unit) = SuggestionChip(go, { Text(text) }, shape = CircleShape, colors = SuggestionChipDefaults.suggestionChipColors(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.primary), border = SuggestionChipDefaults.suggestionChipBorder(true, edge()))
/** أول حرف من الاسم مكان الصورة */
@Composable fun Face(name: String, size: Dp = 40.dp) = Box(Modifier.size(size).background(MaterialTheme.colorScheme.primaryContainer, CircleShape).clearAndSetSemantics {}, Alignment.Center) { Text(own(name.trim().take(1)), color = MaterialTheme.colorScheme.onPrimaryContainer, style = if (size > 44.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium) }
/** سطر يفتح شيئاً: نصه بلون العلامة وسهم في آخره */
@Composable fun More(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall); Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
}
/** اللوح الداكن: أهم ما في القسم، مرة واحدة في الشاشة */
@Composable fun DeepPanel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Int = 16, content: @Composable ColumnScope.() -> Unit) { val s = LocalSignals.current
    CompositionLocalProvider(LocalContentColor provides s.onDeep) { Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(s.deep).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(pad.dp), content = content) }
}
/** رقم القسم أو السجل في لوحه الداكن: عنوانه، والرقم، وتفصيله. name وtag: صاحب السجل وحالته، part: ما سُدّد من الرقم، bad: ما يحتاج انتباهاً منه */
@Composable fun DeepSum(label: String, value: String, note: String = "", bad: String = "", name: String = "", part: Double? = null, facts: List<Pair<String, String>> = emptyList(), minus: Boolean = false, tag: (@Composable () -> Unit)? = null) = DeepPanel { val s = LocalSignals.current
    if (name.isNotEmpty() || tag != null) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); tag?.invoke() }
    Text(label, color = s.deepSub, style = MaterialTheme.typography.bodySmall); Text(value, color = if (minus) s.late else s.onDeep, style = MaterialTheme.typography.headlineMedium)
    if (bad.isNotEmpty()) Text(bad, color = s.late, style = MaterialTheme.typography.titleSmall); if (note.isNotEmpty()) Text(note, color = s.deepSub, style = MaterialTheme.typography.bodySmall)
    if (part != null) Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).background(s.deepLine, CircleShape)) { if (part > 0) Box(Modifier.fillMaxWidth(part.coerceIn(.02, 1.0).toFloat()).fillMaxHeight().background(s.mark, CircleShape)) }
    Facts(*facts.toTypedArray(), modifier = Modifier.padding(top = 14.dp), deep = true)
}
/** حالة على اللوح الداكن */
@Composable fun DeepTag(text: String, bad: Boolean = false) { val s = LocalSignals.current; Text(text, Modifier.border(1.dp, if (bad) s.late else s.deepSub, RoundedCornerShape(8.dp)).padding(8.dp, 3.dp), color = if (bad) s.late else s.onDeep, style = MaterialTheme.typography.labelSmall, maxLines = 1) }

/** بطاقة سجل في قائمة: صاحبه ومبلغه، ثم رقمه وتاريخه وحالاته */
@Composable fun RecordCard(title: String, amount: String, sub: String, onClick: (() -> Unit)?, color: Color = Color.Unspecified, note: String = "", more: @Composable ColumnScope.() -> Unit = {}, tags: @Composable RowScope.() -> Unit = {}) = Panel(onClick = onClick) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(amount, color = color, style = MaterialTheme.typography.titleMedium) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Muted(sub, Modifier.weight(1f)); tags() }
    if (note.isNotEmpty()) Text(note, Modifier.padding(top = 4.dp), color = LocalSignals.current.wait, style = MaterialTheme.typography.titleSmall); more()
}
/** سجلات متتالية في لوح واحد بينها خطوط رفيعة: عنوان كل سجل وتفصيله، وفي آخر سطره قيمته أو سهم */
class Item(val title: String, val sub: String, val end: String = "", val open: () -> Unit)
@Composable fun Rows(list: List<Item>) = Panel(pad = 0) { list.forEachIndexed { i, x -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSignals.current.line)
    Row(Modifier.fillMaxWidth().clickable(onClick = x.open).heightIn(min = 56.dp).padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(x.title, style = MaterialTheme.typography.titleSmall); if (x.sub.isNotEmpty()) Muted(x.sub) }
        if (x.end.isEmpty()) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline) else Text(x.end, style = MaterialTheme.typography.titleSmall)
    } } }
/** أفعال السجل السريعة: أيقونة كبيرة واسمها تحتها */
@Composable fun Actions(vararg all: Triple<ImageVector, String, () -> Unit>?) { val l = all.filterNotNull(); if (l.isNotEmpty()) BoxWithConstraints { val fit = fitted(l.flatMap { tr(it.second).split(' ') }, MaterialTheme.typography.labelMedium, share(l.size, 18.dp)); Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { l.forEach { (icon, name, go) ->
    Column(Modifier.weight(1f).fillMaxHeight().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, LocalSignals.current.line, MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = go).heightIn(min = 72.dp).padding(4.dp, 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(24.dp), MaterialTheme.colorScheme.primary); Text(name, style = fit, textAlign = TextAlign.Center, maxLines = 3)
    } } } } }

enum class Tone { PLAIN, WAIT, DONE, BAD }
@Composable fun Tag(text: String, tone: Tone = Tone.PLAIN) {
    val s = LocalSignals.current; val c = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) { Tone.PLAIN -> c.surfaceVariant to c.onSurfaceVariant; Tone.WAIT -> s.waitBg to s.wait; Tone.DONE -> s.doneBg to s.done; Tone.BAD -> c.error.copy(alpha = .1f) to c.error }
    Text(text, Modifier.background(bg, RoundedCornerShape(8.dp)).padding(8.dp, 3.dp), color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}
fun tone(s: Stage) = when (s) { Stage.ARRIVED, Stage.CUSTOMS, Stage.SETTLING -> Tone.WAIT; Stage.DELIVERED -> Tone.DONE; else -> Tone.PLAIN }
fun tone(s: QuoteStatus) = when (s) { QuoteStatus.SENT -> Tone.WAIT; QuoteStatus.ACCEPTED -> Tone.DONE; QuoteStatus.REJECTED, QuoteStatus.EXPIRED -> Tone.BAD; QuoteStatus.DRAFT -> Tone.PLAIN }
fun tone(s: InvStatus) = when (s) { InvStatus.SENT, InvStatus.PARTIAL -> Tone.WAIT; InvStatus.PAID -> Tone.DONE; InvStatus.VOID -> Tone.BAD; InvStatus.DRAFT -> Tone.PLAIN }

/** مسار الشحنة: خمس محطات على خط، والحالية حلقة. تحمرّ إن تأخرت الشحنة عن موعدها */
@Composable fun StageRail(sh: Doc, modifier: Modifier = Modifier, deep: Boolean = false) = StageRail(Stage.of(rawStage(sh)), modifier, stageOf(sh).label, isLate(sh, today()), deep)
@Composable fun StageRail(st: Stage, modifier: Modifier = Modifier, label: String = st.label, late: Boolean = false, deep: Boolean = false) { val s = LocalSignals.current; val c = MaterialTheme.colorScheme
    val steps = listOf("ld", "tr", "ar", "cu", "dn"); val at = steps.indexOf(st.key).coerceAtLeast(0); val on = if (deep) s.mark else c.primary; val off = if (deep) s.deepLine else c.surfaceContainerHighest; val here = if (!late) on else if (deep) s.late else c.error
    Row(modifier.fillMaxWidth().height(16.dp).semanticsLabel(tr("المرحلة ${at + 1} من 5: $label")), verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { i, _ ->
            if (i > 0) Box(Modifier.weight(1f).padding(horizontal = 3.dp).height(3.dp).background(if (i <= at) on else off, CircleShape))
            if (i == at && i < 4) Box(Modifier.size(16.dp).border(4.dp, here, CircleShape)) else Box(Modifier.size(9.dp).background(if (i <= at) on else off, CircleShape))
        }
    }
}

@Composable fun Head(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = if (action == null) 28.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (action != null) TextButton(onAction, contentPadding = PaddingValues(12.dp, 8.dp)) { Text(action) }
}
/** عنوان داخل بطاقة */
@Composable fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
@Composable fun Muted(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
/** القيمة القصيرة (مبلغ أو تاريخ أو رقم) لا تنكسر بين سطرين، فيلتف اسمها إن طال. والطويلة تأخذ ما بقي من السطر. وبين كل سطرين خط رفيع */
@Composable fun Line(label: String, value: String) { if (value.isNotBlank()) { val short = tr(value).length <= 18; val line = LocalSignals.current.line; var y by remember { mutableFloatStateOf(0f) }
    Row(Modifier.fillMaxWidth().onPlaced { y = it.positionInParent().y }.drawBehind { if (y > .5f) drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(vertical = 7.dp), Arrangement.spacedBy(16.dp)) { Muted(label, if (short) Modifier.weight(1f) else Modifier); Text(value, if (short) Modifier else Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
} }
/** بيانات السجل في عمودين: الاسم صغيراً فوق قيمته. القيمة الطويلة تأخذ السطر كله، والفارغة لا تظهر */
@Composable fun Facts(vararg all: Pair<String, String>, modifier: Modifier = Modifier, deep: Boolean = false) { val c = if (deep) LocalSignals.current.deepSub else MaterialTheme.colorScheme.onSurfaceVariant
    val rows = mutableListOf<List<Pair<String, String>>>(); var wait: Pair<String, String>? = null
    for (x in all) { if (x.second.isBlank()) continue; if (tr(x.second).length > 22) { wait?.let { rows += listOf(it) }; wait = null; rows += listOf(x) } else if (wait != null) { rows += listOf(wait, x); wait = null } else wait = x }; wait?.let { rows += listOf(it) }; if (rows.isEmpty()) return
    Column(modifier, Arrangement.spacedBy(12.dp)) { rows.forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) { r.forEach { (k, v) -> Column(Modifier.weight(1f)) { Text(k, color = c, style = MaterialTheme.typography.bodySmall); val st = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium); if (' ' in show(v).text) Text(v, style = st) else Figure(v, st) } }; if (r.size == 1 && tr(r[0].second).length <= 22) Spacer(Modifier.weight(1f)) } } }
}

@Composable fun Empty(title: String, hint: String, icon: ImageVector = if (title == "لا نتائج مطابقة") Icons.Outlined.SearchOff else Icons.Outlined.Inbox) = Column(Modifier.fillMaxWidth().padding(32.dp, 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary) }; Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center); Spacer(Modifier.height(4.dp)); Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
}

// بديلا Button وOutlinedButton في material3 لكل شاشات التطبيق: هامش أضيق ونص في الوسط، والارتفاع في الشاشات حد أدنى، فلا يُقصّ نص طويل بلغة أخرى أو بخط مكبَّر
private val ROOM = PaddingValues(16.dp, 8.dp)
/** حدّ الحقول والأزرار الثانوية: أوضح من خط البطاقات وأخف من لون النص */
@Composable fun edge() = MaterialTheme.colorScheme.outline.copy(alpha = .55f)
@Composable fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, colors: ButtonColors = ButtonDefaults.buttonColors(), contentPadding: PaddingValues = ROOM, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors, contentPadding = contentPadding) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }
@Composable fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.outlinedShape, contentPadding: PaddingValues = ROOM, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape, ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = BorderStroke(1.dp, if (enabled) edge() else LocalSignals.current.line), contentPadding = contentPadding) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }

/** اثنان في سطر واحد إن اتسع نصيب كل منهما لنصه، وإلا كلٌّ في سطر: لا تُقسم كلمة على جوال ضيق بخط كبير. [share] نصيب الثاني مقابل 1 للأول */
@Composable fun Duo(share: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { list, c ->
    val w = c.maxWidth; val gap = 8.dp.roundToPx(); val a = ((w - gap) / (1 + share)).toInt(); val part = if (list.size == 2) listOf(a, w - gap - a) else list.map { w }
    val row = list.size == 2 && list.indices.all { list[it].maxIntrinsicWidth(Constraints.Infinity) <= part[it] }; val p = list.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(if (row) part[i] else w)) }
    if (row) p.maxOf { it.height }.let { h -> layout(w, h) { p[0].placeRelative(0, (h - p[0].height) / 2); p[1].placeRelative(a + gap, (h - p[1].height) / 2) } }
    else layout(w, p.sumOf { it.height } + gap * (p.size - 1).coerceAtLeast(0)) { var y = 0; p.forEach { it.placeRelative(0, y); y += it.height + gap } }
}

/** لون الحقول في كل الشاشات */
@Composable fun boxes(): TextFieldColors { val c = MaterialTheme.colorScheme; return OutlinedTextFieldDefaults.colors(focusedContainerColor = c.surfaceContainer, unfocusedContainerColor = c.surfaceContainer, disabledContainerColor = c.surfaceVariant, errorContainerColor = c.surfaceContainer, unfocusedBorderColor = edge(), disabledBorderColor = LocalSignals.current.line) }
/** الاسم العائم يقصّ من الحقل ما خلفه فيظهر لون الصفحة داخله: يُرسم لون الحقل تحته */
@Composable fun Modifier.boxed(on: Boolean = true): Modifier { val c = MaterialTheme.colorScheme.let { if (on) it.surfaceContainer else it.surfaceVariant }; val h = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toPx() / 2 }
    return drawBehind { val x = 11.dp.toPx(); drawRect(c, Offset(x, h), Size(size.width - 2 * x, h)) } }
/** حقول الصفحة بترتيب القراءة: زر لوحة المفاتيح ينتقل من الحقل إلى الذي بعده، وعند آخرها يصبح «تم» ويغلقها */
class Chain(private val rtl: Boolean) {
    private val all = ArrayList<Stop>()
    var last by mutableStateOf<Stop?>(null); private set
    /** كُتب في أحد حقولها منذ فُتحت */
    internal var typed = false
    /** اسم حقل يُكتب فيه فور ظهوره، كأول حقل في سطر أُضيف الآن */
    var wanted by mutableStateOf("")
    private fun order(): List<Stop> {
        val l = all.mapNotNull { s -> s.at?.takeIf { it.isAttached }?.let { s to it.positionInRoot() } }.sortedBy { it.second.y }; val out = ArrayList<Stop>()
        // ما بدأ قبل منتصف أول حقل فهو معه في الصف نفسه
        while (out.size < l.size) { val (s, p) = l[out.size]; val row = l.drop(out.size).takeWhile { it.second.y < p.y + maxOf(1f, s.at!!.size.height / 2f) }; out += (if (rtl) row.sortedByDescending { it.second.x } else row.sortedBy { it.second.x }).map { it.first } }
        return out
    }
    internal fun add(s: Stop) { all += s }
    internal fun drop(s: Stop) { all -= s; settle() }
    /** مرة واحدة مهما كان عدد الحقول التي تحركت معاً. ليس حالة Compose: يُستدعى أثناء الرسم، وقراءة حالة هناك وتغييرها يعيدان الرسم بلا نهاية */
    private val moved = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    internal fun settle() { moved.trySend(Unit) }
    internal suspend fun watch() { for (x in moved) last = order().lastOrNull { !it.pass } }
    /** الحقل الذي يُكتب فيه، والزر الذي يُضغط بعده عادةً: foot */
    internal var here: Stop? = null; internal var foot: LayoutCoordinates? = null
    /** ما يبقى ظاهراً تحت الحقل من المتاح max: حتى نهاية الزر إن اتسع المكان، وإلا فالحقل التالي */
    internal fun room(dp: Float, max: Float): Float { val a = here?.at?.takeIf { it.isAttached }; val b = foot?.takeIf { it.isAttached }; val far = if (a == null || b == null) 0f else b.positionInRoot().y + b.size.height - a.positionInRoot().y - a.size.height + 28 * dp
        return if (far > 104 * dp && far <= max) far else minOf(104 * dp, max / 2) }
    internal fun after(s: Stop, empty: Boolean = false): Stop? { val l = order(); return l.drop(l.indexOf(s) + 1).firstOrNull { !it.pass && (!empty || it.empty) } }
}
@Composable fun rememberChain(): Chain { val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl; return remember(rtl) { Chain(rtl) }.also { c -> LaunchedEffect(c) { c.watch() } } }
val LocalChain = compositionLocalOf<Chain?> { null }
@Composable fun Modifier.foot(): Modifier { val c = LocalChain.current; return onPlaced { c?.foot = it } }
/** عمود يُكتب في حقوله: ما يلي الحقل يبقى ظاهراً فوق لوحة المفاتيح، فلا تُمرَّر الصفحة باليد للوصول إليه */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable private fun Writing(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) { val c = LocalChain.current; val dp = LocalDensity.current.density; val usual = LocalBringIntoViewSpec.current
    val spec = remember(c, dp, usual) { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float { val top = (containerSize - size).coerceIn(0f, 16 * dp) // اسم الحقل فوق إطاره
        return usual.calculateScrollDistance(offset - top, size + top + (c?.room(dp, containerSize - size - top) ?: 0f), containerSize) } } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { Column(modifier, Arrangement.spacedBy(14.dp)) { CompositionLocalProvider(LocalBringIntoViewSpec provides usual) { content() } } }
}
/** حقل في السلسلة. pass: يتجاوزه «التالي» لأن له قيمة جاهزة، ويُكتب فيه بلمسه */
class Stop {
    internal val focus = FocusRequester(); internal var at: LayoutCoordinates? = null; internal var empty = true; internal var pass = false; internal var arrive: () -> Unit = {}; internal var chain by mutableStateOf<Chain?>(null)
    private val end by derivedStateOf { chain.let { it == null || it.last === this } }
    internal fun enter() { if (at?.isAttached == true) { arrive(); focus.requestFocus() } }
    /** اختير اقتراح فملأ ما تحته: الكتابة تكمل في أول حقل بقي فارغاً */
    internal fun fill() { chain?.after(this, true)?.enter() }
    internal fun typed() { chain?.typed = true }
    val mark: Modifier = Modifier.onPlaced { at = it; chain?.settle() }.onFocusChanged { if (it.hasFocus) chain?.here = this }.focusRequester(focus)
    val action get() = if (end) ImeAction.Done else ImeAction.Next
    fun keys(f: FocusManager) = KeyboardActions(onNext = { val n = chain?.after(this@Stop); if (n != null) n.enter() else f.clearFocus() }, onDone = { defaultKeyboardAction(ImeAction.Done); f.clearFocus() })
}
@Composable fun Stop.join(empty: Boolean, on: Boolean = true, pass: Boolean = false, name: String = "", arrive: () -> Unit = {}): Stop { val c = LocalChain.current; val s = this
    chain = c; s.pass = pass; SideEffect { s.empty = empty; s.arrive = arrive }
    if (on && c != null) { DisposableEffect(c) { c.add(s); onDispose { c.drop(s) } }; if (name.isNotEmpty()) LaunchedEffect(c.wanted) { if (c.wanted == name) { withFrameNanos {}; c.wanted = ""; s.enter() } } }
    return s
}

@Composable fun Field(label: String, value: String, set: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false, phone: Boolean = false, lines: Int = 1, error: String? = null, enabled: Boolean = true, suffix: String? = null, rate: Boolean = false, pass: Boolean = false, name: String = "", stop: Stop = remember { Stop() }) {
    // كحقل المكتبة الذي يأخذ نصاً، ويزيد عليه موضع المؤشر: الوصول إلى رقم بزر «التالي» يحدده كله فتحل الكتابة محله ولا تلتصق به
    var now by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }; val text = now.copy(text = value); var said by remember(value) { mutableStateOf(value) }
    SideEffect { if (text.selection != now.selection || text.composition != now.composition) now = text }
    stop.join(value.isEmpty(), enabled, pass, name) { now = TextFieldValue(value, if (number || rate) TextRange(0, value.length) else TextRange(value.length)) }
    OutlinedTextField(text, { n -> now = n; if (said != n.text) { said = n.text; stop.typed(); set(if (number || rate) typed(n.text, rate) else n.text) } }, modifier.fillMaxWidth().boxed(enabled).then(stop.mark), enabled = enabled, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = lines == 1, minLines = lines, isError = error != null,
        textStyle = LocalTextStyle.current.let { t -> if (value.isNotEmpty() && value.all { it.isDigit() || it in "+-. ()" }) t.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, textAlign = if (Ui.arabic) TextAlign.Right else TextAlign.Left) else t },
        supportingText = error?.let { { Text(it) } }, suffix = suffix?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium, colors = boxes(),
        keyboardOptions = KeyboardOptions(keyboardType = if (number || rate) KeyboardType.Decimal else if (phone) KeyboardType.Phone else KeyboardType.Text, imeAction = if (lines > 1) ImeAction.Default else stop.action), keyboardActions = stop.keys(LocalFocusManager.current))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun DateField(label: String, value: String, set: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(if (value.isEmpty()) "" else ltr(value), {}, Modifier.fillMaxWidth().boxed(), readOnly = true, label = { Text(label) }, trailingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant) }, singleLine = true, shape = MaterialTheme.shapes.medium, colors = boxes())
        Box(Modifier.matchParentSize().clickable(onClickLabel = tr("اختيار التاريخ")) { open = true })
    }
    if (open) {
        val st = rememberDatePickerState(runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ open = false }, { TextButton({ st.selectedDateMillis?.let { set(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }; open = false }) { Text("اختيار") } },
            dismissButton = { TextButton({ set(""); open = false }) { Text("مسح التاريخ") } }) { DatePicker(st) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Pick(label: String, value: String, options: List<Pair<String, String>>, set: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }, modifier) {
        OutlinedTextField(tr(options.firstOrNull { it.first == value }?.second ?: value), {}, Modifier.fillMaxWidth().boxed().menuAnchor(MenuAnchorType.PrimaryNotEditable), readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, shape = MaterialTheme.shapes.medium, colors = boxes())
        ExposedDropdownMenu(open, { open = false }) { options.forEach { (k, v) -> DropdownMenuItem({ Text(v) }, { set(k); open = false }) } }
    }
}

/** حقل عميل مع اقتراحات من الدليل بالاسم أو الكود أو الهاتف */
@Composable fun CustomerField(label: String, value: String, set: (String) -> Unit, customers: Customers) {
    val stop = remember { Stop() }; val pick = picker(stop, set)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Field(label, value, set, stop = stop)
        val k = norm(value); val hit = customers.find(value)
        if (k.isNotEmpty() && hit == null) {
            val near = remember(k, customers) { customers.all.values.filter { norm(listOf(it.str("name"), it.str("code"), it.str("phone")).plus(it.strs("aliases")).joinToString(" ")).contains(k) }.take(5) }; val like = remember(k, customers) { if (near.isEmpty()) customers.near(value) else emptyList() }
            if (near.isEmpty()) Muted(if (like.isEmpty()) "لا يوجد عميل بهذا الاسم في الدليل" else "لا يوجد عميل بهذا الاسم. هل تقصد:")
            (near + like).forEach { c -> Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { pick(c.str("name")) }.background(MaterialTheme.colorScheme.surfaceVariant).heightIn(min = 48.dp).padding(12.dp, 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(c.str("name")); Muted(ltr(c.str("code"))) } }
        } else if (hit != null && hit.str("code").isNotEmpty()) Muted("كود العميل ${ltr(hit.str("code"))}")
    }
}

/** يضع الاقتراح المختار، ثم ينتقل إلى أول حقل فارغ بعد أن تُعرض القيم التي ملأها */
@Composable private fun picker(stop: Stop, set: (String) -> Unit): (String) -> Unit { val scope = rememberCoroutineScope(); return { v -> set(v); scope.launch { withFrameNanos {}; withFrameNanos {}; stop.fill() } } }

/** حقل حر يقترح قيماً سابقة أثناء الكتابة؛ options: القيمة وشرحها؛ eager: يقترح قبل الكتابة أيضاً */
@Composable fun SuggestField(label: String, value: String, set: (String) -> Unit, options: List<Pair<String, String>>, modifier: Modifier = Modifier, error: String? = null, eager: Boolean = false, name: String = "") {
    val stop = remember { Stop() }; val pick = picker(stop, set)
    var on by remember { mutableStateOf(false) }; val k = norm(value); val view = remember { BringIntoViewRequester() }
    val list = if (on && (eager || k.isNotEmpty()) && options.none { norm(it.first) == k }) options.asSequence().filter { norm("${it.first} ${it.second}").contains(k) || !Ui.arabic && norm("${tr(it.first)} ${tr(it.second)}").contains(k) }.take(4).toList() else emptyList()
    // حقل أسفل الشاشة: تظهر اقتراحاته فوق لوحة المفاتيح لا خلفها
    LaunchedEffect(list.size) { if (list.isNotEmpty()) view.bringIntoView() }
    Column(modifier.bringIntoViewRequester(view), Arrangement.spacedBy(6.dp)) {
        Field(label, value, set, Modifier.onFocusChanged { on = it.isFocused }, error = error, name = name, stop = stop)
        list.forEach { (v, sub) ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { pick(v) }.background(MaterialTheme.colorScheme.surfaceVariant).heightIn(min = 48.dp).padding(12.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text(v, Modifier.weight(1f)); if (sub.isNotEmpty()) Muted(sub) }
        }
    }
}
@Composable fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit, hint: String = "", enabled: Boolean = true) = Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).toggleable(on, enabled, androidx.compose.ui.semantics.Role.Switch, set).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(vertical = 4.dp)) { Text(label); if (hint.isNotEmpty()) Muted(hint) }; Spacer(Modifier.width(12.dp)); Switch(on, null, enabled = enabled)
}
/** اسم يقرؤه قارئ الشاشة لعنصر بلا نص */
fun Modifier.semanticsLabel(t: String) = tr(t).let { s -> semantics { contentDescription = s } }
/** العدد مع معدوده: فاتورة واحدة، فاتورتان، 3 فواتير، 11 فاتورة */
@Composable fun Pair2(content: @Composable RowScope.() -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
@Composable fun Sum(label: String, value: String, color: Color = Color.Unspecified) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(value, style = MaterialTheme.typography.titleLarge, color = color) }
/** لوحة تصعد من أسفل الشاشة. save: اسم زرها الذي يحفظ ما يُكتب فيها، فيُسأل قبل ضياعه. فارغ: ليس فيها ما يضيع */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Drawer(title: String, close: () -> Unit, save: String = "", content: @Composable ColumnScope.() -> Unit) {
    val chain = rememberChain(); val state = rememberModalBottomSheetState(true); val scope = rememberCoroutineScope(); var ask by remember { mutableStateOf(false) }
    // إغلاق لم يُقبل لأن الحفظ جارٍ: تعود اللوحة بدل أن تبقى مخفية فوق الصفحة
    fun end() { close(); scope.launch { state.show() } }
    // تنزل اللوحة ثم يظهر السؤال وحده، ومن يتابع الكتابة تعود إليه بما فيها
    fun leave() { if (save.isNotEmpty() && chain.typed) ask = true else end() }
    // الرجوع من المكتبة يصغّر اللوحة قبل إخفائها ولا يعيد حجمها، فيُعالج هنا
    ModalBottomSheet(::leave, sheetState = state, properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)) {
        BackHandler { scope.launch { state.hide(); leave() } }
        Tray { CompositionLocalProvider(LocalChain provides chain) { Writing(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding()) { Text(title, style = MaterialTheme.typography.titleLarge); content() } } }
    }
    if (ask) Question("ما كتبته لم يُحفظ بعد", "كتبت بيانات ولم تضغط «${term(save)}».", null, "متابعة الكتابة", "تجاهل ما كُتب", {}, { ask = false; scope.launch { state.show() } }, { ask = false; end() })
}
/** نموذج قصير بزر حفظ. ask: يُسأل قبل ضياع ما كُتب، ولا داعي له في البحث والتصفية */
@Composable fun Sheet(title: String, close: () -> Unit, save: String, enabled: Boolean, onSave: () -> Unit, ask: Boolean = true, content: @Composable ColumnScope.() -> Unit) = Drawer(title, close, if (ask) save else "") {
    content(); Button(onSave, Modifier.fillMaxWidth().heightIn(min = 52.dp).foot(), enabled = enabled, shape = MaterialTheme.shapes.medium) { Text(save) }
}
/** تنبيه داخل الصفحة: كهرماني للمراجعة، وأحمر لما يمنع المتابعة، وأخضر لما تمّ */
@Composable fun Notice(title: String, lines: List<String>, bad: Boolean = false, good: Boolean = false) {
    if (lines.isEmpty()) return
    val s = LocalSignals.current; val red = MaterialTheme.colorScheme.error; val (bg, fg) = if (bad) red.copy(alpha = .1f) to red else if (good) s.doneBg to s.done else s.waitBg to s.wait
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(bg).padding(16.dp, 12.dp), Arrangement.spacedBy(6.dp)) { if (title.isNotEmpty()) Text(title, color = fg, style = MaterialTheme.typography.titleSmall); lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } }
}
@Composable fun MenuButton(label: String, items: List<Triple<String, Boolean, () -> Unit>>, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    var open by remember { mutableStateOf(false) }
    if (items.isNotEmpty()) Box { IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, label, tint = tint) }; DropdownMenu(open, { open = false }) { items.forEach { (t, danger, go) -> DropdownMenuItem({ Text(t, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) }, { open = false; go() }) } } }
}

/** بيانات الدخول المنسوخة تُحجب في معاينة الحافظة */
fun copyText(ctx: Context, text: String, secret: Boolean = false) {
    val c = ClipData.newPlainText("Portist", text); if (secret) c.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(c)
}
/** بند قائمة: رابط السجل على الموقع بالعنوان نفسه الذي يكتبه الموقع (stateHash)، يفتحه في المتصفح من يستلمه */
@Composable fun copyLink(model: AppModel, page: String, id: String): Triple<String, Boolean, () -> Unit> {
    val ctx = LocalContext.current; return Triple("نسخ رابط هذه الصفحة", false) { copyText(ctx, "${(ctx.applicationContext as PortistApp).site}/#/$page/${Uri.encode(id)}"); model.say("تم نسخ الرابط") }
}

@Composable fun SearchBox(value: String, set: (String) -> Unit, hint: String, modifier: Modifier = Modifier) =
    OutlinedTextField(value, set, modifier.fillMaxWidth(), placeholder = { Figure(hint, MaterialTheme.typography.bodyLarge) }, leadingIcon = { Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, singleLine = true, shape = MaterialTheme.shapes.medium,
        trailingIcon = { if (value.isNotEmpty()) IconButton({ set("") }) { Icon(Icons.Outlined.Close, "مسح البحث") } },
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedBorderColor = LocalSignals.current.line))

/** زر بأيقونة بجانب مربع البحث وبارتفاعه، أو بجانب خيارات */
@Composable fun Tool(icon: ImageVector, label: String, size: Dp = 56.dp, on: Boolean = true, onClick: () -> Unit) = Box(Modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, LocalSignals.current.line, MaterialTheme.shapes.medium).clickable(on, role = Role.Button, onClick = onClick), Alignment.Center) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (on) 1f else .4f)) }

/** أسماء متجاورة بمقاس واحد: أكبر مقاس يتسع لأطولها، فلا تنكسر كلمة ولا تُقصّ مهما كانت اللغة وحجم خط الجوال. room: المتاح لكل اسم بالبكسل */
@Composable fun fitted(names: List<String>, style: TextStyle, room: Int): TextStyle { val pen = rememberTextMeasurer(); val wide = remember(names, style, pen) { names.maxOf { pen.measure(it, style, softWrap = false).size.width } }
    if (wide <= room || room <= 0) return style
    val k = room.toFloat() / wide; return style.copy(fontSize = style.fontSize * k, lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * k else style.lineHeight, letterSpacing = 0.sp) }
/** المتاح لكل اسم إن قُسم العرض عليها بالتساوي وبينها gap */
@Composable fun BoxWithConstraintsScope.share(n: Int, gap: Dp) = constraints.maxWidth / n - with(LocalDensity.current) { gap.roundToPx() }

/** رقم أو كود في مكان ضيق: يصغر خطه حتى يتسع له السطر، فلا ينكسر في وسطه */
@Composable fun Figure(text: String, style: TextStyle = MaterialTheme.typography.titleLarge, color: Color = LocalContentColor.current) = BasicText(show(text).text, style = style.copy(color = color), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(10.sp, style.fontSize, 1.sp))

/** wide: الصف يمتد إلى حافتي الشاشة. ولا يمتد إن جاوره زر. وإن كان المختار خارج الشاشة يتحرك الصف حتى يظهر */
@Composable fun <T> Chips(items: List<Triple<T, String, Int?>>, sel: T, wide: Boolean = true, set: (T) -> Unit) { val scroll = rememberScrollState(); val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl; val edge = with(LocalDensity.current) { EDGE.roundToPx() }; val pad = if (wide) edge else 0
    // بداية المختار ونهايته من أول الصف
    var on by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(on, scroll.viewportSize) { val (a, b) = on; val room = scroll.viewportSize; if (b > a && room > 0) { if (a - edge < scroll.value) scroll.animateScrollTo((a - edge).coerceAtLeast(0)) else if (b + edge > scroll.value + room) scroll.animateScrollTo(b + edge - room) } }
    Row((if (wide) Modifier.bleed() else Modifier).fillMaxWidth().horizontalScroll(scroll).padding(horizontal = if (wide) EDGE else 0.dp), Arrangement.spacedBy(8.dp)) { items.forEach { (k, l, n) ->
        Box(if (k != sel) Modifier else Modifier.onPlaced { c -> val x = c.positionInParent().x.toInt(); val w = c.size.width; val a = pad + if (rtl) (c.parentLayoutCoordinates?.size?.width ?: 0) - x - w else x; on = a to a + w }) {
            Choice(k == sel, { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Text(l); if (n != null) Text("$n") } }) { set(k) } }
    } }
}
private val EDGE = 16.dp
/** صف يُسحب جانبياً يمتد إلى حافتي الشاشة، ويبدأ من هامشها */
fun Modifier.bleed() = layout { m, c -> if (!c.hasBoundedWidth) return@layout m.measure(c).let { layout(it.width, it.height) { it.place(0, 0) } }
    val e = EDGE.roundToPx(); val x = m.measure(c.copy(minWidth = c.maxWidth + 2 * e, maxWidth = c.maxWidth + 2 * e)); layout(c.maxWidth, x.height) { x.place(-e, 0) } }
/** خيار من عدة: المختار ممتلئ بلون النص */
@Composable fun Choice(on: Boolean, text: String, pick: () -> Unit) = Choice(on, { Text(text) }, pick)
@Composable fun Choice(on: Boolean, text: @Composable () -> Unit, pick: () -> Unit) { val c = MaterialTheme.colorScheme
    FilterChip(on, pick, text, shape = CircleShape, colors = FilterChipDefaults.filterChipColors(containerColor = c.surfaceContainer, labelColor = c.onSurfaceVariant, selectedContainerColor = c.inverseSurface, selectedLabelColor = c.inverseOnSurface), border = FilterChipDefaults.filterChipBorder(true, on, borderColor = edge(), selectedBorderColor = Color.Transparent))
}

@Composable fun Confirm(title: String, text: String, yes: String, danger: Boolean = false, onNo: () -> Unit, onYes: () -> Unit) { val c = MaterialTheme.colorScheme
    AlertDialog(onNo, { Button({ onNo(); onYes() }, shape = MaterialTheme.shapes.medium, colors = if (danger) ButtonDefaults.buttonColors(c.error, c.onError) else ButtonDefaults.buttonColors()) { Text(yes) } },
        dismissButton = { TextButton(onNo) { Text("تراجع") } }, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { Text(text, style = MaterialTheme.typography.bodyMedium) }, containerColor = c.surfaceContainer)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Refresh(model: AppModel, d: Data, content: @Composable BoxScope.() -> Unit) = androidx.compose.material3.pulltorefresh.PullToRefreshBox(d.refreshing, { model.refreshNow() }, Modifier.fillMaxSize(), content = content)
