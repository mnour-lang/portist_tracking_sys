package com.portist.app

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.portist.core.*
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun SettingsScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; val can = u.can("settings"); var policy by remember { mutableStateOf("") }
    var foot by rememberSaveable { mutableStateOf<String?>(null) }; var was by rememberSaveable { mutableStateOf("") }; var look by remember { mutableStateOf<Look?>(null) }
    suspend fun load() { val l = model.look(); look = l; if (foot == null) { was = l.foot; foot = l.foot } }
    val first = loading(model, Unit) { if (can) load() }
    Page("الإعدادات", { nav.popBackStack() }, busy = busy.value, loading = first) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Links("", buildList {
            add(Go(Icons.Outlined.Password, "تغيير كلمة السر", "لحسابك ${ltr(u.login)}") { nav.go("password") })
            if (can) add(Go(Icons.Outlined.CurrencyExchange, "العملات وأسعار الصرف", d.currencies.joinToString("  ")) { nav.go("currencies") })
            if (u.can("backup")) add(Go(Icons.Outlined.Backup, "النسخ الاحتياطية", "نسخ الخادم واستعادتها") { nav.go("backups") })
        }) }
        item { LanguagePanel() }
        if (can) {
            item { Head("المحاسبة") }
            item { Panel { Title("متى يُحسب الإيراد في الأرباح"); POLICIES.forEach { (k, l) -> Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).selectable(d.policy == k, !busy.value, Role.RadioButton) { if (d.policy != k) policy = k }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { RadioButton(d.policy == k, null, enabled = !busy.value); Text(l) } } } }
            look?.let { l -> item { Head("المستندات المطبوعة") }; item { StampPanel(model, l.stamp, busy) { load() } } }
            foot?.let { v -> item { Panel { Title("السطر الأخير في كل ورقة"); Spacer(Modifier.height(6.dp)); Field("النص", v, { foot = it }, lines = 3); if (v != was) Button({ model.act(busy) { model.api.saveFooter(v.trim()); was = v.trim(); foot = was; model.say("حُفظ التذييل") } }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("حفظ التذييل") } } } }
        }
    } }
    if (policy.isNotEmpty()) Confirm("تغيير السياسة المحاسبية؟", "تتغير أرباح كل الشحنات المعروضة لكل المستخدمين في الموقع والتطبيق: يُحسب الإيراد ${POLICIES.first { it.first == policy }.second}. القيم المثبتة بالترحيل لا تتغير.", "تغيير", false, { policy = "" }) { val v = policy; model.act(busy) { model.api.savePolicy(v); model.sync(); model.say("تغيّرت السياسة المحاسبية") } }
}

/** الختم المطبوع: يُعرض على أبيض كما يظهر على الورق */
@Composable private fun StampPanel(model: AppModel, stamp: Bitmap?, busy: MutableState<Boolean>, reload: suspend () -> Unit) {
    val ctx = LocalContext.current; var new by remember { mutableStateOf<Bitmap?>(null) }; var reset by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) model.act(busy) { new = withContext(Dispatchers.IO) { Shrink.stamp(ctx, u) } } }
    @Composable fun show(b: Bitmap?) = Image(if (b == null) painterResource(R.drawable.stamp) else BitmapPainter(b.asImageBitmap()), tr("الختم"), Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Color.White).padding(12.dp).height(84.dp))
    Panel {
        Title("الختم"); Spacer(Modifier.height(6.dp)); show(stamp)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تغيير الصورة") }
            if (stamp != null) TextButton({ reset = true }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy.value) { Text("إعادة الختم الأصلي", maxLines = 1) }
        }
    }
    new?.let { b -> Sheet("الختم الجديد", { new = null }, "حفظ الختم", !busy.value, { new = null; model.act(busy) { model.api.saveStamp(withContext(Dispatchers.Default) { Shrink.png(b) }); reload(); model.say("تغيّر الختم في كل المستندات") } }) { show(b); Muted("يُطبع على فواتير ووصولات كل المستخدمين في الموقع والتطبيق. الأفضل صورة PNG بخلفية شفافة.") } }
    if (reset) Confirm("إعادة الختم الأصلي؟", "تُحذف صورة الختم الحالية، ويعود ختم الشركة الأصلي إلى كل المستندات.", "إعادة", false, { reset = false }) { model.act(busy) { model.api.saveStamp(""); reload(); model.say("عاد الختم الأصلي") } }
}

