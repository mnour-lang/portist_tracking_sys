package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

/* إشعارات التسليم: قائمة موظف التسليم ومن يتابعه، وصفحة الإشعار، ونموذج إصداره، وما يُرسل بعد الإصدار. قواعدها ونصوصها في core/DeliveryNotices.kt */

fun tone(n: DeliveryNotice) = when (n.reach) { NoticeStep.NEW, NoticeStep.PART -> Tone.WAIT; NoticeStep.SEEN -> if (n.mine) Tone.WAIT else Tone.PLAIN; NoticeStep.DONE -> Tone.DONE; NoticeStep.CALLED, NoticeStep.VOID -> Tone.PLAIN }
fun tone(s: Settled) = when (s) { Settled.PAID -> Tone.DONE; Settled.UNPAID -> Tone.BAD; Settled.PART, Settled.NONE -> Tone.WAIT }
/** يرى الإشعارات: من تُرسل إليه، ومن يصدرها، ومن يتابع التحصيل */
val User.notices get() = can("ship", "deliver", "bal")
/** موظف التسليم يجدها قسماً في الشريط السفلي ما دام فيه مكان */
val User.courier get() = can("deliver") && !(can("wh") && can(*FINANCE))
val FINANCE = arrayOf("inv", "rc", "cust", "bal", "cost", "audit", "qt")
fun NavController.notices(u: User) = if (u.courier) tab("notices") else go("notices")
/** ما ينتظر منها في سطر واحد */
fun noticesText(l: List<DeliveryNotice>): String { val n = l.count { it.open }; val new = l.count { it.fresh }; if (n == 0) return "لا شيء بانتظار التسليم"
    return counted(n, "إشعار واحد بانتظار التسليم", "إشعاران بانتظار التسليم", "إشعارات بانتظار التسليم", "إشعاراً بانتظار التسليم") + if (new == 0) "" else if (n == 1) "، لم يُفتح بعد" else if (n == 2) "، لم يُفتح منهما $new" else "، لم يُفتح منها $new" }
/** ما أُرسل إليّ ولم أفتحه */
val Data.unopened get() = notices.count { it.mine && it.fresh }

fun newsText(n: Int) = counted(n, "تحديث واحد في إشعارات التسليم", "تحديثان في إشعارات التسليم", "تحديثات في إشعارات التسليم", "تحديثاً في إشعارات التسليم")
/** إشعار الحمولة الذي لم ينتهِ */
fun Data.notice(ship: String, cargo: String) = notices.firstOrNull { it.open && it.ship == ship && it.cid == cargo }

@OptIn(ExperimentalLayoutApi::class)
@Composable fun NoticeCard(n: DeliveryNotice, nav: NavController) { val ctx = LocalContext.current; val c = n.cargo
    Panel(onClick = { nav.go("notice", n.no) }) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(n.who.ifEmpty { ltr(n.no) }, style = MaterialTheme.typography.titleMedium); Muted(if (c == null) n.why() else n.address.let { if (it.isEmpty()) "العنوان غير مسجَّل" else own(it) }) }
            if (n.mine && n.open && n.phone.isNotEmpty()) Tool(Icons.Outlined.Call, "اتصال بـ ${own(n.who)}", 48.dp) { dial(ctx, n.phone) }
        }
        if (c != null) Muted(listOf(if (c.str("rcN").isBlank()) "" else own(c.str("cust")), own(c.str("goods")), packsText(c.num(if (n.open) "left" else "pk")), ltr(n.ship)).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.padding(top = 4.dp))
        FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { Tag(n.status, tone(n)); n.due?.let { Tag(it.state.label, tone(it.state)); if (it.leftText().isNotEmpty()) Tag("المتبقي ${it.leftText()}") } }
        Muted("${ltr(n.no)} · ${if (n.mine) "من ${own(n.byName)}" else "مع ${own(n.toName)}"} · ${clock(n.at)}", Modifier.padding(top = 8.dp))
    }
}

