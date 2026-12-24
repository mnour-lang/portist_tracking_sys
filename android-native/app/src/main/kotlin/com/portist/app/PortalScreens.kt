package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.*
import com.portist.core.*

/** واجهة العميل: شحناته وما له في المستودع بصورها، وفواتيره إن سُمح له برؤيتها. قراءة فقط */
@Composable fun PortalShell(model: AppModel, u: User) {
    val nav = rememberNavController(); val d by model.data.collectAsStateWithLifecycle(); val x = remember(d.portal) { Portal(d.portal) }; val back: () -> Unit = { nav.popBackStack() }
    val tabs = listOfNotNull(Tab("home", "شحناتي", Icons.Outlined.DirectionsBoat), if (x.accounts) Tab("bills", "الفواتير", Icons.AutoMirrored.Outlined.ReceiptLong) else null, Tab("me", "حسابي", Icons.Outlined.AccountCircle))
    Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = { BottomTabs(nav, tabs) }) { p ->
        NavHost(nav, "home", Modifier.padding(p).consumeWindowInsets(p)) {
            composable("home") { MyShipments(model, d, x, nav) }
            composable("bills") { MyBills(model, d, x, nav) }
            composable("me") { MyAccount(model, d, x, u, nav) }
            composable("ship/{c}") { MyShipment(x, it.arg("c"), nav) }
            composable("invoice/{c}") { MyInvoice(model, x, it.arg("c"), nav) }
            composable("photos/{ship}/{cid}/{t}") { PhotosScreen(model, d, u, it.arg("ship"), it.arg("cid"), it.arg("t"), back) }
            composable("password") { PasswordScreen(model, back) }
        }
    }
}

@Composable private fun MyShipments(model: AppModel, d: Data, x: Portal, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }
    val ships = x.ships.filter { Portal.hit(q, it) }; val (done, open) = ships.partition(Portal::received); val stock = x.stock.filter { Portal.hitLoad(q, it) }; val many = x.customers.size > 1
    Page("شحناتي") { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SyncNote(model, d) }
        if (x.ships.size + x.stock.size > 3) item { SearchBox(q, { q = it }, "رقم الشحنة أو البضاعة") }
        if (open.isNotEmpty()) { item { Head("شحنات جارية") }; items(open.sortedBy { it.str("eta").ifEmpty { "9" } }, { "s" + it.str("code") }) { MyShipCard(it) { nav.go("ship", it.str("code")) } } }
        if (stock.isNotEmpty()) { item { Head("في المستودع بانتظار التحميل") }; items(stock, { "w" + it.str("id") }) { MyLoadCard(it, many) { nav.go("photos", "WH", it.str("id"), it.str("goods").ifEmpty { it.str("code") }) } } }
        if (done.isNotEmpty()) { item { Head("استلمتها") }; items(done.sortedByDescending { it.str("eta") }, { "s" + it.str("code") }) { MyShipCard(it) { nav.go("ship", it.str("code")) } } }
        if (ships.isEmpty() && stock.isEmpty() && d.syncedAt > 0) item { if (q.isNotBlank()) Empty("لا نتائج مطابقة", "جرّب رقماً أو كلمة أخرى") else Empty("لا شحنات بعد", "تظهر شحناتك هنا فور تسجيلها، ومعها موعد وصولها وصور بضاعتك") }
    } } }
}
private fun packs(c: Doc) = listOfNotNull(packsText(c.num("pk")).takeIf { c.num("pk") > 0 }, c.num("cbm").takeIf { it > 0 }?.let { "${qty(it)} م³" }, c.num("kg").takeIf { it > 0 }?.let { "${qty(it)} كغ" }).joinToString("، ")
private fun receiver(c: Doc) = listOf(c.str("rcN"), c.str("rcC")).filter { it.isNotBlank() }.joinToString("، ")

@Composable private fun MyShipCard(sh: Doc, open: () -> Unit) = Panel(onClick = open) {
    val st = Portal.stage(sh); val cons = cargoOf(sh); val pk = cons.sumOf { it.num("pk") }; val got = cons.sumOf { it.num("done") }
    Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(sh.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag(st.label, tone(st)) }
    Text(route(sh)); StageRail(st, Modifier.padding(vertical = 10.dp))
    if (st != Stage.DELIVERED && sh.str("eta").isNotEmpty()) Muted("الوصول المتوقع ${ltr(sh.str("eta"))}")
    Muted(cons.map { it.str("goods") }.filter { it.isNotBlank() }.distinct().joinToString("، ").ifEmpty { "بضاعتك" } + if (got > 0 && got < pk) "، استلمت ${qty(got)} من ${qty(pk)} طرد" else "، ${packsText(pk)}")
}

