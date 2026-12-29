package com.portist.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

fun modeIcon(sh: Doc) = when (sh.str("mode")) { "air" -> Icons.Outlined.Flight; "land" -> Icons.Outlined.LocalShipping; else -> Icons.Outlined.DirectionsBoat }
fun modeName(sh: Doc) = MODES.firstOrNull { it.first == sh.str("mode") }?.second.orEmpty()
/** كم تأخرت عن موعد وصولها، أو فارغ إن لم تتأخر */
fun lateText(sh: Doc): String { val t = today(); return if (isLate(sh, t)) "متأخرة ${counted(lateDays(sh.str("eta"), t).toInt(), "يوماً", "يومين", "أيام", "يوماً")}" else "" }
/** أسماء العملاء: أول اثنين ثم عدد الباقين */
fun customersOf(cons: List<Doc>): String { val l = cons.map { it.str("cust") }.filter { it.isNotBlank() }.distinct(); return if (l.isEmpty()) "لا حمولات بعد" else l.take(2).joinToString("، ") { own(it) } + if (l.size > 2) " و${l.size - 2} غيرهم" else "" }

@Composable fun ShipCard(sh: Doc, onClick: () -> Unit) { val st = stageOf(sh); val late = lateText(sh)
    Panel(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Mark(modeIcon(sh), modeName(sh)); Column(Modifier.weight(1f)) { Text(route(sh), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Muted(ltr(sh.str("code"))) }; Tag(st.label, tone(st))
        }
        StageRail(sh, Modifier.padding(vertical = 12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Muted(customersOf(cargoOf(sh)), Modifier.weight(1f)); if (late.isNotEmpty()) Text(late, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) else if (sh.str("eta").isNotEmpty()) Muted("الوصول ${ltr(sh.str("eta"))}") }
    }
}

/** خيار «متأخرة» بين خيارات المراحل */
const val LATE = "late"
@Composable fun ShipsScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    var q by rememberSaveable { mutableStateOf("") }; var f by rememberSaveable { mutableStateOf("") }
    val all = d.ships.values; val k = norm(q)
    var board by rememberSaveable { mutableStateOf(false) }; var move by remember { mutableStateOf<Doc?>(null) }; val busy = remember { mutableStateOf(false) }
    val found = remember(d.ships, k) { all.filter { k.isEmpty() || norm(listOf(it.str("code"), it.str("bl"), it.str("cont"), it.str("from"), it.str("to")).plus(cargoOf(it).flatMap { c -> listOf(c.str("cust"), c.str("wcode"), c.str("rcN")) }).joinToString(" ")).contains(k) }.sortedByDescending { it.str("code") } }
    LaunchedEffect(model.shipFilter) { model.shipFilter?.let { f = it; q = ""; board = false; model.shipFilter = null } }
    val t = today(); val slow = all.count { isLate(it, t) }; val list = when (f) { "" -> found; LATE -> found.filter { isLate(it, t) }; else -> found.filter { stageOf(it).key == f } }; val live = all.count { stageOf(it) != Stage.DELIVERED }
    val tools: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SearchBox(q, { q = it }, "رقم أو عميل أو حاوية", Modifier.weight(1f)); Tool(if (board) Icons.Outlined.ViewAgenda else Icons.Outlined.ViewColumn, if (board) "عرض القائمة" else "عرض لوحة المراحل") { board = !board } } }
    Page("الشحنات", sub = if (all.isEmpty()) "" else if (live == 0) "لا شحنات نشطة" else counted(live, "شحنة نشطة واحدة", "شحنتان نشطتان", "شحنات نشطة", "شحنة نشطة"), busy = busy.value, fab = { if (u.can("ship")) Fab("شحنة جديدة") { nav.go("shipedit", "new") } }) { p -> Refresh(model, d) {
        if (board) Column(Modifier.fillMaxSize().padding(p)) { Column(Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), Arrangement.spacedBy(10.dp)) { SyncNote(model, d); Waiting(d, nav); tools() }; ShipBoard(found, d, u, { nav.go("ship", it) }, { move = it }) { board = false; f = Stage.DELIVERED.key } }
        else LazyColumn(Modifier.fillMaxSize().padding(p), key(f) { rememberLazyListState() }, contentPadding = PaddingValues(16.dp, UNDER_NOTE, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SyncNote(model, d) }; if (d.ops.isNotEmpty()) item { Waiting(d, nav) }; item { tools() }
            item { Chips(listOfNotNull(Triple("", "الكل", all.size as Int?), if (slow > 0 || f == LATE) Triple(LATE, "متأخرة", slow) else null) + Stage.entries.map { s -> Triple(s.key, s.label, all.count { stageOf(it) == s }) }, f) { f = it } }
            items(list, { it.str("code") }) { ShipCard(it) { nav.go("ship", it.str("code")) } }
            if (list.isEmpty() && !d.refreshing) item { Empty(if (all.isEmpty()) "لا توجد شحنات" else "لا نتائج مطابقة", if (all.isEmpty()) "أنشئ أول شحنة لتبدأ المتابعة" else "جرّب كلمة أخرى أو مرحلة أخرى") }
        }
    } }
    move?.let { x -> val at = Stage.manual.indexOfFirst { it.key == rawStage(x) }; MoveSheet(x, Stage.manual.getOrElse(at + 1) { Stage.manual[at - 1] }, true, { move = null }, lackOf(d, x)) { s, date -> move = null; model.act(busy) { moveStage(model, u, x, s, date) } } }
}