private const val ME = "me"
private fun person(n: DeliveryNotice) = if (n.mine) ME else n.toId.ifEmpty { "x:" + norm(n.toName) }
@Composable fun NoticesScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; var f by rememberSaveable { mutableStateOf("open") }; var who by rememberSaveable { mutableStateOf("") }; val k = norm(q); val all = d.notices
    val people = remember(all) { all.associate { person(it) to if (it.mine) "إشعاراتي" else own(it.toName) } }; val at = who.takeIf { it in people }.orEmpty()
    val found = remember(all, k, at) { all.filter { n -> (at.isEmpty() || person(n) == at) && (k.isEmpty() || norm(listOf(n.no, n.ship, n.toName, n.who, n.phone, n.address, n.cargo?.str("cust"), n.cargo?.str("goods"), n.cargo?.str("wcode")).joinToString(" ")).contains(k)) } }
    val shelf = { s: String -> found.filter { if (s == "open") it.open else it.reach.key == s } }; val list = shelf(f)
    Page("إشعارات التسليم", if (u.courier) null else ({ nav.popBackStack(); Unit }), sub = noticesText(all), fab = { if (u.can("ship")) Fab("إشعار تسليم") { nav.go("noticeedit", "any", "-") } }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }; if (d.ops.isNotEmpty()) item { Waiting(d, nav) }
            if (all.size > 5) item { SearchBox(q, { q = it }, "مستلم أو عميل أو رقم شحنة") }
            item { Chips(listOf(Triple("open", "بانتظار التسليم", shelf("open").size as Int?), Triple("done", "سُلّمت", shelf("done").size), Triple("void", "ملغاة", shelf("void").size)), f) { f = it } }
            if (people.size > 1) item { Chips(listOf(Triple("", "كل الموظفين", null as Int?)) + people.map { Triple(it.key, it.value, null) }, at) { who = it } }
            items(list, { it.no }) { NoticeCard(it, nav) }
            if (list.isEmpty() && !d.refreshing) item { if (all.isNotEmpty()) Empty("لا إشعارات في هذه القائمة", if (k.isEmpty()) "تنتقل الإشعارات بين القوائم وحدها مع كل تسليم" else "جرّب كلمة أخرى", Icons.Outlined.Place)
                else Empty("لا إشعارات تسليم", if (u.can("ship")) "أصدر إشعاراً لكل حمولة وصلت، فيصل موظف التسليم ليتواصل مع المستلم ويسلّمه" else "تظهر هنا الحمولات المطلوب منك تسليمها", Icons.Outlined.Place) }
        }
    } }
}

/** الحالة المالية النهائية: تظهر دائماً، ومعها المبالغ إن سمح بها من أصدر الإشعار */
@Composable fun FinalPanel(x: FinalDue, brief: Boolean = false) { val s = LocalSignals.current; val c = MaterialTheme.colorScheme; val left = x.leftText()
    val (bg, fg) = when (tone(x.state)) { Tone.DONE -> s.doneBg to s.done; Tone.BAD -> c.error.copy(alpha = .1f) to c.error; else -> s.waitBg to s.wait }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(bg).padding(16.dp, 14.dp), Arrangement.spacedBy(4.dp)) {
        Muted("الحالة المالية النهائية"); Text(x.state.label, color = fg, style = MaterialTheme.typography.titleLarge)
        if (x.state == Settled.NONE) Text("راجع الإدارة قبل التسليم", style = MaterialTheme.typography.bodyMedium)
        if (left.isNotEmpty()) Text("المتبقي للتحصيل $left", style = MaterialTheme.typography.titleMedium)
        if (!brief && (x.amounts || x.lines.size > 1)) x.lines.forEach { l -> HorizontalDivider(Modifier.padding(vertical = 6.dp), color = fg.copy(alpha = .25f))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Text(l.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(l.state.label, color = fg, style = MaterialTheme.typography.titleSmall) }
            l.total?.let { Muted("${money(it, l.cur)}، دُفع منها ${money(l.paid, l.cur)}") } }
        if (!brief) Muted("كما في النظام ${clock(x.at)}، وتتحدّث مع كل دفعة", Modifier.padding(top = 4.dp))
    }
}

/** إكمال بيانات المستلم دون مغادرة ما فُتح منه، وتُحفظ في الحمولة وعند العميل كما في نموذجها */
@Composable private fun ReceiverSheet(model: AppModel, d: Data, sh: Doc, c: Doc, close: () -> Unit) { val busy = remember { mutableStateOf(false) }; var x by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(c) }
    Sheet("بيانات المستلم", { if (!busy.value) close() }, "حفظ", x.str("rcN").isNotBlank() && !busy.value, { model.act(busy) {
        model.putShip(model.api.saveCargo(sh, x)); model.api.rememberReceiver(x.str("cust"), Receiver(x.str("rcN"), x.str("rcP"), x.str("rcC"), x.str("rcA"))); close(); model.say("حُفظت بيانات المستلم"); model.sync() } }) {
        Muted(listOf(own(c.str("cust")), own(c.str("goods"))).filter { it.isNotEmpty() }.joinToString(" · ")); ReceiverFields(x, d.customers.find(c.str("cust")), d) { x = it }
    }
}

