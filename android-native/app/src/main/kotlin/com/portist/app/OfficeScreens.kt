package com.portist.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.portist.core.*

// ---------- المستخدمون ----------
@Composable fun UsersScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val rules = UserRules(d.users, u); val list = d.users.sortedWith(compareByDescending<Doc> { rules.top(it) }.thenByDescending { it.bool("admin") }.thenBy { it.str("role") }.thenBy { norm(it.str("name")) })
    Page("المستخدمون", { nav.popBackStack() }, actions = { IconButton({ nav.go("activity") }) { Icon(Icons.Outlined.History, "سجل العمليات") } }, fab = { ExtendedFloatingActionButton({ Text("مستخدم جديد") }, { Icon(Icons.Outlined.PersonAdd, "مستخدم جديد") }, { nav.go("user", "new") }) }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.str("id") }) { x -> val cust = x.str("role") == "cust"
                Panel(onClick = if (rules.canEdit(x)) { { nav.go("user", x.str("id")) } } else null) { Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(x.str("name").ifEmpty { x.str("user") }, style = MaterialTheme.typography.titleSmall); Muted(ltr(x.str("user")) + if (cust) "، ${x.strs("custIds").mapNotNull { d.customers.all[it]?.str("name") }.joinToString("، ")}" else if (!x.bool("admin")) "، ${counted(x.strs("perms").size, "صلاحية واحدة", "صلاحيتان", "صلاحيات", "صلاحية")}" else "") }
                    if (!rules.active(x)) Tag("موقوف", Tone.BAD) else if (rules.top(x)) Tag("المدير الأعلى", Tone.DONE) else if (x.bool("admin")) Tag("مدير", Tone.DONE) else Tag(if (cust) "حساب عميل" else "موظف")
                } } }
            if (list.isEmpty()) item { Empty("لا توجد بيانات", "اسحب للأسفل للتحديث") }
        }
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun UserEditScreen(model: AppModel, d: Data, me: User, id: String, back: () -> Unit) {
    val rules = UserRules(d.users, me); val isNew = id == "new"; val old = rememberSaveable(saver = DocSaver) { d.users.firstOrNull { it.str("id") == id } ?: doc("name" to "", "user" to "", "admin" to false, "active" to true, "perms" to listOf("ship", "deliver", "wh", "cm", "tk", "ch")) }
    var x by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(old) }; var pw by rememberSaveable { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }; val ctx = LocalContext.current
    val cust = x.str("role") == "cust"; val perms = x.strs("perms"); val top = rules.top(old); val mine = rules.isMe(old)
    fun save() = model.act(busy) {
        val tok = model.api.saveUser(x, pw.trim(), rules); if (tok != null) model.keepSession(null, tok)
        model.sync(); model.say(if (isNew) "أُضيف المستخدم" else "حُفظت التعديلات"); back()
    }
    FormPage(if (isNew) "مستخدم جديد" else x.str("name"), back, "حفظ", busy.value, ::save, x.str("name").isNotBlank() && x.str("user").isNotBlank() && (!isNew || pw.length >= 6) && (pw.isEmpty() || pw.trim().length >= 6)) {
        Field("الاسم", x.str("name"), { x = x.with("name" to it) }); Field("اسم الدخول", x.str("user"), { x = x.with("user" to it.trim()) }, enabled = !top)
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field(if (isNew) "كلمة السر" else "كلمة سر جديدة", pw, { pw = it }, Modifier.weight(1f), error = if (pw.isNotEmpty() && pw.trim().length < 6) "6 أحرف على الأقل" else null); OutlinedButton({ pw = newPassword() }, Modifier.padding(top = 8.dp).height(56.dp), shape = MaterialTheme.shapes.medium) { Text("توليد") } }
        if (pw.length >= 6) TextButton({ (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("بيانات الدخول", "اسم الدخول: ${x.str("user")}\nكلمة السر: ${pw.trim()}")); model.say("نُسخت بيانات الدخول") }) { Icon(Icons.Outlined.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("نسخ بيانات الدخول") }
        else if (!isNew) Muted("اتركها فارغة لتبقى كلمة السر الحالية.")
        if (!top) Panel {
            Toggle("الحساب فعّال", rules.active(x), { x = x.with("active" to it) }, enabled = rules.canStop(old))
            if (!mine) Toggle("حساب عميل", cust, { x = if (it) x.with("role" to "cust", "admin" to false, "custIds" to x.strs("custIds"), "fin" to x.bool("fin")) else x.without("role") }, "يدخل من الموقع ويتابع شحناته فقط")
            if (!cust) Toggle("مدير", x.bool("admin"), { x = x.with("admin" to it) }, if (rules.canSetAdmin(old)) "كل الصلاحيات" else "يحدده المدير الأعلى فقط", rules.canSetAdmin(old))
        }
        if (cust) {
            Head("العملاء المرتبطون"); val ids = x.strs("custIds"); var add by rememberSaveable { mutableStateOf("") }
            ids.forEach { c -> Panel(pad = 8) { Row(verticalAlignment = Alignment.CenterVertically) { Text(d.customers.all[c]?.str("name") ?: "عميل محذوف", Modifier.weight(1f).padding(start = 8.dp)); IconButton({ x = x.with("custIds" to ids - c) }) { Icon(Icons.Outlined.Close, "إزالة العميل") } } } }
            SuggestField("أضف عميلاً من الدليل", add, { v -> val c = d.customers.all.values.firstOrNull { it.str("name") == v }; if (c != null) { x = x.with("custIds" to (ids + c.str("id")).distinct()); add = "" } else add = v }, d.customers.all.values.map { it.str("name") to it.str("code") })
            Panel { Toggle("يرى فواتيره ورصيده", x.bool("fin"), { x = x.with("fin" to it) }) }
        } else if (!x.bool("admin") && !top) {
            Head("الصلاحيات (${perms.size})")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PRESETS.forEach { (n, s) -> SuggestionChip({ x = x.with("perms" to PERMS.map { it.first }.filter { it in s }) }, { Text(n) }) } }
            Panel { PERMS.forEach { (k, l) -> Toggle(l, k in perms, { on -> x = x.with("perms" to if (on) perms + k else perms - k) }) } }
        }
        if (!isNew && rules.canDelete(old)) TextButton({ del = true }, Modifier.fillMaxWidth()) { Text("حذف المستخدم", color = MaterialTheme.colorScheme.error) }
    }
    if (del) Confirm("حذف «${old.str("name")}»؟", "يفقد الدخول فوراً، وتبقى الأعمال التي سجّلها. يمكنك إيقاف الحساب بدل حذفه.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteUser(old); model.sync(); model.say("حُذف المستخدم"); back() } }
}