/** نقل المرحلة من القائمة أو اللوحة أو صفحة الشحنة؛ ودون شبكة يُحفظ على الجوال */
suspend fun moveStage(model: AppModel, u: User, sh: Doc, to: Stage, date: String) {
    val r = model.outbox.submit(FieldOp.stage(u, sh, to, date, model.data.value.ops.lastOrNull { it.kind == FieldOp.Kind.STAGE && it.waiting && it.on(sh.str("code")) }?.args?.str("st") ?: rawStage(sh))); if (r == null) { model.say(LATER); return }
    r.ship?.let(model::putShip); model.say(r.note ?: "أصبحت ${ltr(sh.str("code"))} «${to.label}»")
}
const val LATER = "لا يوجد اتصال الآن. حُفظت على الجوال وتُرسل وحدها عند عودة الشبكة"

fun dial(ctx: Context, phone: String) { try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))) } catch (_: android.content.ActivityNotFoundException) {} }

@Composable fun ShipScreen(model: AppModel, d: Data, u: User, code: String, nav: NavController) {
    val sh = d.ships[code]; val busy = remember { mutableStateOf(false) }; var menu by remember { mutableStateOf<Stage?>(null) }; var rm by remember { mutableStateOf<Doc?>(null) }; var del by remember { mutableStateOf(false) }; var dates by remember { mutableStateOf(false) }; var info by remember { mutableStateOf<CargoInfo?>(null) }; var pick by remember { mutableStateOf(false) }
    var talk by remember { mutableStateOf<Talk?>(null) }; talk?.let { ToChat(model, d, u, it) { talk = null } }
    val stock = remember(d.loads, d.ships) { d.loads.values.filter { loadedIn(it, d.ships) == null }.sortedBy { it.str("code") } }
    info?.let { CargoShare(model, it) { info = null } }
    if (sh != null && (u.seesAttachments(false) || (u.seesAttachments(true) && cargoOf(sh).any { it.str("wid").isNotEmpty() }))) LaunchedEffect(code, d.files, model.fresh, cargoOf(sh).map { it.str("id") }) { model.loadAttached(code) }
    Page(ltr(code), { nav.popBackStack() }, sub = if (sh == null) "" else customersOf(cargoOf(sh)), busy = busy.value, actions = {
        if (sh != null && u.can("ship", "deliver")) IconButton({ nav.go("paper", "ops", code, "-") }) { Icon(Icons.Outlined.Print, "طباعة تقرير التسليم") }
        CommentsButton(u, Record.SHIPMENT, code, code, nav)
        if (sh != null && u.can("ship")) IconButton({ nav.go("shipedit", code) }) { Icon(Icons.Outlined.Edit, "تعديل الشحنة") }
        if (sh != null) MenuButton("خيارات الشحنة", listOfNotNull(if (u.can("ship") && cargoOf(sh).any(::noticeable)) Triple("إصدار إشعارات التسليم", false) { nav.go("noticeedit", code, "-") } else null, copyLink(model, "shipments", code), if (u.can("ship_del") && !posted(sh) && cargoOf(sh).none { it.docs("dl").isNotEmpty() }) Triple("حذف الشحنة", true) { del = true } else null))
    }) { p ->
        if (sh == null) { Box(Modifier.padding(p)) { Empty("الشحنة غير موجودة", "ربما حُذفت من جهاز آخر") }; return@Page }
        val st = stageOf(sh); val at = Stage.manual.indexOfFirst { it.key == rawStage(sh) }; val cons = cargoOf(sh)
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { val moving = d.ops.lastOrNull { it.kind == FieldOp.Kind.STAGE && it.waiting && it.on(code) }
                Voyage(sh) {
                    if (moving != null) Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)); Text("نقل إلى «${Stage.of(moving.args.str("st")).label}» بانتظار الإرسال", style = MaterialTheme.typography.titleSmall) }
                    else if (u.can("ship") && at >= 0) Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { val s = LocalSignals.current
                        if (at < 3) Button({ menu = Stage.manual[at + 1] }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.buttonColors(s.mark, s.deep, s.deepLine, s.deepSub), contentPadding = PaddingValues(12.dp, 8.dp)) { Text("نقل إلى «${Stage.manual[at + 1].label}»", textAlign = TextAlign.Center) }
                        if (at > 0) TextButton({ menu = Stage.manual[at - 1] }, Modifier.heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.textButtonColors(contentColor = s.onDeep, disabledContentColor = s.deepSub)) { Text("رجوع") }
                    }
                } }
            val lack = if (u.seesAttachments(false)) lackOf(d, sh) else emptyList(); val papers = if (u.seesAttachments(false)) holders(d, code, ALL).sumOf { model.attached(d, it).n } else 0
            if (lack.isNotEmpty()) item { Panel(onClick = { nav.go("attach", code, ALL) }, pad = 14) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Mark(Icons.Outlined.WarningAmber, tint = LocalSignals.current.wait)
                Column(Modifier.weight(1f)) { Text("مستندات مطلوبة لم تُضف بعد", style = MaterialTheme.typography.titleSmall); (if (lack.size > 3) lack.take(2).map(::lackText) + "و${lack.size - 2} غيرها" else lack.map(::lackText)).forEach { Muted(it) } }; Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline) } } }
            item { Panel(foot = listOfNotNull(if (u.seesAttachments(false)) Link(if (papers == 0) "المستندات" else "المستندات ($papers)") { nav.go("attach", code, ALL) } else null, if (sh.docs("hist").isEmpty()) null else Link("تواريخ المراحل") { dates = true })) {
                Facts("طريقة الشحن" to modeName(sh), "الناقل" to sh.str("car"), "البوليصة" to code1(sh.str("bl")), "الحاوية" to code1(sh.str("cont")), "أجرة الشحن" to if (u.can("ship", "cost") && sh.num("freight") > 0) money(sh.num("freight"), sh.str("cur")) else "",
                    "الطرود" to packsText(cons.sumOf { it.num("pk") }), "الحجم" to "${qty(r3(cons.sumOf { it.num("cbm") }))} م³", "الوزن" to "${qty(r2(cons.sumOf { it.num("kg") }))} كغ", "ملاحظات" to sh.str("notes"))
            } }
            if (u.can("cost") || posted(sh) || (rawStage(sh) == "dn" && u.can("post", "bal"))) item { Column { ShipMoney(model, d, u, sh, nav) } }
            item { Head("الحمولات (${cons.size})", action = if (u.can("ship") && !posted(sh)) "إضافة حمولة" else null) { nav.go("cargo", code, "new") } }
            if (u.can("ship") && u.can("wh") && !posted(sh) && stock.isNotEmpty()) item { OutlinedButton({ pick = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Warehouse, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("إضافة من المستودع (${stock.size})") } }
            // وصلت الشحنة: الخطوة التالية أن يعرف موظف التسليم بحمولاتها
            val bare = cons.count { noticeable(it) && d.notice(code, it.str("id")) == null }
            if (u.can("ship") && bare > 0 && (st == Stage.ARRIVED || st == Stage.CUSTOMS)) item { OutlinedButton({ nav.go("noticeedit", code, "-") }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.Place, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("إصدار إشعارات التسليم ($bare)") } }
            items(cons, { it.str("id") }) { c -> CargoCard(model, d, u, sh, c, nav, { info = cargoInfo(d, sh, c) }, { talk = it }, { rm = c }) }
            if (cons.isEmpty()) item { Empty("لا حمولات في هذه الشحنة", "أضف حمولة، أو حمّلها من المستودع") }
        }
    }
    if (pick && sh != null) StockPick(stock, { pick = false }) { ids -> pick = false; model.act(busy) { try { model.putShip(model.api.loadIntoShipment(ids, sh)); model.say(counted(ids.size, "أُضيفت حمولة من المستودع", "أُضيفت حمولتان من المستودع", "حمولات أُضيفت من المستودع", "حمولة أُضيفت من المستودع")) } finally { model.sync() } } }
    if (del) Confirm("حذف الشحنة ${ltr(code)}؟", "تُحذف الشحنة وحمولاتها وصورها ومستنداتها نهائياً.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteShipment(code); nav.popBackStack(); model.sync(); model.say("حُذفت الشحنة") } }
    if (sh != null) menu?.let { s -> MoveSheet(sh, s, false, { menu = null }, lackOf(d, sh)) { to, date -> menu = null; model.act(busy) { moveStage(model, u, sh, to, date) } } }
    if (dates && sh != null) DatesSheet(sh, u.can("ship"), busy.value, { dates = false }) { s, date -> model.act(busy) { model.putShip(model.api.saveStageDate(sh, s, date)) } }
    rm?.let { c -> Confirm("حذف حمولة «${own(c.str("cust"))}»؟", if (c.str("wid").isNotEmpty()) "تعود الحمولة إلى المستودع مع صورها ومستنداتها." else "تُحذف الحمولة من الشحنة، ومعها مستنداتها إن وُجدت.", "حذف", true, { rm = null }) { model.act(busy) { model.putShip(model.api.removeCargo(sh!!, c.str("id"))); model.say("حُذفت الحمولة"); model.refresh(true) } } }
}