@Composable private fun MyLoadCard(w: Doc, many: Boolean, photos: () -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(w.str("code").ifEmpty { "—" }), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag("في المستودع") }
    Text(w.str("goods").ifEmpty { "بضاعة" }); Muted(packs(w)); Line("تاريخ الاستلام", ltr(w.str("date"))); if (many) Line("العميل", w.str("cust")); Line("المستلم", receiver(w))
    if (w.num("pr") > 0) (r2(w.num("pr") - w.num("pd"))).let { due -> if (due > .004) Sum("المستحق عليك", money(due, w.str("cur")), LocalSignals.current.wait) else Line("المستحق عليك", "مدفوع") }
    PhotosButton(photos)
}
@Composable private fun PhotosButton(open: () -> Unit) = OutlinedButton(open, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("صور البضاعة") }

@Composable private fun MyShipment(x: Portal, code: String, nav: NavController) = Page(ltr(code), { nav.popBackStack() }) { p ->
    val sh = x.ships.firstOrNull { it.str("code") == code }; if (sh == null) { Box(Modifier.padding(p)) { Empty("الشحنة غير موجودة", "حدّث الصفحة السابقة ثم أعد المحاولة") }; return@Page }
    val st = Portal.stage(sh); fun line(k: String) = sh.str(k).let { if (it.isEmpty()) "" else ltr(it) }
    LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Panel {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(route(sh), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); Tag(st.label, tone(st)) }; StageRail(st, Modifier.padding(vertical = 12.dp))
            sh.docs("hist").filter { it.str("date").isNotEmpty() }.sortedBy { it.str("date") }.forEach { h -> Line(Stage.of(h.str("st")).label, ltr(h.str("date"))) }
        } }
        item { Panel { if (st != Stage.DELIVERED) Line("الوصول المتوقع", line("eta")); Line("تاريخ الشحن", line("sd")); Line("طريقة الشحن", MODES.firstOrNull { it.first == sh.str("mode") }?.second ?: ""); Line("بوليصة الشحن", line("bl")); Line("الحاوية", line("cont")); Line("الناقل", sh.str("car")) } }
        item { Head(if (cargoOf(sh).size == 1) "بضاعتك" else "بضائعك (${cargoOf(sh).size})") }
        items(cargoOf(sh), { it.str("id") }) { c -> Panel {
            val full = c.num("pk") > 0 && c.num("done") >= c.num("pk"); val some = c.num("done") > 0
            Row(verticalAlignment = Alignment.CenterVertically) { Text(c.str("goods").ifEmpty { "بضاعة" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (some) Tag(if (full) "استلمتها" else "استلام جزئي", if (full) Tone.DONE else Tone.WAIT) }
            Muted(packs(c)); if (some && !full) Text("استلمت ${ofPacks(c.num("done"), c.num("pk"))}"); if (x.customers.size > 1) Line("العميل", c.str("cust")); Line("المستلم", receiver(c)); Line("كود الحمولة", c.str("wcode").let { if (it.isEmpty()) "" else ltr(it) })
            if (x.accounts && c.num("share") > 0) Line("أجرة الشحن", money(r2(c.num("share")), c.str("cur")))
            c.docs("dl").forEach { l -> Muted("${ltr(l.str("date"))}: ${packsText(l.num("n"))}${l.str("by").let { if (it.isEmpty()) "" else "، استلمها ${own(it)}" }}") }
            c.str("inv").split(",", "،").map { it.trim() }.filter { n -> x.invoices.any { it.str("code") == n } }.forEach { n -> TextButton({ nav.go("invoice", n) }, shape = RectangleShape, contentPadding = PaddingValues(0.dp)) { Text("الفاتورة ${ltr(n)}") } }
            PhotosButton { nav.go("photos", code, c.str("id"), c.str("goods").ifEmpty { "البضاعة" }) }
        } }
    }
}