@Composable fun PasswordScreen(model: AppModel, back: () -> Unit) {
    var old by remember { mutableStateOf("") }; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }; val draft = rememberDraft(model, "كلمة السر لم تتغيّر بعد", doc("o" to old, "a" to a, "b" to b))
    FormPage("تغيير كلمة السر", back, "تغيير", busy.value, { model.act(busy) { val t = model.api.changePassword(old, a, model.selfDoc()); draft.done(); if (t.isNotEmpty()) model.keepSession(null, t); model.say("تغيّرت كلمة السر"); back() } }, old.isNotEmpty() && a.length >= 6 && a == b, draft = draft) {
        SecretField("كلمة السر الحالية", old) { old = it }; SecretField("كلمة السر الجديدة", a, if (a.isNotEmpty() && a.length < 6) "6 أحرف على الأقل" else null) { a = it }; SecretField("تكرار الجديدة", b, if (b.isNotEmpty() && b != a) "لا تطابق الأولى" else null) { b = it }
    }
}
@Composable private fun SecretField(label: String, v: String, error: String? = null, set: (String) -> Unit) { val stop = remember { Stop() }.join(v.isEmpty()); OutlinedTextField(v, set, Modifier.fillMaxWidth().boxed().then(stop.mark), label = { Text(label) }, singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium, colors = boxes(),
    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = stop.action), keyboardActions = stop.keys(LocalFocusManager.current)) }

// ---------- العملات وأسعار الصرف ----------
/** السعر كما يُقرأ: القوية بالدولار، والضعيفة بعدد وحداتها لكل دولار */
private fun worth(tok: String, r: Double) = if (tok == "$") "العملة الأساسية" else if (r <= 0) "بلا سعر" else if (r >= 1) ltr("1 $tok = ${short(r)} $") else ltr("1 $ = ${short(1 / r)} $tok")
private fun short(v: Double) = plain(Math.round(v * 1e4) / 1e4)
private fun change(p: Double?) = if (p == null) "جديد" else ltr(String.format(Locale.US, "%+.2f%%", p))

