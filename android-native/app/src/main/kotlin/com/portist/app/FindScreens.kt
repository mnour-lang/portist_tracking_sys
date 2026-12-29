package com.portist.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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

/* البحث في كل السجلات، والإصدار السريع، والتحقق من فاتورة مطبوعة */

fun Data.shelf() = Shelf(ships, loads, invoices, receipts, customers.all)

// ---------- البحث ----------
private const val GROUP = 6
@Composable fun SearchScreen(d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; val focus = remember { FocusRequester() }; val kinds = Record.entries.filter { it.seenBy(u) }; var all by rememberSaveable { mutableStateOf<Record?>(null) }
    val hits by produceState(emptyList<Pair<Record, List<Hit>>>(), q, d) { value = if (norm(q).length < 2) emptyList() else withContext(Dispatchers.Default) { kinds.map { it to d.shelf().find(it, q, 60) }.filter { it.second.isNotEmpty() } } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Page("البحث", { nav.popBackStack() }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SearchBox(q, { q = it; all = null }, "رقم أو عميل أو بوليصة أو بضاعة", Modifier.focusRequester(focus)) }
        if (norm(q).length < 2) item { Empty("ابحث في كل السجلات", "الشحنات والفواتير والوصولات والعملاء وحمولات المستودع. اكتب حرفين على الأقل", Icons.Outlined.Search) } else if (hits.isEmpty()) item { Empty("لا نتائج مطابقة", "جرّب جزءاً من الرقم أو الاسم") }
        hits.forEach { (k, l) -> val open = all == k
            item(k.key) { Head(PLURAL.getValue(k), action = if (l.size > GROUP && !open) "عرض ${l.size}" else null) { all = k } }
            item("${k.key}:") { Rows((if (open) l else l.take(GROUP)).map { h -> Item(h.title, h.sub) { nav.open(k, h.id) } }) } }
    } }
}
private val PLURAL = mapOf(Record.SHIPMENT to "الشحنات", Record.INVOICE to "الفواتير", Record.RECEIPT to "الوصولات", Record.CUSTOMER to "العملاء", Record.LOAD to "حمولات المستودع")

