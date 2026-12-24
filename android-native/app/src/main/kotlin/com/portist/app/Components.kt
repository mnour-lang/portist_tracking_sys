package com.portist.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portist.core.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.time.*
import java.time.format.DateTimeFormatter

val DocSaver = Saver<Doc, String>({ it.toString() }, { Json.parseToJsonElement(it).jsonObject })
fun today(): String = LocalDate.now().toString()
fun clock(ts: Long): String = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).let { ltr(if (it.toLocalDate() == LocalDate.now()) it.format(DateTimeFormatter.ofPattern("HH:mm")) else it.format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))) }
fun route(sh: Doc): String { val f = sh.str("from").trim(); val t = sh.str("to").trim(); return if (f.isEmpty() && t.isEmpty()) "لم يُحدد المسار" else "${f.ifEmpty { "؟" }} ← ${t.ifEmpty { "؟" }}" }
fun dueText(m: Map<String, Double>) = m.entries.joinToString(" + ") { money(it.value, it.key) }

/** صفحات فيها زر إضافة عائم الآن: ترتفع الرسالة السفلية فوقه كي لا تغطيه */
private var floating by mutableIntStateOf(0)
val messageLift get() = if (floating > 0) 72.dp else 0.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Page(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, bottom: @Composable () -> Unit = {}, busy: Boolean = false, loading: Boolean = false, content: @Composable (PaddingValues) -> Unit) {
    // busy: حفظ جارٍ فلا رجوع قبل أن ينتهي. loading: جلب فقط
    if (busy) BackHandler {}
    var tall by remember { mutableStateOf(false) }; if (tall) DisposableEffect(Unit) { floating++; onDispose { floating-- } }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }, actions = actions,
                    navigationIcon = { if (back != null) IconButton(back, enabled = !busy) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background))
                if (busy || loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }, floatingActionButton = { Box(Modifier.onSizeChanged { tall = it.height > 0 }) { fab() } }, bottomBar = bottom, contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal), content = content)
}

/** جلب ما تعرضه الصفحة عند فتحها، ثم كلما تغيّر أحد المفاتيح: لا يمنع الرجوع ولا بقية الأزرار */
@Composable fun loading(model: AppModel, vararg keys: Any?, run: suspend () -> Unit): Boolean {
    var n by remember { mutableIntStateOf(0) }; LaunchedEffect(*keys) { n++; model.act { try { run() } finally { n-- } } }; return n > 0
}

/** نموذج إدخال: الزر ثابت أسفل الشاشة ويبقى ظاهراً فوق لوحة المفاتيح */
@Composable fun FormPage(title: String, back: () -> Unit, save: String, busy: Boolean, onSave: () -> Unit, enabled: Boolean = true, second: String? = null, onSecond: () -> Unit = {}, summary: (@Composable () -> Unit)? = null, loading: Boolean = false, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Page(title, back, actions, busy = busy, loading = loading, bottom = {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                summary?.invoke()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onSave, Modifier.weight(1f).heightIn(min = 52.dp), enabled = enabled && !busy, shape = MaterialTheme.shapes.medium) { Text(if (busy) "جارٍ الحفظ…" else save, maxLines = 1) }
                    if (second != null) OutlinedButton(onSecond, Modifier.weight(1f).heightIn(min = 52.dp), enabled = enabled && !busy, shape = MaterialTheme.shapes.medium) { Text(second, maxLines = 1) }
                }
            }
        }
    }) { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(14.dp), content = content) }
}

@Composable fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
    Column((if (onClick != null) m.clickable(onClick = onClick) else m).padding(pad.dp), content = content)
}

enum class Tone { PLAIN, WAIT, DONE, BAD }
@Composable fun Tag(text: String, tone: Tone = Tone.PLAIN) {
    val s = LocalSignals.current; val c = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) { Tone.PLAIN -> c.surfaceVariant to c.onSurfaceVariant; Tone.WAIT -> s.waitBg to s.wait; Tone.DONE -> s.doneBg to s.done; Tone.BAD -> c.error.copy(alpha = .12f) to c.error }
    Text(text, Modifier.background(bg, RoundedCornerShape(6.dp)).padding(8.dp, 3.dp), color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}
fun tone(s: Stage) = when (s) { Stage.ARRIVED, Stage.CUSTOMS, Stage.SETTLING -> Tone.WAIT; Stage.DELIVERED -> Tone.DONE; else -> Tone.PLAIN }
fun tone(s: QuoteStatus) = when (s) { QuoteStatus.SENT -> Tone.WAIT; QuoteStatus.ACCEPTED -> Tone.DONE; QuoteStatus.REJECTED, QuoteStatus.EXPIRED -> Tone.BAD; QuoteStatus.DRAFT -> Tone.PLAIN }
fun tone(s: InvStatus) = when (s) { InvStatus.SENT, InvStatus.PARTIAL -> Tone.WAIT; InvStatus.PAID -> Tone.DONE; InvStatus.VOID -> Tone.BAD; InvStatus.DRAFT -> Tone.PLAIN }

