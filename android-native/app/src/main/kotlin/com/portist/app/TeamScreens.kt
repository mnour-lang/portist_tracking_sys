package com.portist.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.portist.core.*
import kotlinx.coroutines.delay

private val TASK_ST = listOf("open" to "مفتوحة", "doing" to "قيد التنفيذ", "done" to "منجزة"); private val PRIO = listOf("0" to "منخفضة", "1" to "عادية", "2" to "عالية")

@Composable fun TasksScreen(model: AppModel, u: User, nav: NavController) {
    var all by rememberSaveable { mutableStateOf(false) }; var list by remember { mutableStateOf<List<Doc>?>(null) }; val busy = remember { mutableStateOf(false) }; val t = today()
    fun load() = model.act(busy) { list = model.api.tasks(all) }
    LaunchedEffect(all) { load() }
    Page("المهام", { nav.popBackStack() }, busy = busy.value, fab = { ExtendedFloatingActionButton({ Text("مهمة جديدة") }, { Icon(Icons.Outlined.Add, "مهمة جديدة") }, { nav.go("task", "new") }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (u.can("tkm")) item { Chips(listOf(Triple(false, "مهامي", null as Int?), Triple(true, "كل الفريق", null)), all) { all = it } }
        items(list.orEmpty(), { it.str("id") }) { x -> val done = x.str("st") == "done"; val late = !done && x.str("due").let { it.isNotEmpty() && it < t }
            Panel(onClick = { nav.go("task", x.str("id")) }, pad = 8) { Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, { v -> model.act(busy) { model.api.saveTask(doc("id" to x.str("id"), "st" to if (v) "done" else "open")); list = model.api.tasks(all); model.refresh() } }, enabled = !busy.value)
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) { Text(x.str("title"), style = MaterialTheme.typography.titleSmall); Muted(listOf(x.str("wn"), if (x.str("due").isEmpty()) "" else "حتى ${ltr(x.str("due"))}").filter { it.isNotEmpty() }.joinToString("، ")) }
                if (late) Tag("متأخرة", Tone.BAD) else if (x.str("st") == "doing") Tag("قيد التنفيذ", Tone.WAIT); Spacer(Modifier.width(8.dp))
            } } }
        if (list?.isEmpty() == true) item { Empty("لا مهام", "أضف مهمة وأسندها لأحد الزملاء") }
    } }
}

@Composable fun TaskScreen(model: AppModel, u: User, id: String, nav: NavController) {
    val isNew = id == "new"; var x by rememberSaveable(stateSaver = DocSaver) { mutableStateOf(if (isNew) doc("title" to "", "body" to "", "who" to u.id, "due" to "", "prio" to 1, "st" to "open") else EMPTY) }; var staff by remember { mutableStateOf<List<Doc>>(emptyList()) }; val busy = remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }
    LaunchedEffect(id) { model.act(busy) { staff = model.api.staff(); if (!isNew && x.isEmpty()) x = (model.api.tasks(false) + if (u.can("tkm")) model.api.tasks(true) else emptyList()).firstOrNull { it.str("id") == id } ?: EMPTY } }
    fun set(k: String): (String) -> Unit = { x = x.with(k to it) }
    val mayEdit = isNew || u.can("tkm") || x.str("by") == u.id
    FormPage(if (isNew) "مهمة جديدة" else "مهمة", { nav.popBackStack() }, "حفظ المهمة", busy.value, { model.act(busy) { model.api.saveTask(x.with("prio" to x.num("prio"))); model.say("حُفظت المهمة"); nav.popBackStack(); model.refresh() } }, x.str("title").isNotBlank()) {
        Field("العنوان", x.str("title"), set("title"), enabled = mayEdit); if (!isNew) Pick("الحالة", x.str("st"), TASK_ST, set("st"), Modifier.fillMaxWidth())
        if (mayEdit) { Pick("المسؤول", x.str("who"), staff.map { it.str("id") to it.str("name") }, set("who"), Modifier.fillMaxWidth()); DateField("تاريخ الاستحقاق", x.str("due"), set("due")); Pick("الأولوية", x.str("prio"), PRIO, set("prio"), Modifier.fillMaxWidth()) } else Muted("أسندها ${x.str("byn")}")
        Field("التفاصيل", x.str("body"), set("body"), lines = 4, enabled = mayEdit)
        if (!isNew) { if (x.str("rt") == "shipment") OutlinedButton({ nav.go("ship", x.str("rid")) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Text("فتح الشحنة ${ltr(x.str("rid"))}") }; if (u.can("cm")) OutlinedButton({ nav.go("comments", "task", id, x.str("title").ifEmpty { "المهمة" }) }, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.medium) { Icon(Icons.AutoMirrored.Outlined.Comment, null); Spacer(Modifier.width(8.dp)); Text("التعليقات") }; if (mayEdit) TextButton({ del = true }, Modifier.fillMaxWidth()) { Text("حذف المهمة", color = MaterialTheme.colorScheme.error) } }
    }
    if (del) Confirm("حذف المهمة؟", "تختفي من قائمة المسؤول عنها أيضاً.", "حذف", true, { del = false }) { model.act(busy) { model.api.deleteTask(id); model.say("حُذفت المهمة"); nav.popBackStack(); model.refresh() } }
}