/** إرسال الإشعار إلى موظفه على واتساب: إلى رقمه إن كُتب، وإلا اختار المرسل المحادثة */
@Composable private fun ToAgent(model: AppModel, d: Data, u: User, n: DeliveryNotice, done: () -> Unit) { val text = remember(n) { noticeMessage(n, ::tr) }
    if (n.toPhone.any(Char::isDigit)) ToChat(model, d, u, remember(n) { Talk(n.toName, n.toPhone, text) }, done) else ToWhatsApp(model, remember(n) { Parcel0(emptyList(), "text/plain", text) }, done)
}

@Composable fun NoticeScreen(model: AppModel, d: Data, u: User, no: String, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; var one by remember { mutableStateOf<DeliveryNotice?>(null) }; val n = d.notices.firstOrNull { it.no == no } ?: one; val ctx = LocalContext.current
    // وصل للتو من تنبيه الجوال، أو مضى عليه أكثر مما تجمعه القائمة
    val wait = loading(model, no) { if (model.data.value.notices.none { it.no == no }) one = model.api.notice(no) }
    var talk by remember { mutableStateOf<Talk?>(null) }; var send by remember { mutableStateOf(false) }; var call by remember { mutableStateOf(false) }; var drop by remember { mutableStateOf(false) }; var fill by remember { mutableStateOf(false) }
    LaunchedEffect(n?.no, n?.at) { n?.let(model::opened) }
    val sh = n?.let { d.ships[it.ship] }; val c = n?.cargo; val open = n?.open == true && c != null; val mg = u.can("ship"); val me = n?.mine == true
    val said = d.ops.any { it.kind == FieldOp.Kind.CALL && it.waiting && it.args.str("no") == no }; val canCall = open && !said && (me || (mg && n!!.toId.isEmpty())) && n!!.reach != NoticeStep.CALLED; val canGive = open && u.can("deliver") && (me || mg) && sh != null
    // الأول هو الخطوة التالية: ممتلئ، وما بعده بحدّ. وبعد أول تواصل تكون الخطوة التالية هي التسليم
    val called = n?.d?.get("call") is Doc; val phoned: Pair<String, () -> Unit>? = if (canCall) "تم التواصل" to { call = true } else null
    val acts = listOfNotNull<Pair<String, () -> Unit>>(if (open && mg && !me) "واتساب للموظف" to { send = true } else null, if (called) null else phoned, if (canGive) "تسجيل التسليم" to { nav.go("deliver", n!!.ship, n.cid) } else null, if (called) phoned else null)
    Page("إشعار تسليم", { nav.popBackStack() }, sub = ltr(no), busy = busy.value, loading = wait, actions = {
        if (n != null) IconButton({ nav.go("paper", "notice", no, "-") }) { Icon(Icons.Outlined.Print, "طباعة إشعار التسليم") }
        if (n != null) MenuButton("خيارات الإشعار", listOfNotNull(copyLink(model, "notice", no), if (open && mg) Triple("تعديل أو تغيير الموظف", false) { nav.go("noticeedit", n.ship, n.cid) } else null, if (open && mg && me) Triple("إرسال نص الإشعار عبر واتساب", false) { send = true } else null, if (open && mg) Triple("إلغاء إشعار التسليم", true) { drop = true } else null))
    }, bottom = { if (acts.isNotEmpty()) Dock { val m = MaterialTheme.shapes.medium
        Pair2 { val half = Modifier.weight(1f).heightIn(min = 52.dp); acts.take(2).forEachIndexed { i, (t, go) -> if (i == 0) Button(go, half, !busy.value, m) { Text(t) } else OutlinedButton(go, half, !busy.value, m) { Text(t) } } }
        acts.drop(2).forEach { (t, go) -> OutlinedButton(go, Modifier.fillMaxWidth().heightIn(min = 48.dp), !busy.value, m) { Text(t) } } } }) { p ->
        if (n == null) { if (!wait) Box(Modifier.padding(p)) { Empty("الإشعار غير موجود", "ربما أُرسل إلى موظف آخر", Icons.Outlined.Place) }; return@Page }
        Column(Modifier.fillMaxSize().padding(p).verticalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 32.dp), Arrangement.spacedBy(10.dp)) {
            SyncNote(model, d); if (said) Panel(pad = 14) { Pending("التواصل مع المستلم بانتظار الإرسال") }
            if (n.reach.ended) Notice(if (n.reach == NoticeStep.DONE) "سُلّمت الحمولة" else "أُلغي إشعار التسليم", listOf(if (n.reach == NoticeStep.DONE) n.d.obj("dl").let { x -> listOf(ltr(x.str("no")), ltr(x.str("date"))).filter { it.isNotEmpty() }.joinToString(" · ") } else n.why()).map { it.ifEmpty { "لا يحتاج أي إجراء" } }, good = n.reach == NoticeStep.DONE)
            if (c != null) DeepPanel { val s = LocalSignals.current; val miss = sh != null && open && mg && !posted(sh) && missingFor(c).isNotEmpty()
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text("المستلم", Modifier.weight(1f), color = s.deepSub, style = MaterialTheme.typography.bodySmall); DeepTag(n.status) }
                Text(c.str("rcN").ifEmpty { "الاسم غير مسجَّل" }, Modifier.padding(top = 4.dp), color = if (c.str("rcN").isEmpty()) s.late else s.onDeep, style = MaterialTheme.typography.headlineMedium)
                Text(if (n.phone.isEmpty()) "الهاتف غير مسجَّل" else ltr(n.phone), Modifier.padding(top = 4.dp), color = if (n.phone.isEmpty()) s.late else s.onDeep, style = MaterialTheme.typography.titleMedium)
                Text(if (n.address.isEmpty()) "العنوان غير مسجَّل" else own(n.address), color = if (n.address.isEmpty()) s.late else s.deepSub, style = MaterialTheme.typography.bodyMedium)
                if (n.phone.isNotEmpty() && open) Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { val half = Modifier.weight(1f).heightIn(min = 48.dp); val tight = PaddingValues(8.dp)   // «واتساب» كلمة واحدة لا تنكسر مع الخط الكبير
                    Button({ dial(ctx, n.phone) }, half, shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.buttonColors(s.mark, s.deep), contentPadding = tight) { Icon(Icons.Outlined.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("اتصال") }
                    Button({ talk = Talk(n.who, n.phone, noticeHello(n, u.name, Ui.lang)) }, half, shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.buttonColors(s.deepLine, s.onDeep), contentPadding = tight) { Icon(PhoneChat, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("واتساب") } }
                if (miss) TextButton({ fill = true }, Modifier.padding(top = 6.dp), colors = ButtonDefaults.textButtonColors(contentColor = s.mark)) { Text("أكمل بيانات المستلم") }
            }
            if (n.note.isNotEmpty()) Panel(pad = 14) { Muted("ملاحظة لموظف التسليم"); Text(own(n.note), style = MaterialTheme.typography.titleSmall) }
            n.due?.let { FinalPanel(it) }
            if (c != null && n.head != null) { val h = n.head!!; Panel(foot = listOfNotNull(if (u.can("ship", "deliver", "cost", "inv", "wh")) Link("صور البضاعة") { nav.go("photos", n.ship, n.cid, c.str("cust").ifEmpty { "حمولة" }) } else null, if (sh != null) Link("فتح الشحنة") { nav.go("ship", n.ship) } else null)) {
                Facts("العميل" to own(c.str("cust")), "البضاعة" to own(c.str("goods")), (if (n.reach == NoticeStep.DONE) "الطرود" to packsText(c.num("pk")) else "الطرود للتسليم" to if (c.num("got") > 0) ofPacks(c.num("left"), c.num("pk")) else packsText(c.num("left"))), "الحجم" to if (c.num("cbm") > 0) "${qty(c.num("cbm"))} م³" else "", "الوزن" to if (c.num("kg") > 0) "${qty(c.num("kg"))} كغ" else "", "كود الحمولة" to ltr(c.str("wcode")), "ملاحظات الحمولة" to own(c.str("nt")),
                    "الشحنة" to ltr(n.ship), "حالة الشحنة" to Stage.of(h.str("st")).label, (if (h.str("ar").isEmpty()) "الوصول المتوقع" to ltr(h.str("eta")) else "تاريخ الوصول" to ltr(h.str("ar"))), "الحاوية" to ltr(h.str("cont")), "البوليصة" to ltr(h.str("bl"))) } }
            Steps(n)
        }
    }
    talk?.let { ToChat(model, d, u, it) { talk = null } }
    if (send && n != null) ToAgent(model, d, u, n) { send = false }
    if (fill && sh != null && c != null) cargoOf(sh).firstOrNull { it.str("id") == n.cid }?.let { ReceiverSheet(model, d, sh, it) { fill = false } }
    if (call && n != null) { var note by rememberSaveable { mutableStateOf("") }; Sheet("تم التواصل مع المستلم", { if (!busy.value) call = false }, "حفظ", !busy.value, { model.act(busy) { val r = model.outbox.submit(FieldOp.call(u, n, note)); call = false; if (r == null) model.say(LATER) else { r.notice?.let(model::putNotice); model.say("سُجّل التواصل مع المستلم") } } }) { Field("الموعد المتفق عليه أو ملاحظة", note, { note = it }); Muted(if (n.by == u.id || n.byName.isBlank()) "اختياري، ويظهر في صفحة الإشعار." else "اختياري، ويصل إلى ${own(n.byName)}.") } }
    if (drop && n != null) { var why by rememberSaveable { mutableStateOf("") }; Sheet("إلغاء إشعار التسليم ${ltr(no)}", { if (!busy.value) drop = false }, "إلغاء إشعار التسليم", !busy.value, { model.act(busy) { model.putNotice(model.api.cancelNotice(no, why)); drop = false; model.say("أُلغي إشعار التسليم"); model.sync() } }) { Muted("تبقى الحمولة في شحنتها كما هي، ويمكن إصدار إشعار جديد لها."); Field("سبب الإلغاء", why, { why = it }) } }
}

