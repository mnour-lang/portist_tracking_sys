package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.*
import com.portist.core.*

/** واجهة العميل: شحناته وما له في المستودع بصورها، وفواتيره إن سُمح له برؤيتها. قراءة فقط */
@Composable fun PortalShell(model: AppModel, u: User) {
    val nav = rememberNavController(); val d by model.data.collectAsStateWithLifecycle(); val x = remember(d.portal) { Portal(d.portal) }; val back: () -> Unit = { nav.popBackStack() }
    val tabs = listOfNotNull(Tab("home", "شحناتي", Icons.Outlined.DirectionsBoat, Icons.Filled.DirectionsBoat), if (x.accounts) Tab("bills", "الفواتير", Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong) else null, Tab("me", "حسابي", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle))
    Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = { BottomTabs(nav, tabs) }) { p ->
        Pages(nav, "home", tabs, Modifier.padding(p).consumeWindowInsets(p)) {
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
    Page("شحناتي", sub = x.customers.joinToString("، ") { own(it.str("name")) }) { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(modeIcon(sh), modeName(sh)); Column(Modifier.weight(1f)) { Text(route(sh), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(ltr(sh.str("code"))) }; Tag(st.label, tone(st)) }
    StageRail(st, Modifier.padding(vertical = 12.dp))
    if (st != Stage.DELIVERED && sh.str("eta").isNotEmpty()) Text("الوصول المتوقع ${ltr(sh.str("eta"))}", style = MaterialTheme.typography.titleSmall)
    Muted(cons.map { it.str("goods") }.filter { it.isNotBlank() }.distinct().joinToString("، ").ifEmpty { "بضاعتك" } + if (got > 0 && got < pk) "، استلمت ${qty(got)} من ${qty(pk)} طرد" else "، ${packsText(pk)}")
}

@Composable private fun MyLoadCard(w: Doc, many: Boolean, photos: () -> Unit) = Panel(foot = listOf(Link("صور البضاعة", photos))) { val due = r2(w.num("pr") - w.num("pd"))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(Icons.Outlined.Inventory2); Column(Modifier.weight(1f)) { Text(w.str("goods").ifEmpty { "بضاعة" }, style = MaterialTheme.typography.titleMedium); Muted(ltr(w.str("code").ifEmpty { "—" })) }; Tag("في المستودع") }
    Muted(packs(w), Modifier.padding(top = 8.dp)); Facts("تاريخ الاستلام" to ltr(w.str("date")), "المستلم" to receiver(w), "العميل" to if (many) w.str("cust") else "", modifier = Modifier.padding(top = 12.dp))
    if (w.num("pr") > 0) Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text("المستحق عليك", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); if (due > .004) Text(money(due, w.str("cur")), color = LocalSignals.current.wait, style = MaterialTheme.typography.titleMedium) else Tag("مدفوع", Tone.DONE) }
}

@Composable private fun MyShipment(x: Portal, code: String, nav: NavController) = Page(ltr(code), { nav.popBackStack() }) { p ->
    val sh = x.ships.firstOrNull { it.str("code") == code }; if (sh == null) { Box(Modifier.padding(p)) { Empty("الشحنة غير موجودة", "حدّث الصفحة السابقة ثم أعد المحاولة") }; return@Page }
    val st = Portal.stage(sh); fun line(k: String) = sh.str(k).let { if (it.isEmpty()) "" else ltr(it) }
    LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Voyage(sh, st, "") }
        item { Panel { Facts("طريقة الشحن" to modeName(sh), "الناقل" to sh.str("car"), "بوليصة الشحن" to line("bl"), "الحاوية" to line("cont")) } }
        val hist = sh.docs("hist").filter { it.str("date").isNotEmpty() }.sortedBy { it.str("date") }; if (hist.isNotEmpty()) item { Panel { Title("تواريخ المراحل", Modifier.padding(bottom = 6.dp)); hist.forEach { h -> Line(Stage.of(h.str("st")).label, ltr(h.str("date"))) } } }
        item { Head(if (cargoOf(sh).size == 1) "بضاعتك" else "بضائعك (${cargoOf(sh).size})") }
        items(cargoOf(sh), { it.str("id") }) { c -> Panel(foot = c.str("inv").split(",", "،").map { it.trim() }.filter { n -> x.invoices.any { it.str("code") == n } }.map { n -> Link("الفاتورة ${ltr(n)}") { nav.go("invoice", n) } } + Link("صور البضاعة") { nav.go("photos", code, c.str("id"), c.str("goods").ifEmpty { "البضاعة" }) }) {
            val full = c.num("pk") > 0 && c.num("done") >= c.num("pk"); val some = c.num("done") > 0
            Row(verticalAlignment = Alignment.CenterVertically) { Text(c.str("goods").ifEmpty { "بضاعة" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (some) Tag(if (full) "استلمتها" else "استلام جزئي", if (full) Tone.DONE else Tone.WAIT) }
            Muted(packs(c)); if (some && !full) Text("استلمت ${ofPacks(c.num("done"), c.num("pk"))}", style = MaterialTheme.typography.titleSmall)
            Facts("المستلم" to receiver(c), "العميل" to if (x.customers.size > 1) c.str("cust") else "", "كود الحمولة" to c.str("wcode").let { if (it.isEmpty()) "" else ltr(it) }, "أجرة الشحن" to if (x.accounts && c.num("share") > 0) money(r2(c.num("share")), c.str("cur")) else "", modifier = Modifier.padding(vertical = 12.dp))
            c.docs("dl").forEach { l -> Muted("${ltr(l.str("date"))}: ${packsText(l.num("n"))}${l.str("by").let { if (it.isEmpty()) "" else "، استلمها ${own(it)}" }}") }
        } }
    }
}