@Composable private fun Thread(model: AppModel, title: String, me: String, empty: String, back: () -> Unit, load: suspend () -> List<Doc>, send: suspend (String) -> Unit) {
    var list by remember { mutableStateOf<List<Doc>?>(null) }; var text by rememberSaveable { mutableStateOf("") }; val busy = remember { mutableStateOf(false) }; val st = rememberLazyListState(); val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { model.act { list = load() }; owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(6000); try { list = load() } catch (_: ApiException) {} } } }
    LaunchedEffect(list?.size) { list?.size?.let { if (it > 0) st.scrollToItem(0) } }
    Page(title, back, bottom = { Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp, 8.dp), verticalAlignment = Alignment.Bottom) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("اكتب رسالة") }, maxLines = 5, shape = MaterialTheme.shapes.medium); Spacer(Modifier.width(8.dp))
        FilledIconButton({ val b = text.trim(); model.act(busy) { send(b); text = ""; list = load() } }, Modifier.size(56.dp), enabled = text.isNotBlank() && !busy.value, shape = MaterialTheme.shapes.medium) { Icon(Icons.AutoMirrored.Outlined.Send, "إرسال") }
    } } }) { p ->
        if (list?.isEmpty() == true) Box(Modifier.padding(p)) { Empty("لا رسائل بعد", empty) }
        LazyColumn(Modifier.fillMaxSize().padding(p), st, PaddingValues(16.dp, 12.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) { items(list.orEmpty().asReversed(), { it.str("id") }) { m -> val mine = m.str("uid") == me
            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.Start else Alignment.End) { Column(Modifier.widthIn(max = 300.dp).background(if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium).padding(12.dp, 8.dp)) { if (!mine) Text(m.str("un"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(m.str("b").ifEmpty { m.str("body") }); Muted(clock(m.long("ts"))) } }
        } }
    }
}
@Composable fun CommentsScreen(model: AppModel, type: String, id: String, title: String, back: () -> Unit) = Thread(model, "تعليقات ${ltr(title)}", model.user.value?.id.orEmpty(), "اكتب ملاحظة يراها الفريق على هذا السجل", back, { model.api.comments(type, id) }, { model.api.addComment(type, id, it) })
@Composable fun ChatScreen(model: AppModel, u: User, id: String, title: String, back: () -> Unit) = Thread(model, title, u.id, "ابدأ المحادثة برسالة", back, { model.api.messages(id) }, { model.api.send(id, it) })

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ChatsScreen(model: AppModel, nav: NavController) {
    var j by remember { mutableStateOf(EMPTY) }; val busy = remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }; val me = model.user.value?.id
    LaunchedEffect(Unit) { model.act(busy) { j = model.api.chats() } }
    Page("الدردشة", { nav.popBackStack() }, busy = busy.value, fab = { ExtendedFloatingActionButton({ Text("محادثة جديدة") }, { Icon(Icons.Outlined.Add, "محادثة جديدة") }, { pick = true }) }) { p -> LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(j.docs("items"), { it.str("id") }) { c -> val l = c.obj("last"); val n = c.str("name").ifEmpty { "محادثة" }
        Panel(onClick = { nav.go("chat", c.str("id"), n) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(n, style = MaterialTheme.typography.titleSmall); Text(if (l.isEmpty()) "لا رسائل بعد" else "${l.str("by")}: ${l.str("b")}", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Column(horizontalAlignment = Alignment.End) { if (l.isNotEmpty()) Muted(clock(l.long("ts"))); if (c.long("un") > 0) Badge { Text(c.str("un")) } } } }
    } } }
    if (pick) ModalBottomSheet({ pick = false }) { LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { item { Head("اختر زميلاً") }; items(j.docs("staff").filter { it.str("id") != me }) { s -> Panel(onClick = { pick = false; model.act(busy) { nav.go("chat", model.api.openDm(s.str("id")), s.str("name")) } }) { Text(s.str("name")) } } } }
}