/** خطوات الإشعار بأوقاتها: متى صدر، ومتى فُتح، وماذا قال المستلم، وماذا سُلّم */
@Composable private fun Steps(n: DeliveryNotice) = Panel { Title("متابعة الإشعار"); val c = n.cargo; val call = n.d["call"] as? Doc; val dl = n.d.obj("dl"); val seen = n.d.long("seen"); val end = n.d.obj("void")
    val l = buildList<Triple<String, String, Boolean>> {
        add(Triple(if (n.mine) "أُرسل إليك" else "أُرسل إلى ${own(n.toName)}", listOf(clock(n.at), if (n.byName.isEmpty()) "" else own(n.byName)).filter { it.isNotEmpty() }.joinToString("، "), true))
        // من لا حساب له يصله على واتساب، فلا يُعرف متى فتحه
        if (n.toId.isNotEmpty() && (n.open || seen > 0)) add(Triple(if (seen > 0) "اطّلع عليه الموظف" else "لم يُفتح بعد", if (seen > 0) clock(seen) else "", seen > 0))
        if (call != null) add(Triple("تم التواصل مع المستلم", listOf(clock(call.long("ts")), own(call.str("by")), own(call.str("note"))).filter { it.isNotEmpty() }.joinToString("، "), true)) else if (n.open) add(Triple("التواصل مع المستلم", "", false))
        if (n.reach == NoticeStep.VOID) add(Triple("أُلغي إشعار التسليم", listOf(if (end.long("ts") > 0) clock(end.long("ts")) else "", own(end.str("byn"))).filter { it.isNotEmpty() }.joinToString("، "), true))
        else if (c != null) add(Triple(if (n.reach == NoticeStep.DONE) "سُلّمت" else if (c.num("got") > 0) "سُلّم ${ofPacks(c.num("got"), c.num("pk"))}" else "التسليم", listOf(ltr(dl.str("no")), ltr(dl.str("date")), own(dl.str("by"))).filter { it.isNotEmpty() }.joinToString("، "), n.reach == NoticeStep.DONE))
    }
    l.forEachIndexed { i, (t, sub, ok) -> val on = MaterialTheme.colorScheme.primary; val off = MaterialTheme.colorScheme.outline
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.width(14.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) { Spacer(Modifier.height(6.dp)); if (ok) Box(Modifier.size(12.dp).background(on, CircleShape)) else Box(Modifier.size(12.dp).border(2.dp, off, CircleShape)); if (i < l.lastIndex) Box(Modifier.width(2.dp).weight(1f).background(if (l[i + 1].third) on else LocalSignals.current.line)) }
            Column(Modifier.weight(1f).padding(bottom = if (i < l.lastIndex) 14.dp else 0.dp)) { Text(t, color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall); if (sub.isNotEmpty()) Muted(sub) }
        } }
}

