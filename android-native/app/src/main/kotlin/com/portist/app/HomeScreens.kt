package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.portist.core.*

@Composable fun LoginScreen(model: AppModel) {
    var login by rememberSaveable { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var show by remember { mutableStateOf(false) }
    val busy = remember { mutableStateOf(false) }; val ready = login.isNotBlank() && pw.isNotEmpty() && !busy.value
    val d by model.data.collectAsStateWithLifecycle(); var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center) {
        Logo(84.dp); Spacer(Modifier.height(20.dp)); Text("Portist Lojistik", style = MaterialTheme.typography.headlineMedium); Text("ادخل بحسابك نفسه في الموقع", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(login, { login = it }, Modifier.fillMaxWidth().boxed(), label = { Text("اسم الدخول") }, singleLine = true, shape = MaterialTheme.shapes.medium, colors = boxes(), leadingIcon = { Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth().boxed(), label = { Text("كلمة السر") }, singleLine = true, shape = MaterialTheme.shapes.medium, colors = boxes(), leadingIcon = { Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { IconButton({ show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "إخفاء كلمة السر" else "إظهار كلمة السر", tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { if (ready) model.signIn(login, pw, busy) }))
        Spacer(Modifier.height(20.dp))
        Button({ model.signIn(login, pw, busy) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = ready, shape = MaterialTheme.shapes.medium) { Text(if (busy.value) "جارٍ الدخول…" else "دخول") }
        if (d.offline) TextButton({ check = true }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) { Text("فحص الاتصال") }
        LanguageChips(Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp))
    }; Messages(Modifier.align(Alignment.BottomCenter)) }
}

/** أعلى قائمة أول بنودها SyncNote: فارغ ما دام الاتصال قائماً، ومعه المسافة بين البنود */
val UNDER_NOTE = 4.dp
/** انقطع الوصول إلى الخادم: وقت ما هو معروض، وزر يقول ما المانع. وتبقى نافذة الفحص مفتوحة بعد عودة الاتصال */
@Composable fun SyncNote(model: AppModel, d: Data) {
    var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    if (d.offline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Tag("دون اتصال", Tone.WAIT); Spacer(Modifier.width(8.dp)); Muted(if (d.syncedAt > 0) "البيانات من آخر مزامنة ${clock(d.syncedAt)}" else "لا توجد بيانات محفوظة بعد", Modifier.weight(1f)); TextButton({ check = true }) { Text("فحص الاتصال") } }
}

private const val FIRST = 5
/** بطاقات التسليم في الشاشة الأولى: أكثر منها يدفع بقية اليوم إلى أسفل */
private const val GIVE = 3
/** اليوم والتاريخ بترتيب لغة الواجهة */
private fun dayName() = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern(when (Ui.lang) { "ar" -> "EEEE، d MMMM"; "tr" -> "d MMMM EEEE"; else -> "EEEE, d MMMM" }, Ui.locale))

@Composable fun HomeScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val t = today(); val ships = d.ships.values; val by = remember(d.ships) { ships.groupingBy(::stageOf).eachCount() }
    val late = ships.filter { isLate(it, t) }.sortedBy { it.str("eta") }
    val waiting = ships.filter { stageOf(it) in listOf(Stage.ARRIVED, Stage.CUSTOMS) }.sortedBy { it.str("eta") }
    val transit = ships.filter { stageOf(it) in listOf(Stage.LOADED, Stage.TRANSIT) && !isLate(it, t) }.sortedBy { it.str("eta").ifEmpty { "9" } }
    val stock = d.loads.values.filter { loadedIn(it, d.ships) == null }; val due = if (u.can("bal", "rc")) d.ledger.due(d.invoices.values) else emptyMap()
    val out = d.notices.filter { it.open }; val give = out.filter { it.mine }
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }; fun ships(f: String) { model.shipFilter = f; nav.tab("ships") }
    fun LazyListScope.group(title: String, l: List<Doc>) { if (l.isEmpty()) return; val all = title in open || l.size <= FIRST
        item(title) { Head(title, action = if (all) null else "عرض الكل (${l.size})") { open = open + title } }; items(if (all) l else l.take(FIRST), { it.str("code") }) { ShipCard(it) { nav.go("ship", it.str("code")) } } }
    Page("اليوم", sub = dayName()) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }; if (d.ops.isNotEmpty()) item { Waiting(d, nav) }
            // من عليه تسليم يبدأ يومه به
            if (give.isNotEmpty()) { item("give") { Head("المطلوب منك تسليمه", action = if (give.size > GIVE) "عرض الكل (${give.size})" else null) { nav.notices(u) } }; items(give.take(GIVE), { it.no }) { NoticeCard(it, nav) } }
            if (ships.isNotEmpty()) item { Pipeline(by, late.size, ::ships) }
            if (due.isNotEmpty() || u.can("wh")) item { Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                if (due.isNotEmpty()) Tile("المتبقي للتحصيل", Modifier.weight(1.3f), { nav.tab("money") }) { due.forEach { (c, v) -> Figure(money(v, c)) } }
                if (u.can("wh")) Tile("في المستودع", Modifier.weight(1f), { nav.tab("wh") }) { Figure(counted(stock.size, "حمولة واحدة", "حمولتان", "حمولات", "حمولة")); Muted("${qty(r3(stock.sumOf { it.num("cbm") }))} م³") }
            } }
            if (give.isEmpty() && out.isNotEmpty()) item { Entry(Icons.Outlined.Place, "إشعارات التسليم", noticesText(out), 0) { nav.notices(u) } }
            if (u.can("inv", "bal", "rc", "cost")) item { Entry(Icons.Outlined.Insights, "لوحة المؤشرات", "الإيرادات والتحصيل والذمم والأرباح", 0) { nav.go("dash") } }
            group("متأخرة عن موعد الوصول", late); group("وصلت وتنتظر التسليم", waiting); group("قادمة", transit)
            if (late.isEmpty() && waiting.isEmpty() && transit.isEmpty() && !d.refreshing) item { Empty("لا شحنات نشطة", if (u.can("ship")) "أنشئ شحنة من علامة + في الشريط العلوي" else "تظهر الشحنات هنا فور إنشائها", Icons.Outlined.DirectionsBoat) }
        }
    } }
}

