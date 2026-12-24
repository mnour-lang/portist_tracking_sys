package com.portist.app

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.portist.core.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel>()
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun attachBaseContext(c: Context) = super.attachBaseContext(Ui.wrap(c))
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); enableEdgeToEdge()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.poll() } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.user.collect { if (it != null && s == null && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
        setContent { PortistTheme { Root(model) } }
    }
    override fun onStart() { super.onStart(); visible = true }
    override fun onStop() { visible = false; super.onStop() }
    companion object { @Volatile var visible = false }
}

@Composable fun Root(model: AppModel) {
    val user by model.user.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { model.messages.collect { host.currentSnackbarData?.dismiss(); launch { host.showSnackbar(tr(it), duration = if (it.length > 60) SnackbarDuration.Long else SnackbarDuration.Short) } } }
    Scaffold(snackbarHost = { SnackbarHost(host, Modifier.imePadding().padding(bottom = 72.dp + messageLift)) { s -> Snackbar(s, Modifier.clickable(onClickLabel = tr("إخفاء الرسالة")) { s.dismiss() }) } }, contentWindowInsets = WindowInsets(0)) { p ->
        Box(Modifier.padding(p)) { val u = user; if (u == null) LoginScreen(model) else if (u.customer) PortalShell(model, u) else Shell(model, u) }
    }
}

data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val badge: Long = 0)
fun NavBackStackEntry.arg(k: String) = arguments?.getString(k)?.let(android.net.Uri::decode).orEmpty()
/** لمستان سريعتان على العنصر نفسه تفتحانه مرة واحدة، وصفحة من النوع نفسه لعنصر آخر تُفتح فوق الحالية ليعود إليها زر الرجوع */
fun NavController.go(vararg parts: String) {
    val to = parts.joinToString("/") { android.net.Uri.encode(it) }; val e = currentBackStackEntry
    val now = e?.destination?.route?.replace(Regex("\\{(\\w+)\\}")) { android.net.Uri.encode(e.arg(it.groupValues[1])) }
    if (now != to) navigate(to)
}

/** شريط الأقسام أسفل الشاشة: يظهر في صفحات الأقسام نفسها فقط */
@Composable fun BottomTabs(nav: NavController, tabs: List<Tab>) {
    val here = nav.currentBackStackEntryAsState().value?.destination?.route
    if (here in tabs.map { it.route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
        tabs.forEach { t -> NavigationBarItem(here == t.route, { nav.navigate(t.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } },
            { BadgedBox({ if (t.badge > 0) Badge { Text("${t.badge}") } }) { Icon(t.icon, null) } }, label = { Text(t.label, maxLines = 1) }) }
    }
}

@Composable fun Shell(model: AppModel, u: User) {
    val nav = rememberNavController(); val d by model.data.collectAsStateWithLifecycle()
    val finance = u.can("inv", "rc", "cust", "bal", "cost", "audit", "qt")
    val unread = d.inbox.long("ch") + d.inbox.long("men") + d.inbox.obj("tk").long("over")
    val tabs = buildList {
        add(Tab("home", "اليوم", Icons.Outlined.Today)); add(Tab("ships", "الشحنات", Icons.Outlined.DirectionsBoat))
        if (u.can("wh")) add(Tab("wh", "المستودع", Icons.Outlined.Warehouse))
        if (finance) add(Tab("money", "المالية", Icons.Outlined.ReceiptLong))
        add(Tab("more", "المزيد", Icons.Outlined.Menu, unread))
    }
    Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = { BottomTabs(nav, tabs) }) { p ->
        val back: () -> Unit = { nav.popBackStack() }
        NavHost(nav, "home", Modifier.padding(p).consumeWindowInsets(p)) {
            composable("home") { HomeScreen(model, d, u, nav) }
            composable("ships") { ShipsScreen(model, d, u, nav) }
            composable("wh") { WarehouseScreen(model, d, u, nav) }
            composable("money") { MoneyScreen(model, d, u, nav) }
            composable("more") { MoreScreen(model, d, u, nav) }
            composable("ship/{c}") { ShipScreen(model, d, u, it.arg("c"), nav) }
            composable("shipedit/{c}") { ShipEditScreen(model, d, it.arg("c"), nav) }
            composable("cargo/{c}/{id}") { CargoScreen(model, d, it.arg("c"), it.arg("id"), back) }
            composable("deliver/{c}/{id}") { DeliverScreen(model, d, u, it.arg("c"), it.arg("id"), back) }
            composable("photos/{ship}/{cid}/{t}") { PhotosScreen(model, d, u, it.arg("ship"), it.arg("cid"), it.arg("t"), back) }
            composable("load/{id}") { LoadScreen(model, d, u, it.arg("id"), nav) }
            composable("invoice/{c}") { InvoiceScreen(model, d, u, it.arg("c"), nav) }
            composable("invoiceedit/{k}") { InvoiceEditScreen(model, d, u, it.arg("k"), nav) }
            composable("quote/{id}") { QuoteScreen(model, d, u, it.arg("id"), nav) }
            composable("quoteedit/{id}") { QuoteEditScreen(model, d, it.arg("id"), nav) }
            composable("shipfin/{c}") { ShipFinScreen(model, d, u, it.arg("c"), nav) }
            composable("cost/{t}/{id}") { CostEditScreen(model, d, it.arg("t"), it.arg("id"), back) }
            composable("links") { LinksScreen(model, d, nav) }
            composable("search") { SearchScreen(d, u, nav) }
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
            composable("receiptedit/{k}") { ReceiptEditScreen(model, d, it.arg("k"), nav) }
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
    }
}