/** مسار الشحنة: خمس محطات، والمنجز منها ممتلئ */
@Composable fun StageRail(sh: Doc, modifier: Modifier = Modifier) = StageRail(Stage.of(rawStage(sh)), modifier, stageOf(sh).label)
@Composable fun StageRail(st: Stage, modifier: Modifier = Modifier, label: String = st.label) {
    val steps = listOf("ld", "tr", "ar", "cu", "dn"); val at = steps.indexOf(st.key).coerceAtLeast(0); val on = MaterialTheme.colorScheme.primary; val off = LocalSignals.current.line
    Row(modifier.fillMaxWidth().semanticsLabel(tr("المرحلة ${at + 1} من 5: $label")), Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { i, _ -> Box(Modifier.weight(1f).height(5.dp).background(if (i <= at) on else off, RoundedCornerShape(3.dp))) }
    }
}

@Composable fun Head(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (action != null) TextButton(onAction) { Text(action) }
}
@Composable fun Muted(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
/** القيمة القصيرة (مبلغ أو تاريخ أو رقم) لا تنكسر بين سطرين، فيلتف اسمها إن طال. والطويلة تأخذ ما بقي من السطر */
@Composable fun Line(label: String, value: String) { if (value.isNotBlank()) { val short = tr(value).length <= 18
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(16.dp)) { Muted(label, if (short) Modifier.weight(1f) else Modifier); Text(value, if (short) Modifier else Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium) }
} }

@Composable fun Empty(title: String, hint: String) = Column(Modifier.fillMaxWidth().padding(32.dp, 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center); Spacer(Modifier.height(4.dp)); Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
}

// بديلا Button وOutlinedButton في material3 لكل شاشات التطبيق: هامش أضيق ونص في الوسط، والارتفاع في الشاشات حد أدنى، فلا يُقصّ نص طويل بلغة أخرى أو بخط مكبَّر
private val ROOM = PaddingValues(16.dp, 8.dp)
@Composable fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape, colors: ButtonColors = ButtonDefaults.buttonColors(), contentPadding: PaddingValues = ROOM, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, modifier, enabled, shape, colors, contentPadding = contentPadding) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }
@Composable fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.outlinedShape, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape, contentPadding = ROOM) { ProvideTextStyle(TextStyle(textAlign = TextAlign.Center)) { content() } }

@Composable fun Field(label: String, value: String, set: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false, phone: Boolean = false, lines: Int = 1, error: String? = null, enabled: Boolean = true, suffix: String? = null, rate: Boolean = false) =
    OutlinedTextField(value, if (number || rate) { { set(typed(it, rate)) } } else set, modifier.fillMaxWidth(), enabled = enabled, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = lines == 1, minLines = lines, isError = error != null,
        textStyle = LocalTextStyle.current.let { t -> if (value.isNotEmpty() && value.all { it.isDigit() || it in "+-. ()" }) t.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, textAlign = if (Ui.arabic) TextAlign.Right else TextAlign.Left) else t },
        supportingText = error?.let { { Text(it) } }, suffix = suffix?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = if (number || rate) KeyboardType.Decimal else if (phone) KeyboardType.Phone else KeyboardType.Text))

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun DateField(label: String, value: String, set: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(if (value.isEmpty()) "" else ltr(value), {}, Modifier.fillMaxWidth(), readOnly = true, label = { Text(label) }, trailingIcon = { Icon(Icons.Outlined.CalendarMonth, null) }, singleLine = true, shape = MaterialTheme.shapes.medium)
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
        OutlinedTextField(tr(options.firstOrNull { it.first == value }?.second ?: value), {}, Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable), readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, shape = MaterialTheme.shapes.medium)
        ExposedDropdownMenu(open, { open = false }) { options.forEach { (k, v) -> DropdownMenuItem({ Text(v) }, { set(k); open = false }) } }
    }
}

