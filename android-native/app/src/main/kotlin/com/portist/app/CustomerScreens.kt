package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* العملاء ومستلموهم المحفوظون، وحقول المرسل والمستلم في نماذج الحمولات */

private fun seesMoney(u: User) = u.can("rc", "cust", "audit")

/** رصيد العميل بكل عملة: موجب عليه، وسالب له (دفعات لم توزَّع على فواتير) */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Balances(a: Account) = FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
    val l = balances(a).mapValues { it.value.due }.filter { kotlin.math.abs(it.value) > .004 }
    if (l.isEmpty()) Tag("لا ذمم") else l.forEach { (cu, v) -> Tag(if (v > 0) "عليه ${money(v, cu)}" else "له ${money(-v, cu)}", if (v > 0) Tone.WAIT else Tone.DONE) }
}

@Composable fun CustomersScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; val k = norm(q); val busy = remember { mutableStateOf(false) }; val bare = d.customers.all.values.count { it.str("code").isBlank() }
    val list = remember(d.customers, k) { d.customers.all.values.filter { k.isEmpty() || norm(listOf(it.str("name"), it.str("code"), it.str("phone")).plus(it.strs("aliases")).joinToString(" ")).contains(k) }.sortedBy { norm(it.str("name")) } }
    var acc by remember { mutableStateOf<Map<String, Account>>(emptyMap()) }
    val load = loading(model, d.invoices, d.receipts, d.ships, d.customers) { if (seesMoney(u)) { val (rc, _) = model.fullReceipts(); acc = withContext(Dispatchers.Default) { accountsOf(d.customers, d.invoices.values, rc.map { (n, r) -> r.with("code" to n) }, d.ships.values) } } }
    Page("العملاء", { nav.popBackStack() }, busy = busy.value, loading = load && acc.isEmpty(), fab = { if (u.can("cust")) ExtendedFloatingActionButton({ Text("عميل جديد") }, { Icon(Icons.Outlined.Add, "عميل جديد") }, { nav.go("customeredit", "new") }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SearchBox(q, { q = it }, "الاسم أو الكود أو الهاتف") }
        if (bare > 0 && u.can("cust")) item { Panel { Text(counted(bare, "عميل واحد بلا كود", "عميلان بلا كود", "عملاء بلا كود", "عميلاً بلا كود"), style = MaterialTheme.typography.titleSmall); Muted("الكود يدخل في تسمية حمولات المستودع"); TextButton({ model.act(busy) { val n = model.api.generateCodes(); model.sync(); model.say("أُضيفت أكواد لـ ${counted(n, "عميل واحد", "عميلين", "عملاء", "عميلاً")}") } }, enabled = !busy.value, shape = RectangleShape, contentPadding = PaddingValues(0.dp)) { Text("توليد أكواد تلقائية") } } }
        items(list, { it.str("id") }) { c -> val a = acc[c.str("id")]
            Panel(onClick = { nav.go("customer", c.str("id")) }) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(c.str("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(c.str("code").let { if (it.isBlank()) "بلا كود" else ltr(it) }) }
                if (c.strs("aliases").isNotEmpty()) Muted("سابقاً: ${c.strs("aliases").joinToString("، ") { own(it) }}"); if (c.str("phone").isNotEmpty()) Muted(ltr(c.str("phone")))
                if (a != null) { Muted(listOf(counted(a.invoices.size, "فاتورة واحدة", "فاتورتان", "فواتير", "فاتورة") to a.invoices.size, counted(a.receipts.size, "وصل واحد", "وصلان", "وصولات", "وصلاً") to a.receipts.size, counted(a.cargo.size, "حمولة واحدة", "حمولتان", "حمولات", "حمولة") to a.cargo.size).filter { it.second > 0 }.joinToString("، ") { it.first }.ifEmpty { "لا حركة بعد" }); Balances(a) }
            } }
        if (list.isEmpty()) item { Empty(if (d.customers.all.isEmpty()) "الدليل فارغ" else "لا نتائج مطابقة", "أضف العميل أو جرّب اسماً آخر") }
    } }
}