// ---------- الإصدار السريع ----------
private val ROW = doc("n" to "", "q" to "", "p" to "")
/** k: ‏inv فاتورة بأصنافها وأسعارها تُصدر فوراً، أو rc وصل بمبلغ يوزَّع على الأقدم */
@Composable fun QuickScreen(model: AppModel, d: Data, u: User, k0: String, nav: NavController) {
    var k by rememberSaveable { mutableStateOf(k0) }; val busy = remember { mutableStateOf(false) }; val inv = k == "inv"; val names = remember(d.products) { d.products.keys.map { it to "" } }
    val none = remember { doc("c" to "", "cur" to d.currencies.first(), "rows" to listOf(ROW), "nt" to "", "amt" to "", "m" to "cash", "for" to "") }; var f by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(none) }; fun set(x: String): (String) -> Unit = { f = f.with(x to it) }
    val rows = f.docs("rows"); val used = rows.filter { it.str("n").isNotBlank() || it.num("p") != 0.0 }; val cur = f.str("cur")
    fun worth(r: Doc) = r2((if (r.str("q").isBlank()) 1.0 else r.num("q")) * r.num("p"))
    fun row(i: Int, r: Doc) { f = f.with("rows" to rows.mapIndexed { j, o -> if (i == j) r else o }) }
    val total = r2(used.sumOf(::worth)); val owed = remember(d.invoices, d.customers, f.str("c"), cur) { if (f.str("c").isBlank()) emptyList() else d.ledger.owed(f.str("c"), null, d.customers) }; val shares = spread(r2(f.num("amt")), cur, owed)
    val draft = rememberDraft(model, if (inv) "الفاتورة لم تصدر بعد" else "الوصل لم يصدر بعد", doc("k" to if (f == none) "" else k, "f" to f), "quick", f.str("c")) { k = it.str("k").ifEmpty { k0 }; f = it.obj("f") }; val chain = rememberChain()
    FormPage(if (inv) "فاتورة سريعة" else "وصل سريع", { nav.popBackStack() }, if (inv) "إصدار الفاتورة" else "إصدار الوصل", busy.value, { model.act(busy) { try {
        if (inv) { val s = model.api.saveInvoice(blankInvoice(cur).withCustomer(f.str("c").trim(), d).with("cols" to quickColumns(), "rows" to used.map { doc("name" to it.str("n").trim(), "qty" to it.str("q").ifBlank { "1" }, "unit" to it.str("p")) }, "notes" to f.str("nt")), "sent"); draft.done(); model.say(s.note ?: "صدرت الفاتورة ${ltr(s.invoice.str("code"))}"); nav.popBackStack(); nav.go("invoice", s.invoice.str("code")) }
        else { val s = model.api.saveReceipt(blankReceipt(cur).with("from" to f.str("c").trim(), "amt" to f.str("amt"), "method" to f.str("m"), "for" to f.str("for"), "emp" to u.name), shares.mapValues { Share(plain(it.value)) }, null); draft.done(); model.after = paidBy(s.no, f.str("c").trim(), money(f.num("amt"), cur), s.note); nav.popBackStack(); nav.go("receipt", s.no) }
    } finally { model.sync() } } }, f.str("c").isNotBlank() && if (inv) used.isNotEmpty() && used.all { it.str("n").isNotBlank() && it.num("p") > 0 } else f.num("amt") > 0, summary = if (inv) ({ Sum("الإجمالي", money(total, cur)) }) else null, draft = draft, chain = chain) {
        if (u.can("inv") && u.can("rc")) Chips(listOf(Triple("inv", "فاتورة", null as Int?), Triple("rc", "وصل استلام", null)), k) { k = it }
        CustomerField(if (inv) "العميل" else "استلمنا من", f.str("c"), set("c"), d.customers)
        if (inv) {
            Pick("العملة", cur, d.currencies.map { it to it }, set("cur"), Modifier.fillMaxWidth())
            rows.forEachIndexed { i, r -> Panel(pad = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) { SuggestField("الصنف أو الخدمة", r.str("n"), { v -> val u0 = d.products[v.trim()]?.str("unit").orEmpty(); row(i, r.with("n" to v).let { if (r.str("p").isBlank() && u0.isNotEmpty()) it.with("p" to u0) else it }) }, names, Modifier.weight(1f), name = "row$i"); if (rows.size > 1) IconButton({ f = f.with("rows" to rows.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, "حذف الصنف ${i + 1}") } }
                Spacer(Modifier.height(8.dp)); Pair2 { Field("الكمية (1)", r.str("q"), { row(i, r.with("q" to it)) }, Modifier.weight(1f), number = true); Field("السعر", r.str("p"), { row(i, r.with("p" to it)) }, Modifier.weight(1.4f), number = true, suffix = cur) }
                if (worth(r) != 0.0) Muted("المبلغ ${money(worth(r), cur)}", Modifier.padding(top = 6.dp))
            } }
            OutlinedButton({ f = f.with("rows" to rows + ROW); chain.wanted = "row${rows.size}" }, Modifier.fillMaxWidth().heightIn(min = 48.dp).foot(), shape = MaterialTheme.shapes.medium) { Text("إضافة صنف") }; Field("ملاحظات", f.str("nt"), set("nt"), lines = 2)
            Muted("تصدر الفاتورة فوراً. للمسودة أو الأعمدة الإضافية استعمل «فاتورة جديدة».")
        } else {
            Pair2 { Field("المبلغ", f.str("amt"), set("amt"), Modifier.weight(1.4f), number = true); Pick("العملة", cur, d.currencies.map { it to it }, set("cur"), Modifier.weight(1f)) }
            Pick("طريقة الدفع", f.str("m"), METHODS, set("m"), Modifier.fillMaxWidth()); Field("وذلك عن", f.str("for"), set("for"))
            if (f.num("amt") > 0 && f.str("c").isNotBlank()) { val free = r2(f.num("amt") - shares.values.sum()); Panel { shares.filterValues { it > 0 }.forEach { (c, v) -> Line("الفاتورة ${ltr(c)}", money(v, cur)) }; if (free > .004) Line("رصيد دائن للعميل", money(free, cur)) } }
        }
        val last = (if (inv) d.invoices else d.receipts).values.sortedByDescending { it.long("ts") }.take(GROUP)
        if (last.isNotEmpty()) { Head("آخر ما صدر"); Rows(last.map { x -> Item(x.str("rcv").ifEmpty { "بلا اسم" }, "${ltr(x.str("code"))} · ${ltr(x.str("date"))}", money(x.num("t"), curOf(x))) { nav.go(if (inv) "invoice" else "receipt", x.str("code")) } }) }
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
    val ctx = LocalContext.current; val busy = remember { mutableStateOf(false) }; var text by rememberSaveable { mutableStateOf("") }; var typed by rememberSaveable { mutableStateOf(false) }; var out by remember { mutableStateOf<Checked?>(null) }; var shooting by rememberSaveable { mutableStateOf(false) }
    fun read(uri: Uri) = model.act(busy) { out = null; text = scan(ctx, uri); out = model.api.verify(text) }
    val cam = rememberCamera(model) { shooting = true }; val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::read) }
    if (shooting) { Shots("تصوير الرمز", true, { shooting = false }) { shooting = false; it.firstOrNull()?.let(::read) }; return }
    Page("التحقق من فاتورة", { nav.popBackStack() }, busy = busy.value) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Muted("صوّر رمز QR المطبوع على الفاتورة لتتأكد أن رقمها وتاريخها ومبلغها كما في النظام الآن.") }
        out?.let { c -> item { val ok = c.seal == Seal.SAME; Panel(foot = c.invoice?.let { i -> listOf(Link("فتح الفاتورة") { nav.go("invoice", i.str("code")) }) }.orEmpty()) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(if (ok) Icons.Outlined.VerifiedUser else Icons.Outlined.ErrorOutline, tint = if (ok) LocalSignals.current.done else MaterialTheme.colorScheme.error); Text(c.seal.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium) }
            c.invoice?.let { i -> Spacer(Modifier.height(10.dp)); Line("الفاتورة", ltr(i.str("code"))); Line("العميل", i.str("rcv")); Line("التاريخ على الورقة", ltr(c.date)); if (!ok) Line("التاريخ في النظام", ltr(i.str("date"))); Line("المبلغ على الورقة", ltr(c.total)); if (!ok) Line("المبلغ في النظام", money(i.num("t"), curOf(i))); if (i.str("st") == "void") Tag("الفاتورة ملغاة", Tone.BAD) }
        } } }
        item { Button(cam, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text("تصوير الرمز") } }
        item { OutlinedButton({ gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("من صورة محفوظة") } }
        item { if (!typed) TextButton({ typed = true }) { Text("لصق نص الرمز") } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Field("نص الرمز", text, { text = it; out = null }); Button({ model.act(busy) { out = model.api.verify(text) } }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = text.isNotBlank() && !busy.value, shape = MaterialTheme.shapes.medium) { Text("تحقق") } } }
    } }
}