// ---------- الإصدار ----------
private const val OTHER = "x"
/** ship0: الشحنة أو any ليختارها، وcid: حمولة بعينها أو «-» لكل ما لم يُسلَّم في الشحنة */
@Composable fun NoticeEditScreen(model: AppModel, d: Data, u: User, ship0: String, cid: String, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; var ship by rememberSaveable { mutableStateOf(if (ship0 == "any") "" else ship0) }; var made by rememberSaveable { mutableStateOf("") }; var x by remember { mutableStateOf<NoticeSetup?>(null) }; var again by remember { mutableIntStateOf(0) }
    var on by rememberSaveable { mutableStateOf(emptyList<String>()) }; var to by rememberSaveable { mutableStateOf("") }; var name by rememberSaveable { mutableStateOf("") }; var phone by rememberSaveable { mutableStateOf("") }; var note by rememberSaveable { mutableStateOf("") }; var fin by rememberSaveable { mutableStateOf(false) }; var fill by remember { mutableStateOf<String?>(null) }
    val sh = d.ships[ship]; val cons = sh?.let(::cargoOf).orEmpty().filter { !fullyDelivered(it) || it.num("pk") <= 0 }; val picked = cons.filter { it.str("id") in on && noticeable(it) }.map { it.str("id") }
    val wait = loading(model, ship, again) { if (ship.isNotEmpty()) { x = null; val s = model.api.noticeSetup(ship)
        if (made != ship) { val old = s.open[cid]; val last = model.kept("notice"); val able = cargoOf(model.data.value.ships[ship] ?: EMPTY).filter(::noticeable).map { it.str("id") }
            on = able.filter { if (cid != "-") it == cid else it !in s.open }
            // إعادة الإصدار تبدأ بما في الإشعار المفتوح، وغيرها بآخر موظف اختير
            if (old != null) { val a = old.second; to = if (a.id.isEmpty()) OTHER else a.id.takeIf { i -> s.staff.any { it.id == i } }.orEmpty(); name = if (a.id.isEmpty()) a.name else ""; phone = a.phone; model.data.value.notices.firstOrNull { it.no == old.first }?.let { fin = it.d.bool("fin"); note = it.note } }
            else { to = last.str("to").takeIf { i -> s.staff.any { it.id == i } } ?: s.staff.singleOrNull()?.id ?: if (s.staff.isEmpty()) OTHER else ""; name = ""; phone = s.staff.firstOrNull { it.id == to }?.phone.orEmpty(); fin = last.bool("fin") }
            if (!s.bal) fin = false; made = ship }
        x = s } }
    val s = x; val draft = rememberDraft(model, "الإشعار لم يصدر بعد", doc("on" to picked, "to" to to, "name" to name, "phone" to phone, "note" to note, "fin" to fin), ready = s != null)
    fun issue() = model.act(busy) { val a = if (to == OTHER) Agent("", name, phone) else s!!.staff.first { it.id == to }.copy(phone = phone); val l = model.api.issueNotices(ship, picked, a, fin, note); draft.done()
        model.keep("notice", model.kept("notice").with(*listOfNotNull(if (a.id.isEmpty()) null else "to" to a.id, if (s!!.bal) "fin" to fin else null).toTypedArray())); l.asReversed().forEach(model::putNotice); model.issued = l; nav.popBackStack(); val was = s.open[cid]?.first
        // جاء من صفحة إشعار حلّ محله آخر: تُفتح صفحة الجديد مكانها
        if (was != null && l.size == 1 && l[0].no != was && nav.currentDestination?.route == "notice/{no}") { nav.popBackStack(); nav.go("notice", l[0].no) }
        model.sync() }
    FormPage(if (s?.open?.containsKey(cid) == true) "تعديل إشعار ${ltr(s.open.getValue(cid).first)}" else "إشعار تسليم", { nav.popBackStack() }, if (picked.size > 1) "إصدار الإشعارات (${picked.size})" else "إصدار إشعار التسليم", busy.value, ::issue, s != null && picked.isNotEmpty() && (if (to == OTHER) name.isNotBlank() else s.staff.any { it.id == to }), loading = wait, draft = draft) {
        if (ship0 == "any") { val able = remember(d.ships) { d.ships.values.filter { cargoOf(it).any(::noticeable) }.sortedWith(compareBy<Doc> { if (stageOf(it) == Stage.ARRIVED || stageOf(it) == Stage.CUSTOMS) 0 else 1 }.thenByDescending { it.str("code") }) }
            if (able.isEmpty()) Empty("لا شحنات فيها حمولات بانتظار التسليم", "يصدر الإشعار لحمولة داخل شحنة لم تُسلَّم بعد", Icons.Outlined.Place) else Pick("الشحنة", ship, able.map { it.str("code") to "${ltr(it.str("code"))} · ${tr(stageOf(it).label)} · ${tr(customersOf(cargoOf(it)))}" }, { ship = it }, Modifier.fillMaxWidth()) }
        if (ship.isEmpty()) return@FormPage
        if (s == null || sh == null) { if (!wait) { Empty("تعذر تجهيز الإشعار", "إصدار الإشعارات يحتاج الاتصال بالخادم", Icons.Outlined.CloudOff); OutlinedButton({ again++ }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("إعادة المحاولة") } }; return@FormPage }
        if (rawStage(sh).let { it == "ld" || it == "tr" }) Notice("", listOf("الشحنة لم تصل بعد حسب حالتها «${stageOf(sh).label}»."))
        Head("الحمولات"); Muted("يصدر لكل حمولة إشعار مستقل برقمه، فلكل حمولة مستلمها.")
        cons.forEach { c -> val id = c.str("id"); CargoPick(c, id in picked, noticeable(c), s.due[id], s.open[id], if (posted(sh)) null else ({ fill = id })) { on = if (it) on + id else on - id } }
        Head("موظف التسليم")
        Pick("إرسال إلى", to, s.staff.map { it.id to if (it.id == u.id) "${own(it.name)} (أنت)" else own(it.name) } + (OTHER to "شخص آخر ليس له حساب"), { v -> to = v; name = ""; phone = s.staff.firstOrNull { it.id == v }?.phone.orEmpty() }, Modifier.fillMaxWidth())
        if (to == OTHER) SuggestField("اسم الشخص", name, { v -> name = v; if (phone.isEmpty()) phone = s.others.firstOrNull { norm(it.name) == norm(v) }?.phone.orEmpty() }, s.others.map { it.name to ltr(it.phone) }, eager = true)
        if (s.staff.isEmpty()) Muted("لا يوجد موظف يملك صلاحية تسجيل التسليم. فعّلها له من صفحة المستخدمين ليصله الإشعار في حسابه.")
        Field("رقم واتساب مع رمز الدولة", phone, { phone = it }, phone = true); Field("ملاحظة لموظف التسليم", note, { note = it }, lines = 2)
        val swap = picked.mapNotNull { s.open[it] }.filter { (_, a) -> to.isNotEmpty() && (a.id.ifEmpty { OTHER } != to || (a.id.isEmpty() && name.isNotBlank() && norm(a.name) != norm(name))) }
        if (swap.isNotEmpty()) Notice("", listOf("يُلغى الإشعار السابق ويحل محله إشعار جديد: ${swap.joinToString("، ") { (no, a) -> "${ltr(no)} (${own(a.name)})" }}"))
        Head("المعلومات المالية")
        Panel(pad = 14) { if (s.bal) Toggle("إظهار المبالغ في الإشعار", fin, { fin = it }, "الإجمالي والمدفوع والمتبقي"); Muted("الحالة المالية النهائية تظهر دائماً: مدفوعة بالكامل، أو باقي جزء، أو غير مدفوعة. وتتحدّث مع كل دفعة.") }
    }
    fill?.let { id -> val c = cons.firstOrNull { it.str("id") == id }; if (sh != null && c != null) ReceiverSheet(model, d, sh, c) { fill = null } }
}