@Composable fun CustomerScreen(model: AppModel, d: Data, u: User, id: String, nav: NavController) {
    val c = d.customers.all[id]; val ctx = LocalContext.current; val inv = remember(d.invoices, c) { c?.let(d.ledger::ofCustomer).orEmpty().sortedByDescending { it.str("date") } }; val due = d.ledger.due(inv); var del by remember { mutableStateOf(false) }; val busy = remember { mutableStateOf(false) }; val recv = receiversOf(c)
    Page(c?.str("name") ?: "عميل", { nav.popBackStack() }, busy = busy.value, actions = { if (c != null) CommentsButton(u, Record.CUSTOMER, id, c.str("name"), nav); if (u.can("cust") && c != null) IconButton({ nav.go("customeredit", id) }) { Icon(Icons.Outlined.Edit, "تعديل العميل") }; if (c != null) MenuButton("خيارات العميل", listOfNotNull(copyLink(model, "customer", c.str("code").ifEmpty { c.str("name") }), if (u.can("cust")) Triple("حذف العميل", true) { del = true } else null)) }) { p -> if (c != null) LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Panel { if (u.can("bal", "cust", "rc")) { Muted("الرصيد المستحق"); Text(if (due.isEmpty()) "لا شيء" else dueText(due), style = MaterialTheme.typography.headlineSmall, color = if (due.isEmpty()) MaterialTheme.colorScheme.onSurface else LocalSignals.current.wait) }; Line("الكود", ltr(c.str("code"))); Line("الهاتف", c.str("phone").let { if (it.isEmpty()) "" else ltr(it) }); Line("العنوان", c.str("addr")); Line("البريد", c.str("email")); Line("الرقم الضريبي", c.str("tax")); Line("سابقاً", c.strs("aliases").joinToString("، ") { own(it) }); Line("ملاحظات", c.str("notes")); Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            if (seesMoney(u)) Button({ nav.go("paper", "statement", id, "-") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("كشف حساب") }
            if (c.str("phone").isNotEmpty()) OutlinedButton({ dial(ctx, c.str("phone")) }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Call, null); Spacer(Modifier.width(8.dp)); Text("اتصال") } }
            if (u.can("rc", "inv")) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (u.can("inv")) OutlinedButton({ nav.go("invoiceedit", "cust:$id") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("فاتورة جديدة") }
                if (u.can("rc")) OutlinedButton({ nav.go("receiptedit", "cust:$id") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("وصل استلام") } } } }
        if (recv.isNotEmpty()) item { Panel { Text("المستلمون المحفوظون", style = MaterialTheme.typography.titleSmall); Spacer(Modifier.height(4.dp)); recv.forEach { r -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(r.name); listOf(r.city, r.address).filter { it.isNotEmpty() }.joinToString("، ") { own(it) }.let { if (it.isNotEmpty()) Muted(it) } }; if (r.phone.isNotEmpty()) IconButton({ dial(ctx, r.phone) }) { Icon(Icons.Outlined.Call, "اتصال بـ ${own(r.name)}", tint = MaterialTheme.colorScheme.primary) } } } } }
        val sh = d.ships.values.filter { s -> cargoOf(s).any { d.customers.key(it.str("cust")) == id } }.sortedByDescending { it.str("code") }.take(10)
        if (sh.isNotEmpty()) { item { Head("آخر الشحنات") }; items(sh, { "s" + it.str("code") }) { ShipCard(it, d, u) { nav.go("ship", it.str("code")) } } }; if (inv.isNotEmpty()) { item { Head("الفواتير") }; items(inv, { "i" + it.str("code") }) { InvoiceCard(it, d.ledger) { nav.go("invoice", it.str("code")) } } }
    } }
    if (del && c != null) Confirm("حذف «${own(c.str("name"))}»؟", "يُحذف من الدليل نهائياً. لا يُحذف عميل له فواتير أو وصولات أو حمولات.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteCustomer(id); nav.popBackStack(); model.sync(); model.say("حُذف العميل") } }
}