@Composable fun ActivityScreen(model: AppModel, back: () -> Unit) {
    var all by remember { mutableStateOf<List<Doc>?>(null) }; var q by rememberSaveable { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }; val k = norm(q)
    LaunchedEffect(Unit) { model.act(busy) { all = model.api.activity() } }
    Page("سجل العمليات", back, busy = busy.value) { p -> val list = all.orEmpty().filter { k.isEmpty() || norm("${it.str("n")} ${it.str("a")} ${it.str("r")}").contains(k) }
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchBox(q, { q = it }, "الموظف أو العملية أو الرقم") }
            items(list, { it.str("_id").ifEmpty { it.toString() } }) { x -> Panel(pad = 12) { Row { Text(x.str("a"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(clock(x.long("t"))) }; Muted("${x.str("n").ifEmpty { x.str("u") }}  ${x.str("r").removeSuffix(" · تطبيق أندرويد")}") } }
            if (all != null && list.isEmpty()) item { Empty("لا نتائج مطابقة", "جرّب كلمة أخرى") }
        }
    }
}

// ---------- الإعدادات ----------
@Composable fun SettingsScreen(model: AppModel, d: Data, u: User, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; val can = u.can("settings"); var foot by rememberSaveable { mutableStateOf<String?>(null) }; var was by rememberSaveable { mutableStateOf("") }; var policy by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (can && foot == null) model.act(busy) { was = model.api.scalars("pst_foot")["pst_foot"].orEmpty(); foot = was } }
    Page("الإعدادات", { nav.popBackStack() }, busy = busy.value) { p -> LazyColumn(Modifier.fillMaxSize().padding(p).imePadding(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Entry(Icons.Outlined.Password, "تغيير كلمة السر", "لحسابك ${ltr(u.login)}", 0) { nav.go("password") } }
        if (can) {
            item { Entry(Icons.Outlined.CurrencyExchange, "العملات وأسعار الصرف", d.currencies.joinToString("  "), 0) { nav.go("currencies") } }
            item { Panel { Text("متى يُحسب الإيراد في الأرباح", style = MaterialTheme.typography.titleSmall); POLICIES.forEach { (k, l) -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(d.policy == k, { if (d.policy != k) policy = k }, enabled = !busy.value); Text(l) } } } }
            foot?.let { v -> item { Panel { Text("تذييل المستندات المطبوعة", style = MaterialTheme.typography.titleSmall); Spacer(Modifier.height(10.dp)); Field("النص", v, { foot = it }, lines = 3); if (v != was) Button({ model.act(busy) { model.api.saveFooter(v.trim()); was = v.trim(); foot = was; model.say("حُفظ التذييل") } }, Modifier.fillMaxWidth().padding(top = 10.dp).height(48.dp), enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("حفظ التذييل") } } } }
        }
        if (u.can("backup")) item { Entry(Icons.Outlined.Backup, "النسخ الاحتياطية", "نسخ الخادم التلقائية واليدوية", 0) { nav.go("backups") } }
        if (u.can("users")) item { Entry(Icons.Outlined.History, "سجل العمليات", "من عدّل ماذا ومتى", 0) { nav.go("activity") } }
    } }
    if (policy.isNotEmpty()) Confirm("تغيير السياسة المحاسبية؟", "تتغير أرباح كل الشحنات المعروضة لكل المستخدمين في الموقع والتطبيق: يُحسب الإيراد ${POLICIES.first { it.first == policy }.second}. القيم المثبتة بالترحيل لا تتغير.", "تغيير", false, { policy = "" }) { val v = policy; model.act(busy) { model.api.savePolicy(v); model.sync(); model.say("تغيّرت السياسة المحاسبية") } }
}