@Composable fun CurrenciesScreen(model: AppModel, d: Data, back: () -> Unit) {
    var ed by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(EMPTY) }; val busy = remember { mutableStateOf(false) }; val last by model.rates.collectAsStateWithLifecycle(); var found by remember { mutableStateOf<OnlineRates?>(null) }
    val extra = remember(d.invoices, d.receipts, d.ships, d.currency) { unlisted(d.currency, d.invoices.values, d.receipts.values, d.ships.values) }
    suspend fun save(c: Doc) { model.api.saveCurrency(c, Currencies(model.api.kv("pst_curr").getValue("pst_curr"))); model.sync() }
    Page("العملات", back, busy = busy.value, fab = { Fab("إضافة عملة") { ed = doc("tok" to "", "iso" to "", "ar" to "", "en" to "", "rate" to "", "on" to 1) } }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Panel {
            Title("الأسعار من الإنترنت")
            Muted(if (last.long("at") > 0) "آخر تحديث من هذا الجوال ${clock(last.long("at"))}" else "لم تُحدَّث من هذا الجوال بعد"); Credit(last.str("src"))
            Button({ model.act(busy) { found = model.onlineRates() } }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text(if (busy.value) "جارٍ الجلب…" else "جلب الأسعار ومراجعتها") }
            Toggle("تحديث يومي تلقائي", last.bool("auto"), { v -> model.act { model.keepRates(last.with("auto" to v)) } }, "أثناء فتح التطبيق على هذا الجوال، ولا يمسّ العملات الثابتة")
        } }
        if (extra.isNotEmpty()) item { Panel { Title("مستخدمة وليست في الجدول"); extra.forEach { t -> Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(t), Modifier.weight(1f)); TextButton({ model.act(busy) { save(doc("tok" to t, "iso" to "", "ar" to t, "en" to "", "rate" to "", "on" to 1)); model.say("أُضيفت العملة ${ltr(t)}. اكتب اسمها وسعرها") } }, enabled = !busy.value) { Text("إضافة") } } } } }
        item { Muted("السعر يُقترح تلقائياً في التكاليف والفواتير، ويمكن تعديله لكل مبلغ.") }
        items(d.currency.list, { it.str("tok") }) { c -> val r = c.num("rate"); Panel(onClick = { ed = c.with("id" to c.str("tok"), "rate" to if (r > 0) c.str("rate") else "") }) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Mark(ltr(c.str("tok"))); Column(Modifier.weight(1f).padding(start = 4.dp)) { Text(c.str("ar"), style = MaterialTheme.typography.titleSmall); Muted(worth(c.str("tok"), r)) }; if (c.bool("fix")) Tag("سعر ثابت"); if (c.str("on") == "0") Tag("موقوفة", Tone.BAD) } } }
    } }
    if (ed.isNotEmpty()) { val isNew = ed.str("id").isEmpty(); val tok = ed.str("tok"); val r = ed.num("rate")
        Sheet(if (isNew) "عملة جديدة" else "العملة ${ltr(tok)}", { ed = EMPTY }, "حفظ العملة", tok.isNotBlank() && (ed.str("ar").isNotBlank() || ed.str("en").isNotBlank()), { val c = ed; ed = EMPTY; model.act(busy) { try { save(c) } catch (e: ApiException) { ed = c; throw e }; model.say("حُفظت العملة") } }) {
            if (isNew) { Pair2 { Field("الرمز", tok, { ed = ed.with("tok" to it.take(6)) }, Modifier.weight(1f)); Field("ISO", ed.str("iso"), { ed = ed.with("iso" to it.take(4)) }, Modifier.weight(1f)) }; Muted("الرمز يُحفظ في الفواتير ولا يتغير بعد الإضافة. رمز ISO مثل USD يتيح تحديث السعر من الإنترنت.") }
            Field("الاسم", ed.str("ar"), { ed = ed.with("ar" to it) })
            if (isNew) Field("الاسم بالإنجليزية", ed.str("en"), { ed = ed.with("en" to it) }) else Pair2 { Field("الاسم بالإنجليزية", ed.str("en"), { ed = ed.with("en" to it) }, Modifier.weight(1.6f)); Field("ISO", ed.str("iso"), { ed = ed.with("iso" to it.take(4)) }, Modifier.weight(1f)) }
            if (tok != "$") {
                Field("قيمة 1 ${if (tok.isEmpty()) "وحدة" else own(tok)} بالدولار", ed.str("rate"), { ed = ed.with("rate" to it) }, rate = true); if (r > 0) Muted("1 دولار = ${ltr(short(1 / r))} ${ltr(tok)}")
                Toggle("سعر ثابت", ed.bool("fix"), { ed = ed.with("fix" to if (it) 1 else 0) }, "لا يغيّره التحديث من الإنترنت"); Toggle("تظهر في القوائم", ed.str("on") != "0", { ed = ed.with("on" to if (it) 1 else 0) })
            }
        }
    }
    found?.let { f -> val (list, miss) = remember(f) { rateChanges(d.currency, f.rates) }; var on by remember(f) { mutableStateOf(list.filter { !it.fixed }.map { it.cur.str("tok") }.toSet()) }
        Sheet("مراجعة الأسعار الجديدة", { found = null }, if (on.isEmpty()) "اختر عملة واحدة على الأقل" else "تطبيق على ${counted(on.size, "عملة واحدة", "عملتين", "عملات", "عملة")}", on.isNotEmpty(), { found = null; model.act(busy) { model.applyRates(list.filter { it.cur.str("tok") in on }, f); model.say("تحدّثت أسعار الصرف") } }) {
            Column { if (f.date.isNotEmpty()) Muted("أسعار يوم ${ltr(f.date)}"); Credit(f.source.name) }
            Column { list.forEach { x -> val t = x.cur.str("tok")
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { on = if (t in on) on - t else on + t }.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(t in on, null, Modifier.padding(end = 12.dp)); Column(Modifier.weight(1f)) { Text("${x.cur.str("ar")}${if (x.fixed) "، سعر ثابت" else ""}"); Muted("${worth(t, x.new)}${if (x.old > 0) "، وكان ${worth(t, x.old)}" else ""}") }; Text(change(x.percent), style = MaterialTheme.typography.bodyMedium)
                } } }
            if (list.isEmpty()) Notice("", listOf("لا عملة في الجدول لها رمز ISO يعرفه المصدر"))
            if (miss.isNotEmpty()) Muted("لا سعر لها في المصدر: ${ltr(miss.joinToString(", "))}")
        }
    }
}
/** مصدر الأسعار يشترط ذكره برابطه */
@Composable private fun Credit(src: String) { val s = RATE_SOURCES.firstOrNull { it.name == src } ?: return; val web = LocalUriHandler.current
    Text(ltr(s.credit), Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = tr("فتح موقع المصدر")) { runCatching { web.openUri(s.link) } }.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
