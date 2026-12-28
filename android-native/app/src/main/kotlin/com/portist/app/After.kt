package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.*

/* الخطوة التالية بعد الحفظ: ما سُجّل، ثم الورقة التي تُرسل عادةً، دون البحث عنها */

/** ورقة نتجت عن الحفظ: عنوان زر إرسالها، ومكانها كما في صفحة الطباعة */
class Way(val send: String, val kind: String, val id: String, val sub: String = "-")
/** note: ما لم يكتمل ويحتاج متابعة */
class After(val title: String, val text: String, val papers: List<Way>, val note: String? = null)

/** وصل استلام: بعد دفعة على فاتورة، أو وصل كامل أو سريع */
fun paidBy(no: String, name: String, amount: String, note: String?) = After("حُفظ الوصل ${ltr(no)}", if (amount.isEmpty()) own(name) else "$amount من ${own(name)}", listOf(Way("إرسال الوصل", "receipt", no)), note)

/** تظهر فوق الصفحة التي عاد إليها المستخدم، وتبقى حتى يضغط «تم»: من أرسل قد يطبع أيضاً */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AfterSheet(model: AppModel, x: After, nav: NavController) {
    val ctx = LocalContext.current; val s = LocalSignals.current; val m = MaterialTheme.shapes.medium; val busy = remember(x) { mutableStateOf(false) }; var parcel by remember(x) { mutableStateOf<Parcel0?>(null) }; val close = { model.after = null }
    fun send(w: Way) = model.act(busy) {
        val (sheet, look) = coroutineScope { val l = async { model.look() }; model.sheet(w.kind, w.id, w.sub, model.data.value) to l.await() }
        parcel = withContext(Dispatchers.IO) { val p = sheet.make(Lang(sheet.lang)); try { Parcel0(listOf(ctx.out(PaperDraw(ctx, p, look).pdf(papers(ctx)))), "application/pdf", p.say) } catch (_: java.io.IOException) { throw ApiException("لا مساحة كافية لتجهيز الملف") } }
    }
    fun print(w: Way) { close(); nav.go("paper", w.kind, w.id, w.sub) }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) { Tray { Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp).navigationBarsPadding(), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Box(Modifier.size(48.dp).background(s.doneBg, CircleShape), Alignment.Center) { Icon(Icons.Outlined.Check, null, Modifier.size(26.dp), s.done) }
            Column(Modifier.weight(1f)) { Text(x.title, style = MaterialTheme.typography.titleLarge); if (x.text.isNotEmpty()) Muted(x.text) } }
        x.note?.let { Notice("", listOf(it)) }
        val one = x.papers.size == 1
        x.papers.forEachIndexed { i, w -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { val wide = Modifier.weight(1f).heightIn(min = 52.dp)
            if (i == 0) Button({ send(w) }, wide, !busy.value, m) { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy.value) "جارٍ التجهيز…" else w.send) } else OutlinedButton({ send(w) }, wide, !busy.value, m) { Text(w.send) }
            if (!one) Tool(Icons.Outlined.Print, "طباعة", 52.dp, !busy.value) { print(w) } } }
        Pair2 { val half = Modifier.weight(1f).heightIn(min = 52.dp); if (one) OutlinedButton({ print(x.papers[0]) }, half, !busy.value, m) { Text("طباعة") }; OutlinedButton(close, half, !busy.value, m) { Text("تم") } }
    } } }
    parcel?.let { ToWhatsApp(model, it) { parcel = null } }
}
