package com.portist.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.portist.core.*
import com.portist.core.Hit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/* الوصول السريع من الرئيسية: البحث في كل السجلات، وما يحتاج إجراء، والإصدار السريع، والتحقق من فاتورة مطبوعة */

fun Data.shelf() = Shelf(ships, loads, invoices, receipts, customers.all)

// ---------- البحث ----------
private const val GROUP = 6
@Composable fun SearchScreen(d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; val focus = remember { FocusRequester() }; val kinds = Record.entries.filter { it.seenBy(u) }; var all by rememberSaveable { mutableStateOf<Record?>(null) }
    val hits by produceState(emptyList<Pair<Record, List<Hit>>>(), q, d) { value = if (norm(q).length < 2) emptyList() else withContext(Dispatchers.Default) { kinds.map { it to d.shelf().find(it, q, 60) }.filter { it.second.isNotEmpty() } } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Page("البحث", { nav.popBackStack() }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
        item { SearchBox(q, { q = it; all = null }, "رقم أو عميل أو بوليصة أو بضاعة", Modifier.focusRequester(focus)); Spacer(Modifier.height(8.dp)) }
        if (norm(q).length < 2) item { Empty("ابحث في كل السجلات", "الشحنات والفواتير والوصولات والعملاء وحمولات المستودع. اكتب حرفين على الأقل") } else if (hits.isEmpty()) item { Empty("لا نتائج مطابقة", "جرّب جزءاً من الرقم أو الاسم") }
        hits.forEach { (k, l) -> val open = all == k
            item(k.key) { Head(PLURAL.getValue(k), action = if (l.size > GROUP && !open) "عرض ${l.size}" else null) { all = k } }
            items(if (open) l else l.take(GROUP), { "${k.key}:${it.id}" }) { h -> Column(Modifier.fillMaxWidth().clickable { nav.open(k, h.id) }.heightIn(min = 52.dp).padding(4.dp, 8.dp), Arrangement.Center) { Text(h.title, style = MaterialTheme.typography.titleSmall); if (h.sub.isNotEmpty()) Muted(h.sub) } } }
    } }
}
private val PLURAL = mapOf(Record.SHIPMENT to "الشحنات", Record.INVOICE to "الفواتير", Record.RECEIPT to "الوصولات", Record.CUSTOMER to "العملاء", Record.LOAD to "حمولات المستودع")

// ---------- ما يحتاج إجراء ----------
/** كل بند سطر بعدده، يُفتح ليُظهر سجلاته */
@Composable fun TodoPanel(list: Map<Todo, List<TodoItem>>, nav: NavController) {
    var open by rememberSaveable { mutableStateOf<Todo?>(null) }; var all by rememberSaveable { mutableStateOf(false) }
    Panel(pad = 0) { list.entries.forEachIndexed { i, (t, l) -> val on = open == t
        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSignals.current.line)
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr(if (on) "إخفاء" else "عرض السجلات")) { open = if (on) null else t; all = false }.heightIn(min = 56.dp).padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(t.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Tag("${l.size}", if (t == Todo.OVERDUE || t == Todo.CASH) Tone.WAIT else Tone.PLAIN); Icon(if (on) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (on) Column(Modifier.padding(bottom = 8.dp)) {
            (if (all) l else l.take(GROUP)).forEach { x -> Column(Modifier.fillMaxWidth().clickable { nav.fix(t, x.id) }.heightIn(min = 48.dp).padding(28.dp, 6.dp, 16.dp, 6.dp), Arrangement.Center) { Text(x.title, style = MaterialTheme.typography.titleSmall); if (x.sub.isNotEmpty()) Muted(x.sub) } }
            if (!all && l.size > GROUP) TextButton({ all = true }, Modifier.padding(horizontal = 16.dp)) { Text("عرض الكل (${l.size})") }
        }
    } }
}
/** الشاشة التي يُنجَز فيها المطلوب */
private fun NavController.fix(t: Todo, id: String) = when (t) { Todo.SETTLE -> go("settle", id); Todo.CASH -> go("cod"); Todo.OVERDUE, Todo.DRAFT -> go("invoice", id); Todo.COSTS -> go("shipfin", id); Todo.UNBILLED, Todo.ARRIVED -> go("ship", id) }