/** حقل عميل مع اقتراحات من الدليل بالاسم أو الكود أو الهاتف */
@Composable fun CustomerField(label: String, value: String, set: (String) -> Unit, customers: Customers) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Field(label, value, set)
        val k = norm(value); val hit = customers.find(value)
        if (k.isNotEmpty() && hit == null) {
            val near = remember(k, customers) { customers.all.values.filter { norm(listOf(it.str("name"), it.str("code"), it.str("phone")).plus(it.strs("aliases")).joinToString(" ")).contains(k) }.take(5) }; val like = remember(k, customers) { if (near.isEmpty()) customers.near(value) else emptyList() }
            if (near.isEmpty()) Muted(if (like.isEmpty()) "لا يوجد عميل بهذا الاسم في الدليل" else "لا يوجد عميل بهذا الاسم. هل تقصد:")
            (near + like).forEach { c -> Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { set(c.str("name")) }.background(MaterialTheme.colorScheme.surfaceContainer).heightIn(min = 48.dp).padding(12.dp, 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(c.str("name")); Muted(ltr(c.str("code"))) } }
        } else if (hit != null && hit.str("code").isNotEmpty()) Muted("كود العميل ${ltr(hit.str("code"))}")
    }
}

/** حقل حر يقترح قيماً سابقة أثناء الكتابة؛ options: القيمة وشرحها؛ eager: يقترح قبل الكتابة أيضاً */
@Composable fun SuggestField(label: String, value: String, set: (String) -> Unit, options: List<Pair<String, String>>, modifier: Modifier = Modifier, error: String? = null, eager: Boolean = false) {
    var on by remember { mutableStateOf(false) }; val k = norm(value); val view = remember { BringIntoViewRequester() }
    val list = if (on && (eager || k.isNotEmpty()) && options.none { norm(it.first) == k }) options.asSequence().filter { norm("${it.first} ${it.second}").contains(k) || !Ui.arabic && norm("${tr(it.first)} ${tr(it.second)}").contains(k) }.take(4).toList() else emptyList()
    // حقل أسفل الشاشة: تظهر اقتراحاته فوق لوحة المفاتيح لا خلفها
    LaunchedEffect(list.size) { if (list.isNotEmpty()) view.bringIntoView() }
    Column(modifier.bringIntoViewRequester(view), Arrangement.spacedBy(6.dp)) {
        Field(label, value, set, Modifier.onFocusChanged { on = it.isFocused }, error = error)
        list.forEach { (v, sub) ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { set(v) }.background(MaterialTheme.colorScheme.surfaceVariant).heightIn(min = 48.dp).padding(12.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text(v, Modifier.weight(1f)); if (sub.isNotEmpty()) Muted(sub) }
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
/** لوحة تصعد من أسفل الشاشة */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Drawer(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) {
    Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) { Text(title, style = MaterialTheme.typography.titleLarge); content() }
}
/** نموذج قصير بزر حفظ */
@Composable fun Sheet(title: String, close: () -> Unit, save: String, enabled: Boolean, onSave: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Drawer(title, close) {
    content(); Button(onSave, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = MaterialTheme.shapes.medium) { Text(save) }
}
/** تنبيه داخل الصفحة: كهرماني للمراجعة، وأحمر لما يمنع المتابعة، وأخضر لما تمّ */
@Composable fun Notice(title: String, lines: List<String>, bad: Boolean = false, good: Boolean = false) {
    if (lines.isEmpty()) return
    val s = LocalSignals.current; val red = MaterialTheme.colorScheme.error; val (bg, fg) = if (bad) red.copy(alpha = .1f) to red else if (good) s.doneBg to s.done else s.waitBg to s.wait
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(bg).padding(16.dp, 12.dp), Arrangement.spacedBy(6.dp)) { if (title.isNotEmpty()) Text(title, color = fg, style = MaterialTheme.typography.titleSmall); lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } }
}
@Composable fun MenuButton(label: String, items: List<Triple<String, Boolean, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    if (items.isNotEmpty()) Box { IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, label) }; DropdownMenu(open, { open = false }) { items.forEach { (t, danger, go) -> DropdownMenuItem({ Text(t, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) }, { open = false; go() }) } } }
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
    OutlinedTextField(value, set, modifier.fillMaxWidth(), placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, shape = MaterialTheme.shapes.medium,
        trailingIcon = { if (value.isNotEmpty()) IconButton({ set("") }) { Icon(Icons.Outlined.Close, "مسح البحث") } },
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedBorderColor = Color.Transparent))

@Composable fun <T> Chips(items: List<Triple<T, String, Int?>>, sel: T, set: (T) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
    items.forEach { (k, l, n) -> FilterChip(k == sel, { set(k) }, { Text(if (n == null) l else "$l  $n") }) }
}

@Composable fun Confirm(title: String, text: String, yes: String, danger: Boolean = false, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(onNo, { TextButton({ onNo(); onYes() }) { Text(yes, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
    dismissButton = { TextButton(onNo) { Text("تراجع") } }, title = { Text(title) }, text = { Text(text) })

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Refresh(model: AppModel, d: Data, content: @Composable BoxScope.() -> Unit) = androidx.compose.material3.pulltorefresh.PullToRefreshBox(d.refreshing, { model.refreshNow() }, Modifier.fillMaxSize(), content = content)