@Composable private fun MyBills(model: AppModel, d: Data, x: Portal, nav: NavController) = Page("الفواتير") { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item { SyncNote(model, d) }
    items(x.balance, { it.first }) { (cur, t, pd) -> Panel { val due = r2(t - pd); Muted("المتبقي عليك"); Text(money(due, cur), style = MaterialTheme.typography.headlineSmall, color = if (due > .004) LocalSignals.current.wait else MaterialTheme.colorScheme.onSurface); Line("إجمالي الفواتير", money(t, cur)); Line("المدفوع", money(pd, cur)) } }
    items(x.invoices, { it.str("code") }) { i -> Panel(onClick = { nav.go("invoice", i.str("code")) }) {
        val due = Portal.remaining(i); val credit = i.num("t") < 0
        Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(i.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag(if (credit) "إشعار دائن" else if (due <= .004) "مدفوعة" else if (i.num("pd") > 0) "مدفوعة جزئياً" else "غير مدفوعة", if (credit) Tone.PLAIN else if (due <= .004) Tone.DONE else Tone.WAIT) }
        Row { Muted(ltr(i.str("date")), Modifier.weight(1f)); Text(money(i.num("t"), i.str("cur")), style = MaterialTheme.typography.titleSmall) }
        if (due > .004 && i.num("pd") > 0) Muted("المتبقي ${money(due, i.str("cur"))}")
    } }
    if (x.receipts.isNotEmpty()) { item { Head("الوصولات") }; item { Panel { x.receipts.forEach { r -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(12.dp)) { Text(ltr(r.str("code")), style = MaterialTheme.typography.titleSmall); Muted(ltr(r.str("date")), Modifier.weight(1f)); Text(money(r.num("t"), r.str("cur"))) } } } } }
    if (x.invoices.isEmpty() && x.receipts.isEmpty() && d.syncedAt > 0) item { Empty("لا فواتير بعد", "تظهر فواتيرك ووصولاتك هنا فور إصدارها") }
} } }

@Composable private fun MyInvoice(model: AppModel, x: Portal, code: String, nav: NavController) {
    var f by remember { mutableStateOf<Doc?>(null) }; val load = loading(model, code) { f = model.api.portalInvoice(code) }; val i = f ?: x.invoices.firstOrNull { it.str("code") == code } ?: EMPTY; val cur = i.str("cur"); val due = Portal.remaining(i); val all = i.docs("cols")
    Page(ltr(code), { nav.popBackStack() }, loading = load) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Panel { Text(i.str("rcv"), style = MaterialTheme.typography.titleLarge); Line("الإجمالي", money(i.num("t"), cur)); if (i.num("t") > 0) { Line("المدفوع", money(i.num("pd"), cur)); if (due > .004) Sum("المتبقي", money(due, cur), LocalSignals.current.wait) }; Line("التاريخ", ltr(i.str("date"))); Line("الاستحقاق", i.str("due").let { if (it.isEmpty()) "" else ltr(it) }); Line("ملاحظات", i.str("notes")); if (x.ships.any { it.str("code") == i.str("ship") }) TextButton({ nav.go("ship", i.str("ship")) }, shape = RectangleShape, contentPadding = PaddingValues(0.dp)) { Text("الشحنة ${ltr(i.str("ship"))}") } } }
        if (i.docs("rows").isNotEmpty()) { item { Head("البنود") }; items(i.docs("rows")) { r -> InvoiceRow(all, r, cur) } }
    } }
}

@Composable private fun MyAccount(model: AppModel, d: Data, x: Portal, u: User, nav: NavController) {
    var out by remember { mutableStateOf(false) }; var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    Page("حسابي") { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp), Arrangement.spacedBy(10.dp)) {
        SyncNote(model, d)
        Panel { Text(u.name, style = MaterialTheme.typography.titleLarge); x.customers.forEach { c -> Line(c.str("name"), ltr(c.str("code"))) }; Muted("آخر تحديث ${if (d.syncedAt > 0) clock(d.syncedAt) else "لم يتم بعد"}"); Muted("إصدار التطبيق ${ltr(BuildConfig.VERSION_NAME)}") }
        Links("", listOf(Go(Icons.Outlined.Lock, "تغيير كلمة السر") { nav.go("password") }, Go(Icons.Outlined.NetworkCheck, "فحص الاتصال") { check = true }))
        LanguagePanel()
        Muted("يصلك إشعار على الجوال عند انتقال شحنتك إلى مرحلة جديدة")
        OutlinedButton({ out = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error) }
    } }
    if (out) Confirm("تسجيل الخروج؟", "تُمسح البيانات المحفوظة على هذا الجوال، وتبقى بياناتك على الخادم كما هي.", "خروج", true, { out = false }) { model.signOut() }
}
