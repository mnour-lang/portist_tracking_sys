package com.portist.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.navigation.NavController
import com.portist.core.*

/* الشريط العلوي في أقسام التطبيق واختصاراته، وما تفتحه: «إنشاء» و«ما يحتاج إجراء»، والسؤال قبل إغلاق التطبيق */

/** ما تحتاجه اختصارات الشريط. بوابة العميل بلا اختصارات، فقيمته فيها null */
class Desk(val nav: NavController, val user: User, val todo: Int, val chats: Int)
val LocalDesk = compositionLocalOf<Desk?> { null }

/** شعار الشركة على أبيض: الصورة فيها هامش واسع، فتُكبَّر داخل مربعها */
@Composable fun Logo(size: Dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(Color.White), Alignment.Center) { Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize().scale(1.5f)) }

@Composable fun MainBar(title: String, sub: String, actions: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    val desk = LocalDesk.current
    // على شاشة ضيقة يأخذ العنوان مكان الشعار
    if (desk == null || LocalConfiguration.current.screenWidthDp >= 380) { Logo(36.dp); Spacer(Modifier.width(10.dp)) }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // أسماء عملاء البوابة قد تطول فتُقصّ، أما التاريخ والأعداد فيصغر خطها ولا تُقصّ
        if (sub.isNotEmpty()) { val c = MaterialTheme.colorScheme.onSurfaceVariant; val s = MaterialTheme.typography.labelSmall; if (desk == null) Text(sub, color = c, style = s, maxLines = 1, overflow = TextOverflow.Ellipsis) else Figure(sub, s, c) }
    }
    actions(); if (desk != null) Shortcuts(desk)
}

@Composable private fun Shortcuts(x: Desk) {
    var make by rememberSaveable { mutableStateOf(false) }; val list = creations(x.user, x.nav)
    if (list.isNotEmpty()) BarIcon(Icons.Outlined.Add, "إنشاء جديد") { make = true }
    BarIcon(Icons.Outlined.Search, "بحث في كل السجلات") { x.nav.go("search") }
    BarIcon(Icons.Outlined.PendingActions, "ما يحتاج إجراء", x.todo) { x.nav.go("todo") }
    if (x.user.can("ch")) BarIcon(Icons.AutoMirrored.Outlined.Chat, "الدردشة", x.chats) { x.nav.go("chats") }
    if (make) Drawer("إنشاء جديد", { make = false }) { BoxWithConstraints { val fit = fitted(list.flatMap { tr(it.title).split(' ') }, MaterialTheme.typography.labelMedium, share(3, 16.dp)); Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { list.chunked(3).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        row.forEach { g -> Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { make = false; g.open() }.padding(4.dp, 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.large), Alignment.Center) { Icon(g.icon, null, tint = MaterialTheme.colorScheme.primary) }
            Text(g.title, style = fit, textAlign = TextAlign.Center, maxLines = 2)
        } }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    } } } } }
}

/** زر في الشريط، وعدده إن وُجد. الضغط المطوّل يُظهر اسمه */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun BarIcon(icon: ImageVector, label: String, count: Int = 0, onClick: () -> Unit) = TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(), { PlainTooltip { Text(label) } }, rememberTooltipState()) {
    Box(Modifier.size(48.dp).clickable(null, ripple(false, 24.dp), role = Role.Button, onClick = onClick), Alignment.Center) {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small), Alignment.Center) { Icon(icon, label, Modifier.size(22.dp), MaterialTheme.colorScheme.onSurface) }
        if (count > 0) Badge(Modifier.align(Alignment.TopEnd), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) { Text(if (count > 99) "+99" else "$count") }
    }
}

/** ما يستطيع هذا المستخدم إنشاءه */
private fun creations(u: User, nav: NavController) = buildList {
    if (u.can("ship")) add(Go(Icons.Outlined.DirectionsBoat, "شحنة جديدة") { nav.go("shipedit", "new") })
    if (u.can("wh")) add(Go(Icons.Outlined.Inventory2, "استلام حمولة") { nav.go("load", "new") })
    if (u.can("ship")) add(Go(Icons.Outlined.Place, "إشعار تسليم") { nav.go("noticeedit", "any", "-") })
    if (u.can("inv")) { add(Go(Icons.Outlined.Bolt, "فاتورة سريعة") { nav.go("quick", "inv") }); add(Go(Icons.AutoMirrored.Outlined.ReceiptLong, "فاتورة جديدة") { nav.go("invoiceedit", "new") }) }
    if (u.can("rc")) add(Go(Icons.Outlined.Payments, "وصل سريع") { nav.go("quick", "rc") })
    if (u.can("qt")) add(Go(Icons.Outlined.RequestQuote, "عرض سعر جديد") { nav.go("quoteedit", "new") })
    if (u.can("cost")) add(Go(Icons.Outlined.PriceChange, "تكلفة جديدة") { nav.go("cost", "any", "new") })
    if (u.can("cust")) add(Go(Icons.Outlined.PersonAdd, "عميل جديد") { nav.go("customeredit", "new") })
    if (u.can("tk", "tkm")) add(Go(Icons.Outlined.AddTask, "مهمة جديدة") { nav.go("task", "new") })
}