/** حمولة في نموذج الإصدار: مستلمها وما ينقصه، وحالتها المالية، ومن معه إشعارها الآن */
@Composable private fun CargoPick(c: Doc, on: Boolean, able: Boolean, due: FinalDue?, open: Pair<String, Agent>?, fill: (() -> Unit)?, set: (Boolean) -> Unit) { val k = MaterialTheme.colorScheme; val miss = if (able) missingFor(c) else emptyList(); val m = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(m).background(if (on) k.primaryContainer else k.surfaceContainer).border(1.dp, if (on) k.primary else LocalSignals.current.line, m)) {
        Row(Modifier.fillMaxWidth().toggleable(on, able, Role.Checkbox, set).padding(4.dp, 10.dp, 14.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(on, null, Modifier.padding(10.dp), able); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(c.str("cust").ifEmpty { "بلا اسم" }, style = MaterialTheme.typography.titleSmall)
                Muted(listOf(own(c.str("goods")), if (able) packsText(leftPk(c)) else "عدد الطرود غير مكتوب").filter { it.isNotEmpty() }.joinToString(" · "))
                if (c.str("rcN").isNotEmpty()) Muted("المستلم: ${own(c.str("rcN"))}${c.str("rcC").let { if (it.isEmpty()) "" else "، ${own(it)}" }}")
                if (miss.isNotEmpty()) Text("ينقص: ${miss.joinToString("، ")}", color = LocalSignals.current.wait, style = MaterialTheme.typography.bodySmall)
                if (open != null) Muted("${ltr(open.first)} مع ${own(open.second.name)}"); if (due != null && able) Row(Modifier.padding(top = 4.dp)) { Tag(due.state.label, tone(due.state)) }
            }
        }
        if (miss.isNotEmpty() && fill != null) TextButton(fill, Modifier.padding(start = 44.dp)) { Text("أكمل بيانات المستلم") }
    }
}