@Composable private fun MyBills(model: AppModel, d: Data, x: Portal, nav: NavController) = Page("الفواتير") { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item { SyncNote(model, d) }
    items(x.balance, { it.first }) { (cur, t, pd) -> DeepSum("المتبقي عليك", money(r2(t - pd), cur), part = if (t > 0) pd / t else null, facts = listOf("إجمالي الفواتير" to money(t, cur), "المدفوع" to money(pd, cur))) }
    items(x.invoices, { it.str("code") }) { i -> val due = Portal.remaining(i); val credit = i.num("t") < 0
        RecordCard(ltr(i.str("code")), money(i.num("t"), i.str("cur")), ltr(i.str("date")), { nav.go("invoice", i.str("code")) }, note = if (due > .004 && (i.num("pd") > 0 || i.num("cr") > 0)) "المتبقي ${money(due, i.str("cur"))}" else "") { Tag(if (credit) "إشعار دائن" else if (due <= .004) "مدفوعة" else if (i.num("pd") > 0) "مدفوعة جزئياً" else "غير مدفوعة", if (credit) Tone.PLAIN else if (due <= .004) Tone.DONE else Tone.WAIT) } }
    if (x.receipts.isNotEmpty()) { item { Head("الوصولات") }; item { Panel(pad = 0) { x.receipts.forEachIndexed { i, r -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalSignals.current.line); Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(ltr(r.str("code")), style = MaterialTheme.typography.titleSmall); Muted(ltr(r.str("date"))) }; Text(money(r.num("t"), r.str("cur")), style = MaterialTheme.typography.titleSmall) } } } } }
    if (x.invoices.isEmpty() && x.receipts.isEmpty() && d.syncedAt > 0) item { Empty("لا فواتير بعد", "تظهر فواتيرك ووصولاتك هنا فور إصدارها") }
} } }

@Composable private fun MyInvoice(model: AppModel, x: Portal, code: String, nav: NavController) {
    var f by remember { mutableStateOf<Doc?>(null) }; val load = loading(model, code) { f = model.api.portalInvoice(code) }; val i = f ?: x.invoices.firstOrNull { it.str("code") == code } ?: EMPTY; val cur = i.str("cur"); val due = Portal.remaining(i); val all = i.docs("cols")
    Page(ltr(code), { nav.popBackStack() }, loading = load) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val t = i.num("t"); val open = due > .004
        item { DeepSum(if (open) "المتبقي" else "الإجمالي", money(if (open) due else t, cur), name = i.str("rcv"), part = if (t > 0) 1 - maxOf(0.0, due) / t else null, facts = if (t > 0) listOf("الإجمالي" to if (open) money(t, cur) else "", "المدفوع" to money(i.num("pd"), cur), "إشعارات دائنة" to if (i.num("cr") > .004) money(i.num("cr"), cur) else "") else emptyList()) }
        item { Panel(foot = if (x.ships.any { it.str("code") == i.str("ship") }) listOf(Link("الشحنة ${ltr(i.str("ship"))}") { nav.go("ship", i.str("ship")) }) else emptyList()) { Facts("التاريخ" to ltr(i.str("date")), "الاستحقاق" to i.str("due").let { if (it.isEmpty()) "" else ltr(it) }, "ملاحظات" to i.str("notes")) } }
        if (i.docs("rows").isNotEmpty()) { item { Head("البنود") }; items(i.docs("rows")) { r -> InvoiceRow(all, r, cur) } }
    } }
}

@Composable private fun MyAccount(model: AppModel, d: Data, x: Portal, u: User, nav: NavController) {
    val ctx = LocalContext.current; var alerts by rememberSaveable { mutableStateOf(false) }; if (alerts) AlertsDrawer(model) { alerts = false }
    var out by remember { mutableStateOf(false) }; var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    Page("حسابي", sub = "إصدار التطبيق ${ltr(BuildConfig.VERSION_NAME)}") { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
        SyncNote(model, d)
        Panel {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Face(u.name, 48.dp); Column(Modifier.weight(1f)) { Text(u.name, style = MaterialTheme.typography.titleMedium); Muted("آخر تحديث ${if (d.syncedAt > 0) clock(d.syncedAt) else "لم يتم بعد"}") } }
            if (x.customers.isNotEmpty()) Spacer(Modifier.height(10.dp)); x.customers.forEach { c -> Line(c.str("name"), ltr(c.str("code"))) }
        }
        Links("", listOf(Go(Icons.Outlined.Lock, "تغيير كلمة السر") { nav.go("password") }, Go(Icons.Outlined.NotificationsActive, "التنبيهات", alertsNote(ctx)) { alerts = true }, Go(Icons.Outlined.NetworkCheck, "فحص الاتصال") { check = true }))
        LanguagePanel()
        Muted("يصلك إشعار على الجوال عند انتقال شحنتك إلى مرحلة جديدة")
        OutlinedButton({ out = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error) }
    } }
    if (out) Confirm("تسجيل الخروج؟", "تُمسح البيانات المحفوظة على هذا الجوال، وتبقى بياناتك على الخادم كما هي.", "خروج", true, { out = false }) { model.signOut() }
}
