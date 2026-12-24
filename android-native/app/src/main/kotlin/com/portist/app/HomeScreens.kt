package com.portist.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun LoginScreen(model: AppModel) {
    var login by rememberSaveable { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var show by remember { mutableStateOf(false) }
    val busy = remember { mutableStateOf(false) }; val ready = login.isNotBlank() && pw.isNotEmpty() && !busy.value
    val d by model.data.collectAsStateWithLifecycle(); var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center) {
        LanguageChips(Modifier.padding(bottom = 32.dp))
        Image(painterResource(R.drawable.logo), null, Modifier.size(76.dp).clip(MaterialTheme.shapes.large))
        Spacer(Modifier.height(20.dp)); Text("Portist Lojistik", style = MaterialTheme.typography.headlineMedium); Text("ادخل بحسابك نفسه في الموقع", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(login, { login = it }, Modifier.fillMaxWidth(), label = { Text("اسم الدخول") }, singleLine = true, shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("كلمة السر") }, singleLine = true, shape = MaterialTheme.shapes.medium, visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "إخفاء كلمة السر" else "إظهار كلمة السر") } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { if (ready) model.signIn(login, pw, busy) }))
        Spacer(Modifier.height(20.dp))
        Button({ model.signIn(login, pw, busy) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = ready, shape = MaterialTheme.shapes.medium) { Text(if (busy.value) "جارٍ الدخول…" else "دخول") }
        if (d.offline) TextButton({ check = true }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { Text("فحص الاتصال") }
    }
}

/** انقطع الوصول إلى الخادم: وقت ما هو معروض، وزر يقول ما المانع. وتبقى نافذة الفحص مفتوحة بعد عودة الاتصال */
@Composable fun SyncNote(model: AppModel, d: Data) {
    var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    if (d.offline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Tag("دون اتصال", Tone.WAIT); Spacer(Modifier.width(8.dp)); Muted(if (d.syncedAt > 0) "البيانات من آخر مزامنة ${clock(d.syncedAt)}" else "لا توجد بيانات محفوظة بعد", Modifier.weight(1f)); TextButton({ check = true }) { Text("فحص الاتصال") } }
}

@Composable fun HomeScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val t = today(); val ships = d.ships.values
    val late = ships.filter { isLate(it, t) }.sortedBy { it.str("eta") }
    val waiting = ships.filter { stageOf(it) in listOf(Stage.ARRIVED, Stage.CUSTOMS) }.sortedBy { it.str("eta") }
    val transit = ships.filter { stageOf(it) in listOf(Stage.LOADED, Stage.TRANSIT) && !isLate(it, t) }.sortedBy { it.str("eta").ifEmpty { "9" } }
    val stock = d.loads.values.filter { loadedIn(it, d.ships) == null }
    val due = if (u.can("bal", "rc")) d.ledger.due(d.invoices.values) else emptyMap()
    LaunchedEffect(d.ships, d.invoices, d.receipts, d.cod, u) { model.todo = withContext(Dispatchers.Default) { todo(u, d.ships.values, d.ledger, d.cod.values, d.receipts, t) } }
    // الشحنات الواصلة تظهر بطاقاتها في هذه الصفحة، فلا تتكرر في القائمة
    val todo = model.todo.filterKeys { it != Todo.ARRIVED }
    Page("أهلاً ${own(u.name)}", actions = { IconButton({ nav.go("search") }) { Icon(Icons.Outlined.Search, "بحث في كل السجلات") } }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }; if (d.ops.isNotEmpty()) item { Waiting(d, nav) }
            item {
                Panel {
                    Row(Modifier.fillMaxWidth()) { Count(late.size, "متأخرة", Modifier.weight(1f), late.isNotEmpty()); Count(waiting.size, "تنتظر التسليم", Modifier.weight(1f)); if (u.can("wh")) Count(stock.size, "في المستودع", Modifier.weight(1f)) }
                    if (due.isNotEmpty()) { HorizontalDivider(Modifier.padding(vertical = 12.dp), color = LocalSignals.current.line); Muted("المتبقي للتحصيل"); Text(dueText(due), style = MaterialTheme.typography.titleLarge, color = LocalSignals.current.wait) }
                }
            }
            if (u.can("inv", "rc")) item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                if (u.can("inv")) OutlinedButton({ nav.go("quick", "inv") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("فاتورة سريعة") }
                if (u.can("rc")) OutlinedButton({ nav.go("quick", "rc") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("وصل سريع") } } }
            if (u.can("inv", "bal", "rc", "cost")) item { Entry(Icons.Outlined.Insights, "لوحة المؤشرات", "الإيرادات والتحصيل والذمم والأرباح", 0) { nav.go("dash") } }
            val tk = d.inbox.obj("tk")
            if (tk.long("over") + tk.long("today") > 0) item { Entry(Icons.Outlined.TaskAlt, "مهامك", listOfNotNull("${tk.long("over")} متأخرة".takeIf { tk.long("over") > 0 }, "${tk.long("today")} لليوم".takeIf { tk.long("today") > 0 }).joinToString("، "), 0) { nav.go("tasks") } }
            if (todo.isNotEmpty()) { item { Head("ما يحتاج إجراء") }; item { TodoPanel(todo, nav) } }
            if (late.isNotEmpty()) { item { Head("متأخرة عن موعد الوصول") }; items(late.size) { ShipCard(late[it], d, u) { nav.go("ship", late[it].str("code")) } } }
            if (waiting.isNotEmpty()) { item { Head("وصلت وتنتظر التسليم") }; items(waiting.size) { ShipCard(waiting[it], d, u) { nav.go("ship", waiting[it].str("code")) } } }
            if (transit.isNotEmpty()) { item { Head("قادمة") }; items(minOf(5, transit.size)) { ShipCard(transit[it], d, u) { nav.go("ship", transit[it].str("code")) } } }
            if (late.isEmpty() && waiting.isEmpty() && transit.isEmpty() && !d.refreshing) item { Empty("لا شحنات نشطة", if (u.can("ship")) "أنشئ شحنة من تبويب الشحنات" else "تظهر الشحنات هنا فور إنشائها") }
        }
    } }
}
@Composable private fun Count(n: Int, label: String, m: Modifier, hot: Boolean = false) = Column(m) { Text("$n", style = MaterialTheme.typography.headlineMedium, color = if (hot) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface); Muted(label) }

