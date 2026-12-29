package com.portist.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.portist.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel>()
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    /** سياق الشاشة قبل تغليفه بلغة التطبيق: نظام الطباعة يرفض غيره («Can print only from an activity») */
    private var origin: Context? = null
    override fun attachBaseContext(c: Context) { origin = c; super.attachBaseContext(Ui.wrap(c)) }
    override fun getSystemService(name: String): Any? = (if (name == PRINT_SERVICE) origin else null)?.getSystemService(name) ?: super.getSystemService(name)
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); enableEdgeToEdge(); if (s == null) take(intent)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.poll() } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.user.collect { if (it != null && s == null && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
        setContent { PortistTheme { Root(model) } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    /** لُمس تنبيه على الجوال: تُفتح صفحته فور دخول صاحبه */
    private fun take(i: Intent) { i.getStringExtra(OPEN)?.let { model.open = it } }
    override fun onStart() { super.onStart(); visible = true }
    override fun onStop() { visible = false; super.onStop() }
    companion object { @Volatile var visible = false; const val OPEN = "open" }
}

@Composable fun Root(model: AppModel) {
    val user by model.user.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { model.messages.collect { host.currentSnackbarData?.dismiss(); launch { host.showSnackbar(tr(it), duration = if (it.length > 60) SnackbarDuration.Long else SnackbarDuration.Short) } } }
    CompositionLocalProvider(LocalMessages provides host) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box { val u = user; val d by model.data.collectAsStateWithLifecycle(); LeaveGuard(u != null, d.ops.size); if (u == null) LoginScreen(model) else if (u.customer) PortalShell(model, u) else Shell(model, u) }
    } }
}

/** on: الأيقونة ممتلئة حين يكون القسم مفتوحاً. count: ما لم يُفتح فيه بعد */
class Tab(val route: String, val label: String, val icon: ImageVector, val on: ImageVector, val count: Int = 0)
fun NavBackStackEntry.arg(k: String) = arguments?.getString(k)?.let(android.net.Uri::decode).orEmpty()
/** لمستان سريعتان على العنصر نفسه تفتحانه مرة واحدة، وصفحة من النوع نفسه لعنصر آخر تُفتح فوق الحالية ليعود إليها زر الرجوع */
fun NavController.go(vararg parts: String) {
    val to = parts.joinToString("/") { android.net.Uri.encode(it) }; val e = currentBackStackEntry
    val now = e?.destination?.route?.replace(Regex("\\{(\\w+)\\}")) { android.net.Uri.encode(e.arg(it.groupValues[1])) }
    if (now != to) navigate(to)
}

/** ينتقل إلى قسم كما يفعل شريط الأقسام: يعود إليه كما تُرك، والرجوع منه إلى القسم الأول */
fun NavController.tab(route: String) = navigate(route) { popUpTo(graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }

/** شريط الأقسام أسفل الشاشة: يظهر في صفحات الأقسام نفسها فقط، ويختفي أثناء الكتابة فتبقى المساحة للنتائج */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun BottomTabs(nav: NavController, tabs: List<Tab>) {
    val here = nav.currentBackStackEntryAsState().value?.destination?.route
    if (here in tabs.map { it.route } && !WindowInsets.isImeVisible) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Column {
        HorizontalDivider(color = LocalSignals.current.line)
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 4.dp)) { val fit = fitted(tabs.map { tr(it.label) }, MaterialTheme.typography.labelSmall, share(tabs.size, 6.dp))
        Row(Modifier.fillMaxWidth().selectableGroup()) { tabs.forEach { t -> val on = here == t.route; val c = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).selectable(on, role = Role.Tab) { nav.tab(t.route) }.heightIn(min = 64.dp).padding(vertical = 6.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp, 30.dp).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape), Alignment.Center) { Icon(if (on) t.on else t.icon, null, tint = c); if (t.count > 0) Badge(Modifier.align(Alignment.TopEnd), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) { Text(if (t.count > 99) "+99" else "${t.count}") } }
                Text(t.label, color = c, style = fit, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } } } }
    } }
}

