package com.portist.app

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
    Page("المستخدمون", { nav.popBackStack() }, actions = { IconButton({ nav.go("activity") }) { Icon(Icons.Outlined.History, "سجل العمليات") } }, fab = { Fab("مستخدم جديد", Icons.Outlined.PersonAdd) { nav.go("user", "new") } }) { p -> Refresh(model, d) {
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.str("id") }) { x -> val cust = x.str("role") == "cust"
                Panel(onClick = if (rules.canEdit(x)) { { nav.go("user", x.str("id")) } } else null) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Face(x.str("name").ifEmpty { x.str("user") }); Column(Modifier.weight(1f)) { Text(x.str("name").ifEmpty { x.str("user") }, style = MaterialTheme.typography.titleMedium); Muted(ltr(x.str("user")) + if (cust) "، ${x.strs("custIds").mapNotNull { d.customers.all[it]?.str("name") }.joinToString("، ") { own(it) }}" else if (!x.bool("admin")) "، ${counted(x.strs("perms").size, "صلاحية واحدة", "صلاحيتان", "صلاحيات", "صلاحية")}" else "") }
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
    val draft = rememberDraft(model, "بيانات المستخدم لم تُحفظ بعد", doc("x" to x, "pw" to pw))
    fun save() = model.act(busy) {
        val tok = model.api.saveUser(x, pw.trim(), rules); draft.done(); if (tok != null) model.keepSession(null, tok)
        model.sync(); model.say(if (isNew) "أُضيف المستخدم" else "حُفظت التعديلات"); back()
    }
    FormPage(if (isNew) "مستخدم جديد" else x.str("name"), back, "حفظ", busy.value, ::save, x.str("name").isNotBlank() && x.str("user").isNotBlank() && (!isNew || pw.length >= 6) && (pw.isEmpty() || pw.trim().length >= 6), draft = draft) {
        Field("الاسم", x.str("name"), { x = x.with("name" to it) }); Field("اسم الدخول", x.str("user"), { x = x.with("user" to it.trim()) }, enabled = !top)
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Field(if (isNew) "كلمة السر" else "كلمة سر جديدة", pw, { pw = it }, Modifier.weight(1f), error = if (pw.isNotEmpty() && pw.trim().length < 6) "6 أحرف على الأقل" else null); OutlinedButton({ pw = newPassword() }, Modifier.padding(top = 8.dp).heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium) { Text("توليد") } }
        if (pw.length >= 6) TextButton({ copyText(ctx, "${tr("اسم الدخول")}: ${x.str("user")}\n${tr("كلمة السر")}: ${pw.trim()}", true); model.say("نُسخت بيانات الدخول") }) { Icon(Icons.Outlined.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("نسخ بيانات الدخول") }
        else if (!isNew) Muted("اتركها فارغة لتبقى كلمة السر الحالية.")
        if (!top) Panel {
            Toggle("الحساب فعّال", rules.active(x), { x = x.with("active" to it) }, enabled = rules.canStop(old))
            if (!mine) Toggle("حساب عميل", cust, { x = if (it) x.with("role" to "cust", "admin" to false, "custIds" to x.strs("custIds"), "fin" to x.bool("fin")) else x.without("role") }, "يتابع شحناته فقط، من الموقع أو من التطبيق")
            if (!cust) Toggle("مدير", x.bool("admin"), { x = x.with("admin" to it) }, if (rules.canSetAdmin(old)) "كل الصلاحيات" else "يحدده المدير الأعلى فقط", rules.canSetAdmin(old))
        }
        if (cust) {
            Head("العملاء المرتبطون"); val ids = x.strs("custIds"); var add by rememberSaveable { mutableStateOf("") }
            ids.forEach { c -> Panel(pad = 8) { Row(verticalAlignment = Alignment.CenterVertically) { Text(d.customers.all[c]?.str("name") ?: "عميل محذوف", Modifier.weight(1f).padding(start = 8.dp)); IconButton({ x = x.with("custIds" to ids - c) }) { Icon(Icons.Outlined.Close, "إزالة العميل") } } } }
            SuggestField("أضف عميلاً من الدليل", add, { v -> val c = d.customers.all.values.firstOrNull { it.str("name") == v }; if (c != null) { x = x.with("custIds" to (ids + c.str("id")).distinct()); add = "" } else add = v }, d.customers.all.values.map { it.str("name") to it.str("code") })
            Panel { Toggle("يرى فواتيره ورصيده", x.bool("fin"), { x = x.with("fin" to it) }) }
        } else if (!x.bool("admin") && !top) {
            Head("الصلاحيات (${perms.size})")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PRESETS.forEach { (n, s) -> Hint(n) { x = x.with("perms" to PERMS.map { it.first }.filter { it in s }) } } }
            Panel { PERMS.forEach { (k, l) -> Toggle(l, k in perms, { on -> x = x.with("perms" to if (on) perms + k else perms - k) }) } }
        }
        if (!isNew && rules.canDelete(old)) TextButton({ del = true }, Modifier.fillMaxWidth()) { Text("حذف المستخدم", color = MaterialTheme.colorScheme.error) }
    }
    if (del) Confirm("حذف «${own(old.str("name"))}»؟", "يفقد الدخول فوراً، وتبقى الأعمال التي سجّلها. يمكنك إيقاف الحساب بدل حذفه.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteUser(old); model.sync(); model.say("حُذف المستخدم"); back() } }
}

@Composable fun ActivityScreen(model: AppModel, back: () -> Unit) {
    var all by remember { mutableStateOf<List<Doc>?>(null) }; var q by rememberSaveable { mutableStateOf("") }; val k = norm(q)
    val load = loading(model, Unit) { all = model.api.activity() }
    Page("سجل العمليات", back, loading = load) { p -> val list = all.orEmpty().filter { k.isEmpty() || norm("${it.str("n")} ${it.str("a")} ${it.str("r")}").contains(k) }
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchBox(q, { q = it }, "الموظف أو العملية أو الرقم") }
            items(list, { it.str("_id").ifEmpty { it.toString() } }) { x -> Panel(pad = 12) { Row { Text(x.str("a"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Muted(clock(x.long("t"))) }; Muted("${own(x.str("n").ifEmpty { x.str("u") })}  ${x.str("r").removeSuffix(" · تطبيق أندرويد")}") } }
            if (all != null && list.isEmpty()) item { if (k.isEmpty()) Empty("لا عمليات بعد", "يظهر هنا كل ما يضيفه الفريق ويعدّله") else Empty("لا نتائج مطابقة", "جرّب كلمة أخرى") }
        }
    }
}