@Composable fun CustomerEditScreen(model: AppModel, d: Data, id: String, back: () -> Unit) {
    var c by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(d.customers.all[id] ?: newCustomer(d, "")) }; val busy = remember { mutableStateOf(false) }; var at by rememberSaveable { mutableStateOf<Int?>(null) }; val recv = receiversOf(c); fun set(k: String): (String) -> Unit = { c = c.with(k to it) }
    FormPage(if (id == "new") "عميل جديد" else "تعديل العميل", back, "حفظ العميل", busy.value, { model.act(busy) { model.api.saveCustomer(c, Customers(model.api.kv("pst_cust")["pst_cust"]!!)); model.say("حُفظ العميل"); back(); model.refresh() } }, c.str("name").isNotBlank() && c.str("code").isNotBlank()) {
        Field("الاسم التجاري", c.str("name"), set("name")); Field("الكود", c.str("code"), set("code"), error = if (c.str("code").isBlank()) "الكود يدخل في تسمية حمولات المستودع" else null); Field("الهاتف", c.str("phone"), set("phone"), phone = true); Field("العنوان", c.str("addr"), set("addr")); Field("البريد الإلكتروني", c.str("email"), set("email")); Field("الرقم الضريبي", c.str("tax"), set("tax")); Field("ملاحظات", c.str("notes"), set("notes"), lines = 3)
        Head("المستلمون المحفوظون", action = "إضافة مستلم") { at = recv.size }
        if (recv.isEmpty()) Muted("يُحفظ المستلم تلقائياً مع أول حمولة له، ثم يُقترح عند الكتابة.")
        recv.forEachIndexed { i, r -> Panel(onClick = { at = i }, pad = 12) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(r.name, style = MaterialTheme.typography.titleSmall); listOf(r.hint, own(r.address)).filter { it.isNotEmpty() }.joinToString("، ").let { if (it.isNotEmpty()) Muted(it) } }; IconButton({ c = withReceivers(c, recv.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, "حذف المستلم ${own(r.name)}") } } } }
    }
    at?.let { i -> val old = recv.getOrNull(i) ?: Receiver(""); var n by rememberSaveable { mutableStateOf(old.name) }; var ph by rememberSaveable { mutableStateOf(old.phone) }; var city by rememberSaveable { mutableStateOf(old.city) }; var ad by rememberSaveable { mutableStateOf(old.address) }; val twin = recv.withIndex().any { it.index != i && norm(it.value.name) == norm(n) }
        Sheet(if (old.name.isEmpty()) "مستلم جديد" else "تعديل المستلم", { at = null }, "اعتماد", n.isNotBlank() && !twin, { val r = Receiver(n.trim(), ph.trim(), city.trim(), ad.trim()); c = withReceivers(c, if (i < recv.size) recv.toMutableList().also { it[i] = r } else recv + r); at = null }) {
            Field("الاسم", n, { n = it }, error = if (twin) "هذا الاسم محفوظ من قبل" else null); Field("الهاتف", ph, { ph = it }, phone = true); SuggestField("المدينة", city, { city = it }, d.cities.map { it to "" }); Field("العنوان", ad, { ad = it }); Muted("يُحفظ مع بيانات العميل عند الضغط على «حفظ العميل».")
        } }
}

fun newCustomer(d: Data, name: String): Doc = doc("name" to name, "aliases" to emptyList<String>(), "phone" to "", "code" to d.customers.nextCode(), "addr" to "", "email" to "", "tax" to "", "notes" to "")

/** تسجيل عميل جديد، أو تعيين كود لعميل بلا كود، دون مغادرة نموذج الحمولة */
@Composable fun QuickCustomer(model: AppModel, d: Data, start: Doc, busy: MutableState<Boolean>, close: () -> Unit, done: (Doc) -> Unit) {
    var c by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(if (start.str("code").isBlank()) start.with("code" to d.customers.nextCode()) else start) }; val known = start.str("id").isNotEmpty(); fun set(k: String): (String) -> Unit = { c = c.with(k to it) }
    Sheet(if (known) "تعيين كود للعميل" else "إضافة عميل", { if (!busy.value) close() }, "حفظ العميل", c.str("name").isNotBlank() && c.str("code").isNotBlank() && !busy.value, { model.act(busy) { val s = model.api.saveCustomer(c, Customers(model.api.kv("pst_cust")["pst_cust"]!!)); model.sync(); done(s); model.say(if (known) "حُفظ كود العميل" else "أُضيف العميل") } }) {
        Field("اسم العميل", c.str("name"), set("name"), enabled = !known); Field("كود العميل", c.str("code"), set("code")); if (!known) { Field("الهاتف", c.str("phone"), set("phone"), phone = true); Field("العنوان", c.str("addr"), set("addr")) }
    }
}

/** اختيار مستلم محفوظ عند العميل يملأ الفارغ من هاتفه ومدينته وعنوانه */
@Composable fun ReceiverFields(c: Doc, customer: Doc?, d: Data, set: (Doc) -> Unit) {
    val saved = remember(customer) { receiversOf(customer) }
    SuggestField("اسم المستلم", c.str("rcN"), { set(fillReceiver(c.with("rcN" to it), saved)) }, saved.map { it.name to it.hint }, eager = true)
    Field("هاتف المستلم", c.str("rcP"), { set(c.with("rcP" to it)) }, phone = true); SuggestField("المدينة أو الدولة", c.str("rcC"), { set(c.with("rcC" to it)) }, d.cities.map { it to "" }); Field("عنوان المستلم", c.str("rcA"), { set(c.with("rcA" to it)) })
}