private val STOPS = listOf(Stage.LOADED, Stage.TRANSIT, Stage.ARRIVED, Stage.CUSTOMS, Stage.SETTLING)
/** محطات الشحنات وعدد ما في كل محطة. لمس المحطة يفتح شحناتها */
@Composable private fun Pipeline(by: Map<Stage, Int>, late: Int, open: (String) -> Unit) = DeepPanel(pad = 0) { val s = LocalSignals.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("مسار الشحنات", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (late > 0) Row(Modifier.clip(MaterialTheme.shapes.small).clickable { open(LATE) }.heightIn(min = 48.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.size(8.dp).background(s.late, CircleShape)); Text("$late متأخرة", color = s.late, style = MaterialTheme.typography.titleSmall) }
    }
    // أسماء المحطات بخط واحد: أكبر مقاس يتسع لأطولها، فلا تنكسر كلمة مهما كانت اللغة وحجم خط الجوال
    val names = STOPS.map { x -> tr(x.label).let { if (it.length > 10) it.replaceFirst(' ', '\n') else it } }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp, 0.dp, 6.dp, 12.dp)) { val fit = fitted(names, MaterialTheme.typography.labelSmall, share(STOPS.size, 6.dp))
    Row { STOPS.forEachIndexed { i, st -> val n = by[st] ?: 0
        Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { open(st.key) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$n", color = if (n == 0) s.deepSub else s.onDeep, style = MaterialTheme.typography.headlineMedium)
            Box(Modifier.fillMaxWidth().height(22.dp), Alignment.Center) {
                Row(Modifier.fillMaxWidth().height(2.dp)) { Box(Modifier.weight(1f).fillMaxHeight().background(if (i == 0) Color.Transparent else s.deepLine)); Box(Modifier.weight(1f).fillMaxHeight().background(if (i == STOPS.lastIndex) Color.Transparent else s.deepLine)) }
                Box(Modifier.size(20.dp).background(s.deep, CircleShape)); if (n > 0) Box(Modifier.size(12.dp).background(s.mark, CircleShape)) else Box(Modifier.size(12.dp).border(2.dp, s.deepLine, CircleShape))
            }
            androidx.compose.material3.Text(names[i], color = s.deepSub, softWrap = false, textAlign = TextAlign.Center, style = fit)
        } } } }
}
@Composable private fun Tile(label: String, modifier: Modifier, open: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Panel(modifier.fillMaxHeight(), open) { Muted(label); Spacer(Modifier.height(2.dp)); content() }

@Composable fun Entry(icon: ImageVector, title: String, sub: String, badge: Long, onClick: () -> Unit) = Panel(pad = 0) { EntryRow(icon, title, sub, badge, onClick) }
/** سطر يفتح صفحة: أيقونته واسمه وما فيه الآن، وعدد ما ينتظر فيه */
@Composable private fun EntryRow(icon: ImageVector, title: String, sub: String, badge: Long, open: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 64.dp).padding(14.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Mark(icon, tint = MaterialTheme.colorScheme.primary); Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); if (sub.isNotEmpty()) Muted(sub) }
    if (badge > 0) Badge(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) { Text("$badge") }; Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline)
}