@Composable fun Entry(icon: ImageVector, title: String, sub: String, badge: Long, onClick: () -> Unit) = Panel(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); if (sub.isNotEmpty()) Muted(sub) }; if (badge > 0) Badge { Text("$badge") } }
}

/** روابط متجاورة في لوح واحد تحت عنوانها */
class Go(val icon: ImageVector, val title: String, val sub: String = "", val badge: Long = 0, val open: () -> Unit)
@Composable fun Links(title: String, list: List<Go>) {
    if (list.isEmpty()) return
    if (title.isNotEmpty()) Head(title)
    Panel(pad = 0) { list.forEachIndexed { i, x ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 54.dp), color = LocalSignals.current.line)
        Row(Modifier.fillMaxWidth().clickable(onClick = x.open).heightIn(min = 60.dp).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(x.icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(x.title, style = MaterialTheme.typography.titleSmall); if (x.sub.isNotEmpty()) Muted(x.sub) }; if (x.badge > 0) Badge { Text("${x.badge}") } }
    } }
}

@Composable fun MoreScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var out by remember { mutableStateOf(false) }; val tk = d.inbox.obj("tk"); var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    Page("المزيد") { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp), Arrangement.spacedBy(8.dp)) {
        SyncNote(model, d); Waiting(d, nav)
        Links("", buildList {
            if (u.can("ch")) add(Go(Icons.AutoMirrored.Outlined.Chat, "الدردشة", "محادثات الفريق", d.inbox.long("ch")) { nav.go("chats") })
            if (u.can("tk", "tkm")) add(Go(Icons.Outlined.TaskAlt, "المهام", "${tk.long("open")} مفتوحة", tk.long("over")) { nav.go("tasks") })
            if (u.can("cust", "inv", "rc", "ship")) add(Go(Icons.Outlined.Groups, "العملاء", "${d.customers.all.size} في الدليل") { nav.go("customers") })
        })
        Links("المحاسبة", buildList {
            if (u.can("rc", "deliver", "bal") && d.cod.isNotEmpty()) d.cod.values.count { cashOpen(it, d.receipts) }.let { n -> add(Go(Icons.Outlined.Payments, "تحصيلات التسليم", if (n == 0) "لا شيء للمتابعة" else counted(n, "تحصيل واحد للمتابعة", "تحصيلان للمتابعة", "تحصيلات للمتابعة", "تحصيلاً للمتابعة"), n.toLong()) { nav.go("cod") }) }
            if (u.can("inv", "rc", "cust", "bal", "cost", "audit")) add(Go(Icons.Outlined.QrCodeScanner, "التحقق من فاتورة مطبوعة", "بتصوير رمز QR") { nav.go("verify") })
            if (u.can("audit")) add(Go(Icons.Outlined.FactCheck, "فحص التطابق المحاسبي", "الفواتير مقابل الوصولات وتوزيعها") { nav.go("audit") })
            if (u.can("backup")) add(Go(Icons.Outlined.TableView, "ملفات للمحاسب", "الفواتير والوصولات والأرصدة والتكاليف في Excel") { nav.go("export") })
        })
        Links("الإدارة", buildList {
            if (u.can("users")) add(Go(Icons.Outlined.ManageAccounts, "المستخدمون", if (d.users.isEmpty()) "الحسابات والصلاحيات" else counted(d.users.size, "حساب واحد", "حسابان", "حسابات", "حساباً")) { nav.go("users") })
            if (u.can("users")) add(Go(Icons.Outlined.History, "سجل العمليات", "من عدّل ماذا ومتى") { nav.go("activity") })
            if (u.can("users")) add(Go(Icons.Outlined.BugReport, "سجل أخطاء النظام", "أخطاء الخادم والموقع والتطبيق") { nav.go("syslog") })
            add(Go(Icons.Outlined.Settings, "الإعدادات", if (u.can("settings")) "كلمة السر والعملات والطباعة والسياسة المحاسبية" else "كلمة السر") { nav.go("settings") })
            add(Go(Icons.Outlined.NetworkCheck, "فحص الاتصال", "هل يصل التطبيق إلى الخادم من هذه الشبكة") { check = true })
        })
        Head("الحساب")
        Panel { Text(u.name, style = MaterialTheme.typography.titleSmall); Muted(if (u.admin) "مدير" else "موظف"); Muted("آخر مزامنة ${if (d.syncedAt > 0) clock(d.syncedAt) else "لم تتم بعد"}"); Muted("إصدار التطبيق ${ltr(BuildConfig.VERSION_NAME)}") }
        OutlinedButton({ out = true }, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(16.dp))
    } }
    if (out) Confirm("تسجيل الخروج؟", (if (d.ops.isEmpty()) "" else "على هذا الجوال ${waitingText(d.ops.size)}. تبقى محفوظة فيه، وتُرسل عند دخولك منه من جديد.\n\n") + "تُمسح نسخة بيانات الشركة من هذا الجوال، وتبقى على الخادم كما هي.", "خروج", true, { out = false }) { model.signOut() }
}