@Composable fun Shell(model: AppModel, u: User) {
    val nav = rememberNavController(); val d by model.data.collectAsStateWithLifecycle()
    val finance = u.can(*FINANCE)
    val tabs = buildList {
        add(Tab("home", "اليوم", Icons.Outlined.Today, Icons.Filled.Today)); add(Tab("ships", "الشحنات", Icons.Outlined.DirectionsBoat, Icons.Filled.DirectionsBoat))
        if (u.courier) add(Tab("notices", "التسليم", Icons.Outlined.Place, Icons.Filled.Place, d.unopened))
        if (u.can("wh")) add(Tab("wh", "المستودع", Icons.Outlined.Warehouse, Icons.Filled.Warehouse))
        if (finance) add(Tab("money", "المالية", Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong))
        add(Tab("more", "المزيد", Icons.Outlined.GridView, Icons.Filled.GridView))
    }
    // العدد على أيقونة «ما يحتاج إجراء» يظهر في كل الأقسام، فيُحسب هنا لا في صفحته
    LaunchedEffect(d.ships, d.invoices, d.receipts, d.cod, d.missing, d.loads, u) { model.todo = withContext(Dispatchers.Default) { todo(u, d.ships.values, d.ledger, d.cod.values, d.receipts, today(), d.missing, d.loads) } }
    CompositionLocalProvider(LocalDesk provides Desk(nav, u, waitingCount(model.todo, d), d.inbox.long("ch").toInt())) { Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = { BottomTabs(nav, tabs) }) { p ->
        val back: () -> Unit = { nav.popBackStack() }
        Pages(nav, "home", tabs, Modifier.padding(p).consumeWindowInsets(p)) {
            composable("home") { HomeScreen(model, d, u, nav) }
            composable("ships") { ShipsScreen(model, d, u, nav) }
            composable("wh") { WarehouseScreen(model, d, u, nav) }
            composable("money") { MoneyScreen(model, d, u, nav) }
            composable("notices") { NoticesScreen(model, d, u, nav) }
            composable("notice/{no}") { NoticeScreen(model, d, u, it.arg("no"), nav) }
            composable("noticeedit/{ship}/{cid}") { NoticeEditScreen(model, d, u, it.arg("ship"), it.arg("cid"), nav) }
            composable("more") { MoreScreen(model, d, u, nav) }
            composable("ship/{c}") { ShipScreen(model, d, u, it.arg("c"), nav) }
            composable("shipedit/{c}") { ShipEditScreen(model, d, it.arg("c"), nav) }
            composable("cargo/{c}/{id}") { CargoScreen(model, d, it.arg("c"), it.arg("id"), back) }
            composable("deliver/{c}/{id}") { DeliverScreen(model, d, u, it.arg("c"), it.arg("id"), back) }
            composable("photos/{ship}/{cid}/{t}") { val s = it.arg("ship"); val c = it.arg("cid"); PhotosScreen(model, d, u, s, c, it.arg("t"), back, if (holders(d, s, c).any { h -> u.seesAttachments(h.stock) }) ({ nav.go("attach", s, c) }) else null) }
            composable("attach/{ship}/{cid}") { AttachScreen(model, d, u, it.arg("ship"), it.arg("cid"), nav) }
            composable("attachnew/{ship}/{cid}/{k}") { AttachFormScreen(model, d, u, it.arg("ship"), it.arg("cid"), it.arg("k"), "", back) }
            composable("attachedit/{ship}/{cid}/{id}") { AttachFormScreen(model, d, u, it.arg("ship"), it.arg("cid"), "", it.arg("id"), back) }
            composable("load/{id}") { LoadScreen(model, d, u, it.arg("id"), nav) }
            composable("invoice/{c}") { InvoiceScreen(model, d, u, it.arg("c"), nav) }
            composable("invoiceedit/{k}") { InvoiceEditScreen(model, d, u, it.arg("k"), nav) }
            composable("quote/{id}") { QuoteScreen(model, d, u, it.arg("id"), nav) }
            composable("quoteedit/{id}") { QuoteEditScreen(model, d, it.arg("id"), nav) }
            composable("shipfin/{c}") { ShipFinScreen(model, d, u, it.arg("c"), nav) }
            composable("cost/{t}/{id}") { CostEditScreen(model, d, it.arg("t"), it.arg("id"), back) }
            composable("links") { LinksScreen(model, d, nav) }
            composable("search") { SearchScreen(d, u, nav) }
            composable("todo") { TodoScreen(model, d, u, nav) }
            composable("quick/{k}") { QuickScreen(model, d, u, it.arg("k"), nav) }
            composable("verify") { VerifyScreen(model, nav) }
            composable("settle/{c}") { SettleScreen(model, d, u, it.arg("c"), nav) }
            composable("users") { UsersScreen(model, d, u, nav) }
            composable("user/{id}") { UserEditScreen(model, d, u, it.arg("id"), back) }
            composable("activity") { ActivityScreen(model, back) }
            composable("settings") { SettingsScreen(model, d, u, nav) }
            composable("password") { PasswordScreen(model, back) }
            composable("currencies") { CurrenciesScreen(model, d, back) }
            composable("backups") { BackupsScreen(model, u, nav) }
            composable("reset") { ResetScreen(model, d, back) }
            composable("syslog") { SystemLogScreen(model, back) }
            composable("receipt/{c}") { ReceiptScreen(model, d, u, it.arg("c"), nav) }
            composable("receiptedit/{k}") { ReceiptEditScreen(model, d, u, it.arg("k"), nav) }
            composable("dash") { DashScreen(model, d, u, nav) }
            composable("audit") { AuditScreen(model, d, nav) }
            composable("export") { ExportScreen(model, d, u, back) }
            composable("cod") { CollectionsScreen(model, d, u, nav) }
            composable("customers") { CustomersScreen(model, d, u, nav) }
            composable("customer/{id}") { CustomerScreen(model, d, u, it.arg("id"), nav) }
            composable("customeredit/{id}") { CustomerEditScreen(model, d, it.arg("id"), back) }
            composable("paper/{k}/{id}/{s}") { PaperScreen(model, d, it.arg("k"), it.arg("id"), it.arg("s"), back) }
            composable("outbox") { OutboxScreen(model, d, nav) }
            composable("tasks") { TasksScreen(model, d, u, nav) }
            composable("task/{id}") { TaskScreen(model, d, u, it.arg("id"), nav) }
            composable("rules") { RulesScreen(model, back) }
            composable("comments/{t}/{id}/{n}") { CommentsScreen(model, d, u, it.arg("t"), it.arg("id"), it.arg("n"), nav) }
            composable("chats") { ChatsScreen(model, u, nav) }
            composable("chat/{id}/{n}") { ChatScreen(model, d, u, it.arg("id"), it.arg("n"), nav) }
        }
        model.after?.let { AfterSheet(model, it, nav) }; if (model.issued.isNotEmpty()) IssuedSheet(model, d, u, model.issued, nav)
        LaunchedEffect(model.open) { model.open?.let { model.open = null; if (it == "notices") nav.notices(u) else nav.go(*it.split('/').toTypedArray()) } }
    } }
}

/** الانتقال بين الأقسام تلاشٍ قصير، وفتح صفحة ينزلق من جهة القراءة ويعود إليها */
@Composable fun Pages(nav: NavHostController, start: String, tabs: List<Tab>, modifier: Modifier, build: NavGraphBuilder.() -> Unit) {
    fun AnimatedContentTransitionScope<NavBackStackEntry>.flat() = tabs.map { it.route }.let { initialState.destination.route in it && targetState.destination.route in it }
    NavHost(nav, start, modifier,
        enterTransition = { if (flat()) fadeIn(tween(120)) else fadeIn(tween(200)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(240)) { it / 10 } }, exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(if (flat()) 120 else 200)) }, popExitTransition = { if (flat()) fadeOut(tween(120)) else fadeOut(tween(160)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(200)) { it / 10 } }, builder = build)
}
