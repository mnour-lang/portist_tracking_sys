package com.portist.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

/* ربط الفواتير بالحمولات: الربط بمعرّف الحمولة يبقى صحيحاً ولو تغيّر اسم العميل */

private fun inv(n: Int) = counted(n, "فاتورة واحدة", "فاتورتان", "فواتير", "فاتورة")

/** يظهر في قوائم المالية ما دامت فواتير تحتاج مراجعة */
fun LazyListScope.linksEntry(d: Data, u: User, nav: NavController) { if (u.can("inv") && d.links.isNotEmpty()) item { Entry(Icons.Outlined.Link, "مراجعة ربط الفواتير بالحمولات", "${inv(d.links.size)} للمراجعة", d.links.size.toLong()) { nav.go("links") } } }

@Composable fun LinksScreen(model: AppModel, d: Data, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; var edit by remember { mutableStateOf<LinkCase?>(null) }; val (clear, rest) = d.links.partition { it.cargo != null }
    Page("ربط الفواتير", { nav.popBackStack() }, busy = busy.value) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Muted("الفاتورة المربوطة بحمولتها تبقى ضمن ربح الشحنة ولو تغيّر الاسم التجاري للعميل.") }
        if (clear.isNotEmpty()) {
            item { Panel { Title("${inv(clear.size)} بالاسم فقط"); Muted("كل واحدة تطابق حمولة واحدة بوضوح"); Button({ model.act(busy) { try { val n = model.api.confirmLinks(clear); model.say("ثُبّت ربط ${inv(n)}") } finally { model.sync() } } }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تثبيت الربط للكل") } } }
            items(clear, { "c" + it.invoice.str("code") }) { CaseCard(it) { edit = it } }
        }
        if (rest.isNotEmpty()) { item { Head("تحتاج تحديد الحمولة") }; items(rest, { it.invoice.str("code") }) { CaseCard(it) { edit = it } } }
        if (d.links.isEmpty()) item { Empty("لا شيء للمراجعة", "كل الفواتير مربوطة بحمولاتها") }
    } }
    edit?.let { x -> LinkSheet(d, x.invoice, { edit = null }) { ship, cargo -> edit = null; model.act(busy) { model.api.linkInvoice(x.invoice.str("code"), ship, cargo); model.say("حُفظ ربط ${ltr(x.invoice.str("code"))}"); model.sync() } } }
}
@Composable private fun CaseCard(x: LinkCase, onClick: () -> Unit) = RecordCard(x.invoice.str("rcv").ifEmpty { "بلا اسم" }, money(x.invoice.num("t"), curOf(x.invoice)), listOf(x.invoice.str("code"), x.invoice.str("ship")).filter { it.isNotEmpty() }.joinToString(" · ") { ltr(it) }, onClick,
    more = { Text(x.cargo?.let { c -> "الحمولة: ${listOf(c.str("cust"), c.str("goods")).filter { it.isNotEmpty() }.joinToString("، ") { own(it) }}" } ?: x.issue.label, Modifier.padding(top = 4.dp), color = if (x.cargo == null) LocalSignals.current.wait else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) })

/** اختيار الشحنة ثم الحمولة. الشحنة الفارغة تعني فاتورة بلا شحنة */
@Composable fun LinkSheet(d: Data, i: Doc, close: () -> Unit, save: (String, String) -> Unit) {
    val key = d.customers.key(i.str("rcv")); var text by rememberSaveable { mutableStateOf(i.str("ship")) }; var cargo by rememberSaveable { mutableStateOf(i.str("cons")) }; val code = text.trim().uppercase(); val sh = d.ships[code]
    fun mine(s: Doc) = cargoOf(s).filter { key.isNotEmpty() && d.customers.key(it.str("cust")) == key }
    val opts = remember(d.ships) { d.ships.values.filter { !closed(it) }.sortedWith(compareByDescending<Doc> { mine(it).isNotEmpty() }.thenByDescending { it.str("code") }).map { s -> s.str("code") to cargoOf(s).map { it.str("cust") }.distinct().joinToString("، ") } }
    val cons = sh?.let(::cargoOf).orEmpty(); val now = if (cons.any { it.str("id") == cargo }) cargo else ""
    Sheet("ربط ${if (i.str("code").isEmpty()) "الفاتورة" else ltr(i.str("code"))} بشحنة", close, "حفظ الربط", code.isEmpty() || sh != null, { save(if (sh == null) "" else code, now) }, ask = false) {
        SuggestField("رقم الشحنة", text, { t -> text = t; cargo = d.ships[t.trim().uppercase()]?.let(::mine)?.singleOrNull()?.str("id").orEmpty() }, opts, error = if (code.isNotEmpty() && sh == null) "اختر من الاقتراحات" else null)
        if (sh != null) { Pick("الحمولة", now, listOf("" to "غير محددة (مطابقة بالاسم)") + cons.map { it.str("id") to listOf(it.str("cust"), it.str("goods")).filter { x -> x.isNotEmpty() }.joinToString("، ") { x -> own(x) } }, { cargo = it }, Modifier.fillMaxWidth()); if (now.isEmpty()) Muted("الربط بالاسم وحده يضيع إن تغيّر الاسم التجاري. اختر الحمولة لتثبيته") }
        else if (code.isEmpty()) Muted("بلا رقم تبقى الفاتورة خارج ربح الشحنات، وتُسجَّل عليها التكاليف مباشرة")
    }
}
