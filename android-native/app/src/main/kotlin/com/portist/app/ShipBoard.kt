package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.portist.core.*

/* لوحة المراحل، ونقل الشحنة بين مراحلها بتاريخ محدد، وتعديل التواريخ المسجلة */

private val COLUMNS = listOf(Stage.LOADED, Stage.TRANSIT, Stage.ARRIVED, Stage.CUSTOMS, Stage.SETTLING, Stage.DELIVERED)
private const val DONE_SHOWN = 12
fun canMove(sh: Doc, u: User) = u.can("ship") && !posted(sh) && rawStage(sh) != "dn"

/** عمود لكل مرحلة، يُتنقّل بينها بالسحب الجانبي */
@Composable fun ShipBoard(list: List<Doc>, d: Data, u: User, open: (String) -> Unit, move: (Doc) -> Unit, all: () -> Unit) {
    val by = remember(list) { list.groupBy(::stageOf) }
    LazyRow(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(COLUMNS, { it.key }) { st -> val l = by[st].orEmpty(); val shown = if (st == Stage.DELIVERED) l.take(DONE_SHOWN) else l
            Column(Modifier.width(290.dp).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) { Text(st.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text("${l.size}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, { it.str("code") }) { BoardCard(it, u, { open(it.str("code")) }, { move(it) }) }
                    if (l.isEmpty()) item { Muted("لا شحنات في هذه المرحلة", Modifier.padding(4.dp, 16.dp)) }
                    if (l.size > shown.size) item { TextButton(all, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("+${l.size - shown.size} أخرى في القائمة") } }
                }
            } }
    }
}
@Composable private fun BoardCard(sh: Doc, u: User, open: () -> Unit, move: () -> Unit) = Panel(onClick = open, pad = 12) {
    val cons = cargoOf(sh); val days = if (isLate(sh, today())) lateDays(sh.str("eta"), today()).toInt() else 0; val done = cons.count(::fullyDelivered)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(ltr(sh.str("code")), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (days > 0) Tag("متأخرة ${counted(days, "يوماً", "يومين", "أيام", "يوماً")}", Tone.BAD); if (posted(sh)) Icon(Icons.Outlined.Lock, "مُرحَّلة", Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(if (cons.isEmpty()) "لا حمولات" else cons[0].str("cust").ifEmpty { "—" } + if (cons.size > 1) " +${cons.size - 1}" else "", style = MaterialTheme.typography.bodyMedium); Muted(route(sh))
    Row { Muted(if (sh.str("eta").isEmpty()) "بلا موعد وصول" else "الوصول ${ltr(sh.str("eta"))}", Modifier.weight(1f)); Muted(MODES.firstOrNull { it.first == sh.str("mode") }?.second.orEmpty()) }
    if (cons.isNotEmpty() && done > 0) { Muted("سُلّمت $done من ${cons.size}", Modifier.padding(top = 6.dp)); Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).background(LocalSignals.current.line, CircleShape)) { Box(Modifier.fillMaxWidth(done / cons.size.toFloat()).fillMaxHeight().background(LocalSignals.current.done, CircleShape)) } }
    if (canMove(sh, u)) TextButton(move, Modifier.align(Alignment.End).heightIn(min = 48.dp)) { Text("نقل إلى مرحلة أخرى") }
}

private fun recorded(sh: Doc, s: Stage) = sh.docs("hist").firstOrNull { it.str("st") == s.key }?.str("date").orEmpty()
private fun orderNote(sh: Doc) = listOfNotNull(outOfOrder(sh)?.let { "تاريخ «${it.label}» أسبق من مرحلة سابقة لها" })

/** choose: يختار المستخدم المرحلة داخل النموذج (من اللوحة) */
@Composable fun MoveSheet(sh: Doc, first: Stage, choose: Boolean, close: () -> Unit, go: (Stage, String) -> Unit) {
    var to by rememberSaveable { mutableStateOf(first) }; val ahead = to.ordinal > Stage.of(rawStage(sh)).ordinal
    var date by rememberSaveable(to) { mutableStateOf(if (ahead) today() else recorded(sh, to).ifEmpty { today() }) }
    Sheet(if (choose) "نقل ${ltr(sh.str("code"))}" else "نقل ${ltr(sh.str("code"))} إلى «${to.label}»", close, "نقل", date.isNotEmpty(), { go(to, date) }) {
        if (choose) Chips(Stage.manual.filter { it.key != rawStage(sh) }.map { Triple(it, it.label, null as Int?) }, to) { to = it }
        DateField("تاريخ المرحلة", date, { date = it }); if (date.isNotEmpty()) Notice("راجع ترتيب التواريخ", orderNote(withStage(sh, to, date)))
        Muted("يصل إشعار للعملاء المرتبطين بالشحنة.")
    }
}

/** التواريخ المسجلة تُعدَّل من هنا؛ وتاريخ التسليم من عمليات التسليم نفسها */
@Composable fun DatesSheet(sh: Doc, edit: Boolean, busy: Boolean, close: () -> Unit, save: (Stage, String) -> Unit) = Drawer("تواريخ المراحل", close) {
    Stage.entries.filter { it != Stage.SETTLING }.forEach { s -> val x = recorded(sh, s)
        if (x.isEmpty()) Line(s.label, "لم تُسجَّل") else if (edit && !busy && s != Stage.DELIVERED) DateField(s.label, x, { v -> if (v.isNotEmpty() && v != x) save(s, v) }) else Line(s.label, ltr(x)) }
    if (posted(sh)) Line("الترحيل", ltr(sh.str("postedAt")))
    Notice("راجع ترتيب التواريخ", orderNote(sh))
}