// ---------- الإصدار السريع ----------
private val ROW = doc("n" to "", "q" to "", "p" to "")
/** k: ‏inv فاتورة بأصنافها وأسعارها تُصدر فوراً، أو rc وصل بمبلغ يوزَّع على الأقدم */
@Composable fun QuickScreen(model: AppModel, d: Data, u: User, k0: String, nav: NavController) {
    var k by rememberSaveable { mutableStateOf(k0) }; val busy = remember { mutableStateOf(false) }; val inv = k == "inv"; val names = remember(d.products) { d.products.keys.map { it to "" } }
    var f by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(doc("c" to "", "cur" to d.currencies.first(), "rows" to listOf(ROW), "nt" to "", "amt" to "", "m" to "cash", "for" to "")) }; fun set(x: String): (String) -> Unit = { f = f.with(x to it) }
    val rows = f.docs("rows"); val used = rows.filter { it.str("n").isNotBlank() || it.num("p") != 0.0 }; val cur = f.str("cur")
    fun worth(r: Doc) = r2((if (r.str("q").isBlank()) 1.0 else r.num("q")) * r.num("p"))
    fun row(i: Int, r: Doc) { f = f.with("rows" to rows.mapIndexed { j, o -> if (i == j) r else o }) }
    val total = r2(used.sumOf(::worth)); val owed = remember(d.invoices, d.customers, f.str("c"), cur) { if (f.str("c").isBlank()) emptyList() else d.ledger.owed(f.str("c"), null, d.customers) }; val shares = spread(r2(f.num("amt")), cur, owed)
    FormPage(if (inv) "فاتورة سريعة" else "وصل سريع", { nav.popBackStack() }, if (inv) "إصدار الفاتورة" else "إصدار الوصل", busy.value, { model.act(busy) { try {
        if (inv) { val s = model.api.saveInvoice(blankInvoice(cur).withCustomer(f.str("c").trim(), d).with("cols" to quickColumns(), "rows" to used.map { doc("name" to it.str("n").trim(), "qty" to it.str("q").ifBlank { "1" }, "unit" to it.str("p")) }, "notes" to f.str("nt")), "sent"); model.say(s.note ?: "صدرت الفاتورة ${ltr(s.invoice.str("code"))}"); nav.popBackStack(); nav.go("invoice", s.invoice.str("code")) }
        else { val s = model.api.saveReceipt(blankReceipt(cur).with("from" to f.str("c").trim(), "amt" to f.str("amt"), "method" to f.str("m"), "for" to f.str("for")), shares.mapValues { Share(plain(it.value)) }, null); model.say(s.note ?: "صدر الوصل ${ltr(s.no)}"); nav.popBackStack(); nav.go("receipt", s.no) }
    } finally { model.sync() } } }, f.str("c").isNotBlank() && if (inv) used.isNotEmpty() && used.all { it.str("n").isNotBlank() && it.num("p") > 0 } else f.num("amt") > 0, summary = if (inv) ({ Sum("الإجمالي", money(total, cur)) }) else null) {
        if (u.can("inv") && u.can("rc")) Chips(listOf(Triple("inv", "فاتورة", null as Int?), Triple("rc", "وصل استلام", null)), k) { k = it }
        CustomerField(if (inv) "العميل" else "استلمنا من", f.str("c"), set("c"), d.customers)
        if (inv) {
            Pick("العملة", cur, d.currencies.map { it to it }, set("cur"), Modifier.fillMaxWidth())
            rows.forEachIndexed { i, r -> Panel(pad = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) { SuggestField("الصنف أو الخدمة", r.str("n"), { v -> val u0 = d.products[v.trim()]?.str("unit").orEmpty(); row(i, r.with("n" to v).let { if (r.str("p").isBlank() && u0.isNotEmpty()) it.with("p" to u0) else it }) }, names, Modifier.weight(1f)); if (rows.size > 1) IconButton({ f = f.with("rows" to rows.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, "حذف الصنف ${i + 1}") } }
                Spacer(Modifier.height(8.dp)); Pair2 { Field("الكمية (1)", r.str("q"), { row(i, r.with("q" to it)) }, Modifier.weight(1f), number = true); Field("السعر", r.str("p"), { row(i, r.with("p" to it)) }, Modifier.weight(1.4f), number = true, suffix = cur) }
                if (worth(r) != 0.0) Muted("المبلغ ${money(worth(r), cur)}", Modifier.padding(top = 6.dp))
            } }
            OutlinedButton({ f = f.with("rows" to rows + ROW) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("إضافة صنف") }; Field("ملاحظات", f.str("nt"), set("nt"), lines = 2)
            Muted("تصدر الفاتورة فوراً. للمسودة أو الأعمدة الإضافية استعمل «فاتورة جديدة».")
        } else {
            Pair2 { Field("المبلغ", f.str("amt"), set("amt"), Modifier.weight(1.4f), number = true); Pick("العملة", cur, d.currencies.map { it to it }, set("cur"), Modifier.weight(1f)) }
            Pick("طريقة الدفع", f.str("m"), METHODS, set("m"), Modifier.fillMaxWidth()); Field("وذلك عن", f.str("for"), set("for"))
            if (f.num("amt") > 0 && f.str("c").isNotBlank()) { val free = r2(f.num("amt") - shares.values.sum()); Notice("", shares.filterValues { it > 0 }.map { (c, v) -> "الفاتورة ${ltr(c)}: ${money(v, cur)}" } + if (free > .004) listOf("رصيد دائن للعميل: ${money(free, cur)}") else emptyList()) }
        }
        val last = (if (inv) d.invoices else d.receipts).values.sortedByDescending { it.long("ts") }.take(GROUP)
        if (last.isNotEmpty()) { Head("آخر ما صدر"); Panel(pad = 0) { last.forEachIndexed { i, x -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSignals.current.line); Row(Modifier.fillMaxWidth().clickable { nav.go(if (inv) "invoice" else "receipt", x.str("code")) }.heightIn(min = 56.dp).padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(x.str("rcv").ifEmpty { "بلا اسم" }, style = MaterialTheme.typography.titleSmall); Muted("${ltr(x.str("code"))}  ${ltr(x.str("date"))}") }; Text(money(x.num("t"), curOf(x)), style = MaterialTheme.typography.bodyMedium) } } } }
    }
}