private fun code1(s: String) = if (s.isEmpty()) "" else ltr(s)
/** رحلة الشحنة: ميناءاها على طرفي المسار، وتحت كل منهما تاريخه، وما بينهما مرحلتها */
@Composable fun Voyage(sh: Doc, st: Stage = stageOf(sh), late: String = lateText(sh), content: @Composable ColumnScope.() -> Unit = {}) = DeepPanel { val s = LocalSignals.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text(st.label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); if (late.isNotEmpty()) Text(late, color = s.late, style = MaterialTheme.typography.titleSmall); Icon(modeIcon(sh), modeName(sh), Modifier.size(24.dp), s.deepSub) }
    StageRail(if (st == Stage.DELIVERED) st else Stage.of(rawStage(sh)), Modifier.padding(top = 14.dp, bottom = 10.dp), st.label, late.isNotEmpty(), true)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) { for ((city, day, end) in listOf(Triple("from", "sd", false), Triple("to", "eta", true))) Column(Modifier.weight(1f), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(sh.str(city).ifBlank { "؟" }, style = MaterialTheme.typography.titleMedium, textAlign = if (end) TextAlign.End else TextAlign.Start)
        Text(if (sh.str(day).isEmpty()) if (end) "بلا موعد وصول" else "بلا تاريخ شحن" else if (end) "الوصول ${ltr(sh.str(day))}" else "الشحن ${ltr(sh.str(day))}", color = s.deepSub, style = MaterialTheme.typography.bodySmall, textAlign = if (end) TextAlign.End else TextAlign.Start)
    } }
    if (posted(sh)) Text("مُرحَّلة: الحمولات مقفلة، والتسليم متاح", Modifier.padding(top = 10.dp), color = s.deepSub, style = MaterialTheme.typography.bodySmall)
    content()
}