/** بعد الإصدار: وصل حساب الموظف، ويبقى إرساله على واتساب ليراه فوراً. لكل إشعار زره */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun IssuedSheet(model: AppModel, d: Data, u: User, list: List<DeliveryNotice>, nav: NavController) {
    val s = LocalSignals.current; val m = MaterialTheme.shapes.medium; val close = { model.issued = emptyList() }; var send by remember(list) { mutableStateOf<DeliveryNotice?>(null) }; val a = list[0]; val one = list.size == 1
    fun print(n: DeliveryNotice) { close(); nav.go("paper", "notice", n.no, "-") }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) { Tray { Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Box(Modifier.size(48.dp).background(s.doneBg, CircleShape), Alignment.Center) { Icon(Icons.Outlined.Check, null, Modifier.size(26.dp), s.done) }
            Column(Modifier.weight(1f)) { Text(if (one) "صدر إشعار التسليم ${ltr(a.no)}" else counted(list.size, "", "صدر إشعاران", "إشعارات صدرت", "إشعاراً صدرت"), style = MaterialTheme.typography.titleLarge); Muted("أُرسل إلى ${own(a.toName)}") } }
        Muted(if (a.toId.isEmpty()) "ليس لهذا الشخص حساب في النظام: أرسل له الإشعار على واتساب أو اطبعه." else if (a.mine) "تجده في صفحة «إشعارات التسليم»." else "ظهر في حساب الموظف على الموقع والتطبيق. أرسله على واتساب أيضاً ليراه فوراً.")
        if (!one) list.forEach { n -> Panel(pad = 12) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(n.who, style = MaterialTheme.typography.titleSmall); Muted("${ltr(n.no)} · ${packsText(n.cargo?.num("left") ?: 0.0)}") }
            Tool(PhoneChat, "إرسال ${ltr(n.no)} عبر واتساب", 48.dp) { send = n }; Tool(Icons.Outlined.Print, "طباعة ${ltr(n.no)}", 48.dp) { print(n) } }
            // تحت الزرين لا بجانبهما: الحالة المالية لا يُقصّ منها شيء مهما كبر الخط
            n.due?.let { Row(Modifier.padding(top = 6.dp)) { Tag(it.state.label, tone(it.state)) } } } }
        else { a.due?.let { FinalPanel(it, true) }; Button({ send = a }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = m) { Icon(PhoneChat, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("إرسال عبر واتساب") } }
        Pair2 { val half = Modifier.weight(1f).heightIn(min = 52.dp); if (one) OutlinedButton({ print(a) }, half, shape = m) { Text("عرض وطباعة") }; OutlinedButton(close, half, shape = m) { Text("تم") } }
    } } }
    send?.let { ToAgent(model, d, u, it) { send = null } }
}