// ---------- التحقق من فاتورة مطبوعة ----------
/** نص رمز QR في صورة، أو null. الصورة الكبيرة تُجرَّب بأكثر من مقاس لأن الرمز صغير على ورقة كاملة */
fun readCode(b: Bitmap): String? {
    val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.CHARACTER_SET to "UTF-8"); val top = maxOf(b.width, b.height)
    for (size in listOf(1600, 1000, 2600).filter { it <= top || it == 1000 }) {
        val k = minOf(1f, size.toFloat() / top); val x = if (k == 1f) b else Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true); val px = IntArray(x.width * x.height); x.getPixels(px, 0, x.width, 0, 0, x.width, x.height)
        try { return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(x.width, x.height, px))), hints).text } catch (_: ReaderException) {}
    }
    return null
}
private suspend fun scan(ctx: Context, uri: Uri) = withContext(Dispatchers.Default) { readCode(Shrink.load(ctx, uri, 2600)) } ?: throw ApiException("لم يُعثر على رمز واضح في الصورة. قرّب الكاميرا من الرمز وصوّره من جديد")

@Composable fun VerifyScreen(model: AppModel, nav: NavController) {
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var text by rememberSaveable { mutableStateOf("") }; var typed by rememberSaveable { mutableStateOf(false) }; var out by remember { mutableStateOf<Checked?>(null) }; var shot by rememberSaveable { mutableStateOf("") }
    fun read(uri: Uri) = model.act(busy) { out = null; text = scan(ctx, uri); out = model.api.verify(text) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it && shot.isNotEmpty()) read(Uri.parse(shot)) }; val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::read) }
    Page("التحقق من فاتورة", { nav.popBackStack() }, busy = busy.value) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Muted("صوّر رمز QR المطبوع على الفاتورة لتتأكد أن رقمها وتاريخها ومبلغها كما في النظام الآن.") }
        out?.let { c -> item { val ok = c.seal == Seal.SAME; Panel {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(if (ok) Icons.Outlined.VerifiedUser else Icons.Outlined.ErrorOutline, null, tint = if (ok) LocalSignals.current.done else MaterialTheme.colorScheme.error); Spacer(Modifier.width(12.dp)); Text(c.seal.label, style = MaterialTheme.typography.titleMedium) }
            c.invoice?.let { i -> Spacer(Modifier.height(6.dp)); Line("الفاتورة", ltr(i.str("code"))); Line("المستلم", i.str("rcv")); Line("التاريخ على الورقة", ltr(c.date)); if (!ok) Line("التاريخ في النظام", ltr(i.str("date"))); Line("المبلغ على الورقة", ltr(c.total)); if (!ok) Line("المبلغ في النظام", money(i.num("t"), curOf(i))); if (i.str("st") == "void") Tag("الفاتورة ملغاة", Tone.BAD); TextButton({ nav.go("invoice", i.str("code")) }, shape = RectangleShape, contentPadding = PaddingValues(0.dp)) { Text("فتح الفاتورة") } }
        } } }
        item { Button({
            val dir = File(ctx.cacheDir, "camera").apply { mkdirs(); listFiles()?.forEach { it.delete() } }; val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(dir, "${System.currentTimeMillis()}.jpg")); shot = uri.toString()
            try { cam.launch(uri) } catch (e: android.content.ActivityNotFoundException) { model.say("لا يوجد تطبيق كاميرا على هذا الجهاز") }
        }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("تصوير الرمز") } }
        item { OutlinedButton({ gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("من صورة محفوظة") } }
        item { if (!typed) TextButton({ typed = true }) { Text("لصق نص الرمز") } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Field("نص الرمز", text, { text = it; out = null }); Button({ model.act(busy) { out = model.api.verify(text) } }, Modifier.heightIn(min = 48.dp), enabled = text.isNotBlank() && !busy.value, shape = MaterialTheme.shapes.medium) { Text("تحقق") } } }
    } }
}