// ---------- ما يحتاج إجراء ----------
/** عدد ما ينتظر المستخدم: سجلات القوائم، ومهامه المتأخرة ومهام اليوم، والإشارات إليه، والحمولات المطلوب منه تسليمها */
fun waitingCount(list: Map<Todo, List<TodoItem>>, d: Data) = list.values.sumOf { it.size } + mine(d).sum() + toGive(d).size
private fun toGive(d: Data) = d.notices.filter { it.mine && it.open }
private fun mine(d: Data) = d.inbox.obj("tk").let { listOf(it.long("over").toInt(), it.long("today").toInt(), d.inbox.long("men").toInt()) }
private fun Todo.icon() = when (this) { Todo.SETTLE -> Icons.Outlined.Lock; Todo.CASH -> Icons.Outlined.Payments; Todo.UNBILLED -> Icons.AutoMirrored.Outlined.ReceiptLong; Todo.OVERDUE -> Icons.Outlined.EventBusy; Todo.DRAFT -> Icons.Outlined.EditNote; Todo.ARRIVED -> Icons.Outlined.Anchor; Todo.COSTS -> Icons.Outlined.Storefront; Todo.PAPERS -> Icons.Outlined.Description }
private const val SHOWN = 4

@Composable fun TodoScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val list = model.todo; var open by rememberSaveable { mutableStateOf(emptyList<Todo>()) }; val (over, now, men) = mine(d); val give = toGive(d)
    Page("ما يحتاج إجراء", { nav.popBackStack() }) { p -> Refresh(model, d) { LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SyncNote(model, d) }
        if (give.isNotEmpty()) item { Entry(Icons.Outlined.Place, "إشعارات التسليم", noticesText(give), give.size.toLong()) { if (give.size == 1) nav.go("notice", give[0].no) else nav.notices(u) } }
        if (over + now + men > 0) item { Entry(Icons.Outlined.TaskAlt, "مهامك", listOfNotNull("$over متأخرة".takeIf { over > 0 }, "$now لليوم".takeIf { now > 0 }, counted(men, "إشارة واحدة إليك", "إشارتان إليك", "إشارات إليك", "إشارة إليك").takeIf { men > 0 }).joinToString("، "), (over + now + men).toLong()) { nav.go("tasks") } }
        items(list.entries.toList(), { it.key.name }) { (t, l) -> val all = t in open
            Panel(pad = 0, foot = if (l.size > SHOWN && !all) listOf(Link("عرض الكل (${l.size})") { open = open + t }) else emptyList()) {
                Row(Modifier.fillMaxWidth().padding(16.dp, 14.dp, 16.dp, 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(t.icon()); Text(t.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag("${l.size}", if (t == Todo.OVERDUE || t == Todo.CASH) Tone.WAIT else Tone.PLAIN) }
                (if (all) l else l.take(SHOWN)).forEach { x -> Row(Modifier.fillMaxWidth().clickable { nav.fix(t, x.id) }.heightIn(min = 56.dp).padding(start = 68.dp, top = 6.dp, end = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(x.title, style = MaterialTheme.typography.titleSmall); if (x.sub.isNotEmpty()) Muted(x.sub) }; Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline)
                } }
                Spacer(Modifier.height(6.dp))
            } }
        if (list.isEmpty() && over + now + men == 0 && give.isEmpty() && !d.refreshing) item { Empty("لا شيء بانتظارك", "تظهر هنا الفواتير المتأخرة والحمولات بلا فاتورة والتحصيلات ومهامك", Icons.Outlined.TaskAlt) }
    } } }
}
/** الشاشة التي يُنجَز فيها المطلوب */
private fun NavController.fix(t: Todo, id: String) = when (t) { Todo.SETTLE -> go("settle", id); Todo.CASH -> go("cod"); Todo.OVERDUE, Todo.DRAFT -> go("invoice", id); Todo.COSTS -> go("shipfin", id); Todo.UNBILLED, Todo.ARRIVED -> go("ship", id); Todo.PAPERS -> go("attach", id.substringBefore('|'), id.substringAfter('|').ifEmpty { ALL }) }

// ---------- إغلاق التطبيق ----------
/** الرجوع من أول شاشة يسأل قبل أن يُغلق التطبيق. يُكتب قبل بقية الشاشة، فما فيها من رجوع يسبقه */
@Composable fun LeaveGuard(signedIn: Boolean, pending: Int) {
    val act = LocalActivity.current; var ask by rememberSaveable { mutableStateOf(false) }
    BackHandler { ask = true }
    if (ask) Confirm("إغلاق التطبيق؟", if (!signedIn) "لم تسجّل دخولك بعد." else if (pending == 0) { if (act == null || NotificationManagerCompat.from(act).areNotificationsEnabled()) "تبقى مسجّلاً، وتصلك الإشعارات كالمعتاد." else "تبقى مسجّلاً على هذا الجوال." } else "على هذا الجوال ${waitingText(pending)}. تبقى محفوظة فيه، وتُرسل وحدها عند عودة الشبكة.", "إغلاق", false, { ask = false }) { act?.finish() }
}