/** روابط متجاورة في لوح واحد تحت عنوانها */
class Go(val icon: ImageVector, val title: String, val sub: String = "", val badge: Long = 0, val open: () -> Unit)
@Composable fun Links(title: String, list: List<Go>) {
    if (list.isEmpty()) return
    if (title.isNotEmpty()) Head(title)
    Panel(pad = 0) { list.forEachIndexed { i, x -> if (i > 0) HorizontalDivider(Modifier.padding(start = 66.dp), color = LocalSignals.current.line); EntryRow(x.icon, x.title, x.sub, x.badge, x.open) } }
}

@Composable fun MoreScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var out by remember { mutableStateOf(false) }; val tk = d.inbox.obj("tk"); var check by rememberSaveable { mutableStateOf(false) }; if (check) CheckDrawer(model) { check = false }
    val ctx = LocalContext.current; var alerts by rememberSaveable { mutableStateOf(false) }; if (alerts) AlertsDrawer(model) { alerts = false }
    Page("المزيد", sub = "إصدار التطبيق ${ltr(BuildConfig.VERSION_NAME)}") { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 24.dp), Arrangement.spacedBy(10.dp)) {
        SyncNote(model, d); Waiting(d, nav)
        Panel { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Face(u.name, 48.dp); Column(Modifier.weight(1f)) { Text(u.name, style = MaterialTheme.typography.titleMedium); Muted(if (u.admin) "مدير" else "موظف"); Muted("آخر مزامنة ${if (d.syncedAt > 0) clock(d.syncedAt) else "لم تتم بعد"}") }
        } }
        Links("", buildList {
            if (u.can("ch")) add(Go(Icons.AutoMirrored.Outlined.Chat, "الدردشة", "محادثات الفريق", d.inbox.long("ch")) { nav.go("chats") })
            if (u.can("tk", "tkm")) add(Go(Icons.Outlined.TaskAlt, "المهام", "${tk.long("open")} مفتوحة", tk.long("over") + d.inbox.long("men")) { nav.go("tasks") })
            if (u.notices && !u.courier) add(Go(Icons.Outlined.Place, "إشعارات التسليم", noticesText(d.notices), d.unopened.toLong()) { nav.go("notices") })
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
            add(Go(Icons.Outlined.NotificationsActive, "التنبيهات", alertsNote(ctx)) { alerts = true })
            add(Go(Icons.Outlined.NetworkCheck, "فحص الاتصال", "هل يصل التطبيق إلى الخادم من هذه الشبكة") { check = true })
        })
        OutlinedButton({ out = true }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(20.dp), MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error) }
    } }
    if (out) Confirm("تسجيل الخروج؟", model.drafts.mine(u.id).let { n -> if (n == 0) "" else "على هذا الجوال ${counted(n, "مسودة واحدة لم تكتمل", "مسودتان لم تكتملا", "مسودات لم تكتمل", "مسودة لم تكتمل")}. تجدها عند دخولك منه من جديد.\n\n" } + (if (d.ops.isEmpty()) "" else "على هذا الجوال ${waitingText(d.ops.size)}. تبقى محفوظة فيه، وتُرسل عند دخولك منه من جديد.\n\n") + "تُمسح نسخة بيانات الشركة من هذا الجوال، وتبقى على الخادم كما هي.", "خروج", true, { out = false }) { model.signOut() }
}