@Composable fun PasswordScreen(model: AppModel, back: () -> Unit) {
    var old by remember { mutableStateOf("") }; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }
    FormPage("تغيير كلمة السر", back, "تغيير", busy.value, { model.act(busy) { val t = model.api.changePassword(old, a); if (t.isNotEmpty()) model.keepSession(null, t); model.say("تغيّرت كلمة السر"); back() } }, old.isNotEmpty() && a.length >= 6 && a == b) {
        SecretField("كلمة السر الحالية", old) { old = it }; SecretField("كلمة السر الجديدة", a, if (a.isNotEmpty() && a.length < 6) "6 أحرف على الأقل" else null) { a = it }; SecretField("تكرار الجديدة", b, if (b.isNotEmpty() && b != a) "لا تطابق الأولى" else null) { b = it }
    }
}
@Composable private fun SecretField(label: String, v: String, error: String? = null, set: (String) -> Unit) = OutlinedTextField(v, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = error != null, supportingText = error?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium,
    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))

@Composable fun CurrenciesScreen(model: AppModel, d: Data, back: () -> Unit) {
    var ed by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(EMPTY) }; val busy = remember { mutableStateOf(false) }
    Page("العملات", back, busy = busy.value, fab = { ExtendedFloatingActionButton({ Text("إضافة عملة") }, { Icon(Icons.Outlined.Add, "إضافة عملة") }, { ed = doc("tok" to "", "iso" to "", "ar" to "", "en" to "", "rate" to "", "on" to 1) }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Muted("السعر يُقترح تلقائياً في التكاليف والفواتير، ويمكن تعديله لكل مبلغ.") }
        items(d.currency.list, { it.str("tok") }) { c -> val r = c.num("rate"); Panel(onClick = { ed = c.with("id" to c.str("tok"), "rate" to if (r > 0) c.str("rate") else "") }) { Row(verticalAlignment = Alignment.CenterVertically) { Text(ltr(c.str("tok")), Modifier.width(52.dp), style = MaterialTheme.typography.titleMedium); Column(Modifier.weight(1f)) { Text(c.str("ar")); Muted(if (r <= 0) "بلا سعر" else if (r >= 1) ltr("1 ${c.str("tok")} = ${plain(r)} $") else ltr("1 $ = ${plain(Math.round(1 / r * 1e4) / 1e4)} ${c.str("tok")}")) }; if (c.str("on") == "0") Tag("موقوفة", Tone.BAD) } } }
    } }
    if (ed.isNotEmpty()) { val isNew = ed.str("id").isEmpty(); val tok = ed.str("tok"); val r = ed.num("rate")
        Sheet(if (isNew) "عملة جديدة" else "العملة ${ltr(tok)}", { ed = EMPTY }, "حفظ العملة", tok.isNotBlank() && (ed.str("ar").isNotBlank() || ed.str("en").isNotBlank()), { val c = ed; ed = EMPTY; model.act(busy) { try { model.api.saveCurrency(c, Currencies(model.api.kv("pst_curr").getValue("pst_curr"))) } catch (e: ApiException) { ed = c; throw e }; model.sync(); model.say("حُفظت العملة") } }) {
            if (isNew) { Pair2 { Field("الرمز", tok, { ed = ed.with("tok" to it.take(6)) }, Modifier.weight(1f)); Field("ISO", ed.str("iso"), { ed = ed.with("iso" to it.take(4)) }, Modifier.weight(1f)) }; Muted("الرمز يُحفظ في الفواتير ولا يتغير بعد الإضافة.") }
            Field("الاسم", ed.str("ar"), { ed = ed.with("ar" to it) })
            if (tok != "$") { Field("قيمة 1 ${tok.ifEmpty { "وحدة" }} بالدولار", ed.str("rate"), { ed = ed.with("rate" to it) }, rate = true); if (r > 0) Muted("1 دولار = ${ltr(plain(Math.round(1 / r * 1e4) / 1e4))} ${ltr(tok)}"); Toggle("تظهر في القوائم", ed.str("on") != "0", { ed = ed.with("on" to if (it) 1 else 0) }) }
        }
    }
}