/** عملية محفوظة على الجوال ولم تصل إلى الخادم بعد */
@Composable fun Pending(text: String) = Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp), tint = LocalSignals.current.wait); Spacer(Modifier.width(8.dp)); Text(text, color = LocalSignals.current.wait, style = MaterialTheme.typography.titleSmall) }

@Composable private fun CargoCard(model: AppModel, d: Data, u: User, sh: Doc, c: Doc, nav: NavController, share: () -> Unit, talk: (Talk) -> Unit, remove: () -> Unit) {
    val done = deliveredPk(c); val full = fullyDelivered(c); var more by remember { mutableStateOf(false) }; val code = sh.str("code"); val id = c.str("id"); val ctx = LocalContext.current
    val inv = if (u.can("bal")) d.ledger.ofCargo(sh, c) else emptyList(); val due = d.ledger.due(inv); val sending = d.ops.deliveries(code, c); val note = d.notice(code, id)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(c.str("cust").ifEmpty { "بلا اسم" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Tag(if (full) "سُلّمت" else if (done > 0) "تسليم جزئي" else "لم تُسلَّم", if (full) Tone.DONE else if (done > 0) Tone.WAIT else Tone.PLAIN)
            Box { IconButton({ more = true }) { Icon(Icons.Outlined.MoreVert, "خيارات الحمولة", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem({ Text("مشاركة المعلومات والصور") }, { more = false; share() }); DropdownMenuItem({ Text("ورقة حالة الشحنة") }, { more = false; nav.go("paper", "status", code, id) })
                    if (u.can("ship") && noticeable(c)) DropdownMenuItem({ Text(if (note == null) "إصدار إشعار تسليم" else "تعديل إشعار التسليم") }, { more = false; nav.go("noticeedit", code, id) })
                    if (u.can("inv") && !closed(sh) && c.str("cust").isNotBlank()) DropdownMenuItem({ Text("إنشاء فاتورة للحمولة") }, { more = false; nav.go("invoiceedit", "cargo:$code:$id") })
                    if (u.can("rc") && c.str("cust").isNotBlank()) DropdownMenuItem({ Text("وصل استلام من العميل") }, { more = false; nav.go("receiptedit", "cargo:$code:$id") })
                    if (u.can("ship") && !posted(sh)) { DropdownMenuItem({ Text("تعديل الحمولة") }, { more = false; nav.go("cargo", code, id) }); if (c.docs("dl").isEmpty()) DropdownMenuItem({ Text("حذف الحمولة", color = MaterialTheme.colorScheme.error) }, { more = false; remove() }) }
                } } }
        Muted(listOf(own(c.str("goods")), c.str("wcode").let { if (it.isEmpty()) "" else ltr(it) }).filter { it.isNotEmpty() }.joinToString(" · "))
        Text(listOfNotNull(if (done > 0) "سُلّم ${ofPacks(done, c.num("pk"))}" else packsText(c.num("pk")), c.num("cbm").takeIf { it > 0 }?.let { "${qty(it)} م³" }, c.num("kg").takeIf { it > 0 }?.let { "${qty(it)} كغ" }).joinToString("، "), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
        if (u.can("bal")) Text(if (inv.none(d.ledger::billed)) "لم تُفوتَر" else if (due.isEmpty()) "مسدّدة" else "المتبقي ${dueText(due)}", color = if (due.isNotEmpty()) LocalSignals.current.wait else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        if (c.str("rcN").isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { Text("المستلم: ${own(c.str("rcN"))}${c.str("rcC").let { if (it.isEmpty()) "" else "، ${own(it)}" }}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); if (c.str("rcP").isNotEmpty()) IconButton({ dial(ctx, c.str("rcP")) }) { Icon(Icons.Outlined.Call, "اتصال بالمستلم", tint = MaterialTheme.colorScheme.primary) } }
        note?.let { n -> Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { nav.go("notice", n.no) }.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Place, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) { Text("إشعار ${ltr(n.no)} مع ${own(n.toName)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall); Muted(n.status) }; Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline) } }
        holderOf(sh, c).let { h -> if (u.seesAttachments(h.stock)) { val a = model.attached(d, h); if (a.n > 0 || a.lack.isNotEmpty() || u.addsAttachments(h.stock)) AttachLine(a) { nav.go("attach", code, id) } } }
        c.docs("dl").forEach { x -> Row(verticalAlignment = Alignment.CenterVertically) { Muted("${ltr(x.str("no"))} بتاريخ ${ltr(x.str("date"))}: ${packsText(x.num("pk"))}${x.str("by").let { if (it.isEmpty()) "" else "، استلمها ${own(it)}" }}", Modifier.weight(1f)); IconButton({ nav.go("paper", "delivery", code, "$id/${x.str("no")}") }) { Icon(Icons.Outlined.Print, "طباعة وصل التسليم ${x.str("no")}", tint = MaterialTheme.colorScheme.primary) } } }
        sending.forEach { x -> Pending("تسليم ${packsText(x.args.num("pk"))} بانتظار الإرسال") }
        val chat = talkTo(d, c.str("cust"), c.str("snP"), ""); Duo(if (chat == null) 1f else 1.4f, Modifier.padding(top = 10.dp)) {
            if (u.can("deliver") && !full && leftPk(c) > sending.packs()) Button({ nav.go("deliver", code, id) }, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text("تسليم") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (u.can("ship", "deliver", "cost", "inv", "wh")) OutlinedButton({ nav.go("photos", code, id, c.str("cust").ifEmpty { "حمولة" }) }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("الصور") }
            chat?.let { t -> Tool(PhoneChat, "مراسلة ${own(t.name)} على واتساب", 48.dp) { talk(Talk(t.name, t.phone, cargoInfo(d, sh, c).text, t.cid)) } } }
        }
    }
}

@Composable fun ShipEditScreen(model: AppModel, d: Data, code: String, nav: NavController) {
    val isNew = code == "new"
    // تُثبَّت النسخة التي فتحها المستخدم: إن تغيّرت على الخادم يُرفض الحفظ بدل الكتابة فوقها
    val base = rememberSaveable(saver = DocSaver) { d.ships[code] ?: doc("mode" to "sea", "cur" to d.currencies.first()) }
    var f by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(base) }; val busy = remember { mutableStateOf(false) }
    fun set(k: String): (String) -> Unit = { f = f.with(k to it) }
    val locked = posted(base); val draft = rememberDraft(model, "الشحنة لم تُحفظ بعد", f, if (isNew) "ship" else "", listOf(f.str("from"), f.str("to")).filter { it.isNotBlank() }.joinToString(" ← ").ifEmpty { f.str("bl") }) { f = it }
    FormPage(if (isNew) "شحنة جديدة" else "تعديل ${ltr(code)}", { nav.popBackStack() }, "حفظ الشحنة", busy.value, {
        model.act(busy) {
            if (isNew) { val s = model.api.createShipment(f.with("freight" to f.str("freight").let(::latinDigits))); draft.done(); model.putShip(s); model.say("أُنشئت الشحنة ${ltr(s.str("code"))}"); nav.popBackStack(); nav.go("ship", s.str("code")) }
            else { model.putShip(model.api.saveShipment(f.with("freight" to f.str("freight").let(::latinDigits)))); draft.done(); model.say("حُفظت الشحنة"); nav.popBackStack() }
        }
    }, draft = draft) {
        Pick("طريقة الشحن", f.str("mode"), MODES, set("mode"), Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field("من", f.str("from"), set("from"), Modifier.weight(1f)); Field("إلى", f.str("to"), set("to"), Modifier.weight(1f)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { DateField("تاريخ الشحن", f.str("sd"), set("sd"), Modifier.weight(1f)); DateField("الوصول المتوقع", f.str("eta"), set("eta"), Modifier.weight(1f)) }
        Field("رقم البوليصة", f.str("bl"), set("bl")); Field("رقم الحاوية", f.str("cont"), set("cont")); Field("الناقل", f.str("car"), set("car"))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field("أجرة الشحن", f.str("freight"), set("freight"), Modifier.weight(1.4f), number = true, enabled = !locked); if (!locked) Pick("العملة", f.str("cur"), (d.currencies + f.str("cur")).distinct().map { it to it }, set("cur"), Modifier.weight(1f)) }
        Field("ملاحظات", f.str("notes"), set("notes"), lines = 3)
    }
}

@Composable fun CargoScreen(model: AppModel, d: Data, code: String, id: String, back: () -> Unit) {
    val sh = rememberSaveable(saver = DocSaver) { d.ships[code] ?: EMPTY }; val busy = remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }; var more by rememberSaveable { mutableStateOf(false) }
    var c by rememberSaveable(stateSaver = DocSaver) { mutableStateOf((cargoOf(sh).firstOrNull { it.str("id") == id } ?: doc("id" to newId("c"), "cust" to "", "goods" to "", "pk" to "", "cbm" to "", "kg" to "", "sm" to "", "inv" to "", "dl" to emptyList<Doc>())).let { senderFrom(it, null, d.customers.find(it.str("cust"))) }) }
    val cust = d.customers.find(c.str("cust")); var last by rememberSaveable { mutableStateOf(cust?.str("id").orEmpty()) }; fun set(k: String): (String) -> Unit = { c = c.with(k to it) }
    val draft = rememberDraft(model, "الحمولة لم تُحفظ بعد", c, if (id == "new") "cargo:$code" else "", c.str("cust")) { c = it; last = d.customers.find(it.str("cust"))?.str("id").orEmpty() }
    fun save() = model.act(busy) {
        val name = c.str("cust").trim(); if (cust == null) model.api.saveCustomer(newCustomer(d, name).with("phone" to c.str("snP"), "addr" to c.str("snA"), "code" to ""), Customers(model.api.kv("pst_cust")["pst_cust"]!!))
        val x = listOf("pk", "cbm", "kg", "sm").fold(c) { a, k -> a.with(k to latinDigits(a.str(k)).trim()) }.with("cust" to name, "inv" to typedInvoices(c).joinToString("، "))
        model.putShip(model.api.saveCargo(sh, x)); draft.done(); model.api.rememberReceiver(name, Receiver(c.str("rcN"), c.str("rcP"), c.str("rcC"), c.str("rcA"))); model.say("حُفظت الحمولة"); back(); model.refresh()
    }
    FormPage(if (id == "new") "حمولة جديدة" else "تعديل الحمولة", back, "حفظ الحمولة", busy.value, { if (cust == null) ask = true else save() }, c.str("cust").isNotBlank() && c.num("pk") > 0, draft = draft) {
        CustomerField("العميل", c.str("cust"), { v -> val n = d.customers.find(v); c = senderFrom(c.with("cust" to v), d.customers.all[last], n); if (n != null) last = n.str("id") }, d.customers); Field("البضاعة", c.str("goods"), set("goods"))
        Pair2 { Field("الطرود", c.str("pk"), set("pk"), Modifier.weight(1f), number = true); Field("م³", c.str("cbm"), set("cbm"), Modifier.weight(1f), number = true); Field("كغ", c.str("kg"), set("kg"), Modifier.weight(1f), number = true) }
        Head("المستلم"); ReceiverFields(c, cust, d) { c = it }; Field("ملاحظات", c.str("nt"), set("nt"), lines = 2)
        TextButton({ more = !more }) { Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null); Spacer(Modifier.width(6.dp)); Text(if (more) "إخفاء التفاصيل" else "المرسل وحصة الشحن والفواتير المرتبطة") }
        if (more) {
            Head("المرسل"); Field("اسم المرسل", c.str("snN"), set("snN")); Field("هاتف المرسل", c.str("snP"), set("snP"), phone = true); Field("عنوان المرسل", c.str("snA"), set("snA"))
            Head("أجرة الشحن والفواتير"); val cur = curOf(sh); val auto = remember(sh, c.str("cbm")) { freightShares(sh.with("cons" to cargoOf(sh).filter { it.str("id") != c.str("id") } + c.with("sm" to ""))).last() }
            Field("حصة الحمولة من أجرة الشحن", c.str("sm"), set("sm"), number = true, suffix = cur); Muted(if (c.str("sm").isNotBlank()) "مكتوبة يدوياً، وتلغي الحساب من الحجم" else if (auto > .004) "تُحسب من الحجم: ${money(r2(auto), cur)}" else "اتركها فارغة لتُحسب من الحجم")
            val lost = if (d.invoices.isEmpty()) emptyList() else typedInvoices(c).filter { it !in d.invoices }
            Field("فواتير مرتبطة", c.str("inv"), set("inv"), error = if (lost.isEmpty()) null else "غير موجودة: ${lost.joinToString("، ") { ltr(it) }}"); Muted("أرقام فواتير تخص هذه الحمولة وصدرت باسم آخر، تفصل بينها فاصلة")
        }
    }
    if (ask) { val like = d.customers.near(c.str("cust")); Confirm("إضافة عميل جديد؟", "«${own(c.str("cust").trim())}» غير موجود في دليل العملاء. يُضاف بكود تلقائي وتُحفظ الحمولة باسمه." + if (like.isEmpty()) "" else "\nأسماء قريبة منه: ${like.joinToString("، ") { "«${own(it.str("name"))}»" }}", "إضافة وحفظ", false, { ask = false }) { save() } }
}

@Composable fun DeliverScreen(model: AppModel, d: Data, u: User, code: String, id: String, back: () -> Unit) {
    val sh = rememberSaveable(saver = DocSaver) { d.ships[code] ?: EMPTY }; val c = cargoOf(sh).firstOrNull { it.str("id") == id } ?: run { LaunchedEffect(Unit) { back() }; return }
    val left = r3(leftPk(c) - d.ops.deliveries(code, c).packs()); val owed = remember(d.invoices, sh) { d.ledger.owedOn(sh, c) }; val due = dueAfter(owed, emptyList()); val busy = remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }
    var pk by rememberSaveable { mutableStateOf(qty(left).replace(",", "")) }; var date by rememberSaveable { mutableStateOf(today()) }; var by by rememberSaveable { mutableStateOf(c.str("rcN")) }; var idn by rememberSaveable { mutableStateOf(c.str("rcP")) }; var note by rememberSaveable { mutableStateOf("") }
    var cash by rememberSaveable { mutableStateOf(false) }; var amt by rememberSaveable { mutableStateOf("") }; var cur by rememberSaveable { mutableStateOf(due.keys.firstOrNull() ?: sh.str("cur").ifEmpty { "$" }) }; var car by rememberSaveable { mutableStateOf("") }; var byCar by rememberSaveable { mutableStateOf(false) }; var eq0 by rememberSaveable { mutableStateOf<String?>(null) }
    val far = if (cash) owed.firstOrNull { it.cur != cur }?.cur else null; val eq = eq0 ?: far?.let { d.currency.rate(cur, it) }?.let { if (it > 0 && parseNum(amt) > 0) plain(r2(parseNum(amt) * it)) else "" }.orEmpty()
    val over = parseNum(pk) > left; val after = if (cash) dueAfter(owed, splitCash(owed, parseNum(amt), cur, if (far != null) parseNum(eq) else 0.0, d.currency)) else due
    // من لا يقرأ الفواتير تصله الحالة المالية مع إشعاره
    val final = d.notice(code, id)?.due; val unpaid = final?.takeIf { owed.isEmpty() && !cash && (it.state == Settled.UNPAID || it.state == Settled.PART) }
    val early = rawStage(sh).let { it == "ld" || it == "tr" }
    val warn = listOfNotNull("الشحنة لم تصل بعد حسب حالتها «${stageOf(sh).label}».".takeIf { early }, (if (u.can("bal")) "يبقى على العميل ${dueText(after)}." else "على العميل رصيد غير مسدّد.").takeIf { after.isNotEmpty() }, unpaid?.let { "الحالة المالية النهائية: ${it.state.label}." }).joinToString("\n")
    val chain = rememberChain(); val draft = rememberDraft(model, "التسليم لم يُسجَّل بعد", doc("pk" to pk, "date" to date, "by" to by, "idn" to idn, "note" to note, "cash" to cash, "amt" to amt, "cur" to cur, "car" to car, "byCar" to byCar, "eq" to eq0.orEmpty()), "deliver:$code:$id", c.str("cust")) { x ->
        pk = x.str("pk"); date = x.str("date"); by = x.str("by"); idn = x.str("idn"); note = x.str("note"); cash = x.bool("cash"); amt = x.str("amt"); cur = x.str("cur"); car = x.str("car"); byCar = x.bool("byCar"); eq0 = x.str("eq").ifEmpty { null } }
    fun save() = model.act(busy) {
        val r = model.outbox.submit(FieldOp.deliver(u, code, c, DeliveryInput(parseNum(pk), date.ifEmpty { today() }, by, idn, note, if (cash) Cash(r2(parseNum(amt)), cur, if (byCar) car else "", if (far != null) parseNum(eq) else 0.0) else null), after.entries.joinToString("، ") { money(it.value, it.key) })); draft.done()
        if (r == null) { model.say(LATER); back(); return@act }
        val s = r.ship!!; model.putShip(s); val n = parseNum(pk); val rest = r3(left - n); val got = if (n % 1 != 0.0) packsText(n) else counted(n.toInt(), "طرداً واحداً", "طردين", "طرود", "طرداً")
        val text = listOfNotNull(if (by.isBlank()) "سُلّم ${ofPacks(r3(c.num("pk") - rest), c.num("pk"))}" else if (rest > 0) "استلم ${own(by.trim())} $got، والباقي ${qty(rest)}" else "استلم ${own(by.trim())} $got، ولم يبقَ شيء", "أُنشئ وصل الاستلام ${ltr(r.receipt)}".takeIf { r.receipt.isNotEmpty() }, "اكتمل تسليم الشحنة".takeIf { stageOf(s) == Stage.SETTLING }).joinToString("\n")
        model.after = After("سُجّل التسليم ${ltr(r.no)}", text, listOfNotNull(Way("إرسال وصل التسليم", "delivery", code, "$id/${r.no}"), if (r.receipt.isEmpty()) null else Way("إرسال وصل الاستلام", "receipt", r.receipt)), r.note); back(); model.sync()
    }
    FormPage("تسليم حمولة", back, "تسجيل التسليم", busy.value, { if (warn.isNotEmpty()) ask = true else save() }, parseNum(pk) > 0 && !over && (!cash || (parseNum(amt) > 0 && (far == null || parseNum(eq) > 0) && (!byCar || car.isNotBlank()))), draft = draft, chain = chain) {
        Panel { Text(c.str("cust"), style = MaterialTheme.typography.titleMedium); Muted("${own(c.str("goods"))}  ${ltr(code)}"); Text("المتبقي للتسليم ${ofPacks(left, c.num("pk"))}") }
        final?.let { FinalPanel(it, true) }
        Field("الطرود المسلَّمة الآن", pk, { pk = it }, number = true, error = if (over) "أكبر من المتبقي (${qty(left)})" else null); DateField("تاريخ التسليم", date, { date = it })
        Field("اسم المستلم", by, { by = it }); Field("هوية المستلم أو هاتفه", idn, { idn = it }); Field("ملاحظة", note, { note = it })
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("قُبض مبلغ عند التسليم", style = MaterialTheme.typography.titleSmall); if (due.isNotEmpty() && u.can("bal")) Muted("المطلوب ${dueText(due)}") }; Switch(cash, { cash = it; if (it && amt.isEmpty()) chain.wanted = "amt" }) }
            if (cash) Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field("المبلغ", amt, { amt = it }, Modifier.weight(1.4f), number = true, name = "amt"); Pick("العملة", cur, (d.currencies + cur).distinct().map { it to it }, { cur = it; eq0 = null }, Modifier.weight(1f)) }
                if (far != null) Field("يعادل بعملة الفاتورة", eq, { eq0 = it }, number = true, suffix = far)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("قبضه الناقل", Modifier.weight(1f)); Switch(byCar, { byCar = it; if (it && car.isEmpty()) chain.wanted = "car" }) }; if (byCar) Field("اسم الناقل", car, { car = it }, name = "car")
                Muted(if (!u.can("rc")) "يُحفظ المبلغ في «تحصيلات التسليم»، ومنها يُنشئ المحاسب وصل الاستلام." else if (owed.isEmpty()) "لا فاتورة غير مسددة لهذه الحمولة، فيُسجَّل المبلغ رصيداً دائناً للعميل." else "يُنشأ وصل استلام للعميل، ويبقى المبلغ في «تحصيلات التسليم» حتى يورّده من قبضه.")
            }
        }
    }
    if (ask) Confirm("تأكيد التسليم", warn, "تسليم رغم ذلك", false, { ask = false }) { save() }
}
