package com.portist.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.util.AtomicFile
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.work.*
import com.portist.core.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

/**
 * قائمة الإرسال: كل عملية ميدانية تُكتب على الجوال قبل إرسالها، فلا تضيع بانقطاع الشبكة أو إغلاق التطبيق.
 * تبقى بعد تسجيل الخروج، ولا يراها أو يرسلها إلا صاحبها عند دخوله.
 */
class Outbox(private val app: PortistApp) {
    private val dir = File(app.filesDir, "outbox"); private val file = AtomicFile(File(dir, "list.json"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private val sending = Mutex()
    private val list = MutableStateFlow(try { Json.parseToJsonElement(String(file.readFully())).jsonArray.mapNotNull { FieldOp.of(it.jsonObject) } } catch (_: Exception) { emptyList() })
    /** عمليات ينتظر صاحبها نتيجتها في النموذج المفتوح: لا تظهر في القائمة ما لم تتعذر */
    private val watched = MutableStateFlow<Map<String, CompletableDeferred<Done?>>>(emptyMap())
    private val _done = MutableSharedFlow<Done>(extraBufferCapacity = 64)
    /** أثر كل عملية وصلت إلى الخادم */
    val done: SharedFlow<Done> = _done
    private val _sent = MutableSharedFlow<FieldOp>(extraBufferCapacity = 64)
    /** العملية نفسها حين تصل. من ينتظرها لا يكتفي بعدد ما بقي: قد تُضاف وتُرسل بين رسمتين فلا يراه يتغير */
    val sent: SharedFlow<FieldOp> = _sent
    fun of(user: String?): Flow<List<FieldOp>> = list.combine(watched) { l, w -> l.filter { it.by == user && it.id !in w } }.distinctUntilChanged()
    /** ما يمكن إرساله الآن: صور حمولة لم تصل إلى الخادم ومستنداتها تنتظرها */
    fun ready(): List<FieldOp> { val me = app.sessions.current?.user?.id; val l = list.value; return l.filter { o -> o.by == me && o.waiting && !(o.kind in FOLLOWS && l.any { it.kind == FieldOp.Kind.LOAD && it.id == o.args.str("cid") && !it.waiting }) } }
    fun refused(): List<FieldOp> { val me = app.sessions.current?.user?.id; return list.value.filter { it.by == me && !it.waiting } }

    @Synchronized private fun edit(f: (List<FieldOp>) -> List<FieldOp>) {
        val l = f(list.value); val b = JsonArray(l.map { it.toDoc() }).toString().toByteArray()
        try { dir.mkdirs(); val o = file.startWrite(); try { o.write(b); file.finishWrite(o) } catch (e: IOException) { file.failWrite(o); throw e } } catch (e: IOException) { throw ApiException("تعذر الحفظ على الجوال. تحقق من المساحة المتاحة فيه") }
        list.value = l
    }
    private fun set(o: FieldOp) = edit { l -> l.map { if (it.id == o.id) o else it } }
    private fun drop(ids: Set<String>) { edit { l -> l.filter { it.id !in ids } }; ids.forEach { id -> listOf("full", "thumb", "file").forEach { File(dir, "$id.$it").delete() } } }
    private fun photo(id: String): Pair<String, String>? = try { File(dir, "$id.full").readText() to File(dir, "$id.thumb").readText() } catch (_: IOException) { null }
    suspend fun thumb(id: String): Bitmap? = withContext(Dispatchers.IO) { photo(id)?.second?.let { val b = Base64.decode(it, Base64.DEFAULT); BitmapFactory.decodeByteArray(b, 0, b.size) } }

    /** ملف مستند ما زال على هذا الجوال */
    fun file(id: String): File? = File(dir, "$id.file").takeIf { it.exists() }

    /** يضيفها إلى القائمة ويرسلها في الخلفية. file: ملف المستند، يُنقل إلى جوار القائمة */
    suspend fun add(op: FieldOp, pic: Pair<String, String>? = null, file: File? = null) = withContext(Dispatchers.IO) { keep(op, pic, file); send() }
    private fun keep(op: FieldOp, pic: Pair<String, String>?, file: File? = null) {
        try { if (pic != null) { dir.mkdirs(); File(dir, "${op.id}.full").writeText(pic.first); File(dir, "${op.id}.thumb").writeText(pic.second) } } catch (e: IOException) { throw ApiException("تعذر حفظ الصورة على الجوال. تحقق من المساحة المتاحة فيه") }
        if (file != null) try { dir.mkdirs(); val to = File(dir, "${op.id}.file"); if (!file.renameTo(to)) { file.copyTo(to, true); file.delete() } } catch (e: IOException) { throw ApiException("تعذر حفظ الملف على الجوال. تحقق من المساحة المتاحة فيه") }
        edit { it + op }
    }
    fun send() { OutboxWorker.start(app); scope.launch { flush() } }

    /**
     * يحفظ العملية ثم يرسلها وينتظر نتيجتها. null: لا اتصال، فبقيت في القائمة.
     * رفض الخادم يُرمى لصاحبها وهو ما زال في النموذج، فيصححها ولا تبقى في القائمة.
     */
    suspend fun submit(op: FieldOp, pic: Pair<String, String>? = null): Done? {
        val w = CompletableDeferred<Done?>(); watched.update { it + (op.id to w) }
        try {
            withContext(Dispatchers.IO) { keep(op, pic) }
            if (app.getSystemService(ConnectivityManager::class.java).activeNetwork == null) { OutboxWorker.start(app); return null }
            scope.launch { flush() }
            // شبكة ضعيفة: لا يبقى الموظف واقفاً أمام النموذج، ويكمل الإرسال في الخلفية
            val d = withTimeoutOrNull(PATIENCE) { listOf(w.await()) } ?: if (release(op.id) == null) listOf(w.await()) else listOf(null)
            if (d[0] == null) OutboxWorker.start(app) else if (d[0]!!.note != null) withContext(Dispatchers.IO) { drop(setOf(op.id)) }
            return d[0]
        } catch (e: SessionExpired) { throw e } catch (e: ApiException) { withContext(NonCancellable + Dispatchers.IO) { drop(setOf(op.id)) }; throw e }
        finally { release(op.id) }
    }
    /** يعيد من ينتظرها إن وُجد؛ من يسحبها أولاً هو من يعلن نتيجتها */
    private fun release(id: String): CompletableDeferred<Done?>? { while (true) { val m = watched.value; val w = m[id] ?: return null; if (watched.compareAndSet(m, m - id)) return w } }

    /** يرسل عمليات صاحب الجلسة بترتيبها. انقطاع الاتصال يوقفها حتى المحاولة التالية */
    suspend fun flush() = sending.withLock { withContext(Dispatchers.IO) {
        while (true) {
            // المستندات آخراً: ملف كبير لا يؤخر تسليماً أو صورة
            val op = ready().let { l -> l.firstOrNull { it.kind != FieldOp.Kind.PAPER } ?: l.firstOrNull() } ?: break; val now = op.copy(tries = op.tries + 1)
            // يُكتب قبل الإرسال: إن أُغلق التطبيق في منتصفه فالمحاولة التالية تفحص ما وصل
            try { set(now) } catch (_: ApiException) { break }
            try {
                // ما وصل من ملف كبير يُكتب، فالمحاولة التالية تبدأ من بعده. ومن حفظ نموذجاً أثناءه وينتظر نتيجته يسبق بقية الملف
                val d = app.portist.perform(op, { file(op.id) }, { n -> try { set(now.copy(args = now.args.with("sent" to n))) } catch (_: ApiException) {}; if (watched.value.isNotEmpty() || op.id in leaving) throw MakeWay() }) { photo(op.id) }; if (d.note == null) drop(setOf(op.id)) else set(now.copy(state = FieldOp.State.REVIEW, note = d.note!!))
                _done.tryEmit(d); _sent.tryEmit(op); release(op.id)?.complete(d)
            } catch (e: CancellationException) { throw e }
            catch (_: MakeWay) { if (op.id in leaving) break }
            catch (e: NetworkException) { watched.value.keys.forEach { release(it)?.complete(null) }; break }
            catch (e: SessionExpired) { watched.value.keys.forEach { release(it)?.completeExceptionally(e) }; break }
            catch (e: Exception) {
                if (e !is ApiException) android.util.Log.e("Portist", "outbox", e)
                val x = e as? ApiException ?: ApiException("حدث خطأ غير متوقع أثناء الإرسال"); set(now.copy(state = FieldOp.State.REFUSED, note = x.message.orEmpty())); release(op.id)?.completeExceptionally(x)
            }
        }
    } }
    /** إعادة عملية رفضها الخادم */
    suspend fun retry(id: String) { withContext(Dispatchers.IO) { list.value.firstOrNull { it.id == id }?.let { set(it.copy(state = FieldOp.State.WAITING, note = "")) } }; flush() }
    /** حذف عملية من القائمة، ومع الحمولة صورها ومستنداتها. ينتظر انتهاء إرسال جارٍ */
    suspend fun discard(id: String) { leaving += id
        try { sending.withLock { withContext(Dispatchers.IO) { drop(list.value.filter { it.id == id || (it.kind in FOLLOWS && it.args.str("cid") == id) }.map { it.id }.toSet()) } } } finally { leaving -= id }
        if (ready().isNotEmpty()) scope.launch { flush() }
    }
    /** ما طُلب حذفه وما زال يُرسل: يتوقف بعد الجزء الجاري */
    private val leaving = java.util.Collections.synchronizedSet(HashSet<String>())
    private class MakeWay : Exception()

    private companion object { const val PATIENCE = 15_000L; val FOLLOWS = setOf(FieldOp.Kind.PHOTO, FieldOp.Kind.PAPER) }
}

/** يرسل ما بقي في القائمة عند عودة الشبكة ولو كان التطبيق مغلقاً */
class OutboxWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as PortistApp; val old = app.outbox.refused().map { it.id }.toSet(); app.outbox.flush()
        app.outbox.refused().firstOrNull { it.id !in old }?.let { if (!MainActivity.visible) InboxWorker.notify(app, 2, if (it.state == FieldOp.State.REFUSED) "لم يقبل الخادم عملية تحتاج مراجعتك" else "أُرسلت عملية وتحتاج مراجعتك", "${it.title}: ${it.note}") }
        return if (app.outbox.ready().isEmpty()) Result.success() else Result.retry()
    }
    companion object {
        fun start(c: Context) = WorkManager.getInstance(c).enqueueUniqueWork("outbox", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<OutboxWorker>().setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }
}

// ---------- الواجهة ----------
fun waitingText(n: Int) = counted(n, "عملية واحدة بانتظار الإرسال", "عمليتان بانتظار الإرسال", "عمليات بانتظار الإرسال", "عملية بانتظار الإرسال")
/** ما لم يصل إلى الخادم بعد: سطر واحد يفتح القائمة */
@Composable fun Waiting(d: Data, nav: NavController) {
    val bad = d.ops.filter { !it.waiting }; val n = d.ops.size - bad.size; if (d.ops.isEmpty()) return
    Panel(onClick = { nav.go("outbox") }, pad = 14) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Mark(if (bad.isEmpty()) Icons.Outlined.CloudUpload else Icons.Outlined.ErrorOutline, tint = if (bad.isEmpty()) LocalSignals.current.wait else MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f)) {
            Text(if (bad.isEmpty()) waitingText(n) else counted(bad.size, "عملية واحدة تحتاج مراجعتك", "عمليتان تحتاجان مراجعتك", "عمليات تحتاج مراجعتك", "عملية تحتاج مراجعتك"), style = MaterialTheme.typography.titleSmall)
            Muted(if (bad.isEmpty()) "محفوظة على هذا الجوال، وتُرسل وحدها عند عودة الشبكة" else bad[0].title)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), MaterialTheme.colorScheme.outline)
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun OutboxScreen(model: AppModel, d: Data, nav: NavController) {
    val busy = remember { mutableStateOf(false) }; var del by remember { mutableStateOf<FieldOp?>(null) }; val (wait, bad) = d.ops.partition { it.waiting }
    Page("قائمة الإرسال", { nav.popBackStack() }, busy = busy.value) { p ->
        LazyColumn(Modifier.fillMaxSize().padding(p), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (bad.isNotEmpty()) item { Head("تحتاج مراجعتك") }
            items(bad, { it.id }) { o -> Panel {
                OpHead(o); Text(o.note, Modifier.padding(top = 6.dp), color = if (o.state == FieldOp.State.REFUSED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    if (o.state == FieldOp.State.REFUSED) { Button({ model.act(busy) { model.outbox.retry(o.id); model.refreshNow() } }, enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("إعادة الإرسال") }; OutlinedButton({ del = o }, enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("حذف", color = MaterialTheme.colorScheme.error) } }
                    else Button({ model.act(busy) { model.outbox.discard(o.id) } }, enabled = !busy.value, shape = MaterialTheme.shapes.medium) { Text("تمت المراجعة") }
                    o.args.str("ship").let { s -> if (s.isNotEmpty() && s != "WH") TextButton({ nav.go("ship", s) }) { Text("فتح الشحنة") } }
                }
            } }
            if (wait.isNotEmpty()) item { Head("بانتظار الشبكة", action = "إرسال الآن") { model.act(busy) { model.outbox.flush(); if (model.outbox.ready().isEmpty()) model.refreshNow() else model.say("لا يوجد اتصال بالخادم. تُرسل وحدها عند عودة الشبكة") } } }
            items(wait, { it.id }) { o -> Panel { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { OpHead(o) }; IconButton({ del = o }, enabled = !busy.value) { Icon(Icons.Outlined.Close, "حذف ${term(o.title)}") } } } }
            if (d.ops.isEmpty()) item { Empty("وصل كل شيء إلى الخادم", "عند انقطاع الشبكة تُحفظ هنا التسليمات والحمولات الجديدة والصور والمستندات ونقل المراحل، ثم تُرسل وحدها", Icons.Outlined.CloudDone) }
            else item { Muted("بقية العمليات، كالفواتير والوصولات، تحتاج اتصالاً عند حفظها.") }
        }
    }
    del?.let { o -> Confirm("حذف العملية من القائمة؟", "${term(o.title)}\n\nلن تصل إلى الخادم، ولا يمكن استعادتها." + if (o.kind == FieldOp.Kind.LOAD) " تُحذف معها صورها ومستنداتها التي لم تُرسل." else "", "حذف", true, { del = null }) { model.act(busy) { model.outbox.discard(o.id) } } }
}
@Composable private fun OpHead(o: FieldOp) { Text(o.title, style = MaterialTheme.typography.titleSmall); Muted("سُجّلت ${clock(o.at)}") }