@Composable fun BackupsScreen(model: AppModel, back: () -> Unit) {
    var all by remember { mutableStateOf<List<Doc>?>(null) }; val busy = remember { mutableStateOf(false) }; LaunchedEffect(Unit) { model.act(busy) { all = model.api.snapshots() } }
    Page("النسخ الاحتياطية", back, busy = busy.value, fab = { ExtendedFloatingActionButton({ Text("نسخة الآن") }, { Icon(Icons.Outlined.Backup, "نسخة الآن") }, { model.act(busy) { model.api.takeSnapshot(); all = model.api.snapshots(); model.say("حُفظت نسخة على الخادم") } }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Muted("استعادة نسخة وتصفير البيانات من الموقع فقط، لأنهما يستبدلان كل البيانات.") }
        items(all.orEmpty(), { it.str("id") }) { s -> val n = s.obj("n"); Panel { Row { Text(clock(s.long("ts")), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Tag(when (s.str("kind")) { "auto" -> "تلقائية"; "manual" -> "يدوية"; else -> "نسخة أمان" }) }; Muted("الشحنات ${n.long("shipments")}، الفواتير ${n.long("invoices")}، الوصولات ${n.long("receipts")}") } }
        if (all?.isEmpty() == true) item { Empty("لا توجد نسخ بعد", "تُحفظ نسخة تلقائية كل يوم") }
    } }
}
