package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

/*
 * نسخ الخادم، وملف النسخة بصيغة الموقع نفسها (src/js/70-closing-backup.js) فيُفتح في الاثنين.
 * لا يدخل الملفَّ ستوك التصديرات ولا الصور ولا المستندات ولا حسابات المستخدمين. وملف الموقع قد تكون فيه المستندات، ويعيدها الموقع وحده.
 */
val SNAP_KINDS = mapOf("auto" to "تلقائية", "manual" to "يدوية", "pre-restore" to "قبل استعادة", "pre-reset" to "قبل تصفير", "pre-clear" to "قبل حذف الرموز", "pre-migrate" to "قبل ترحيل")

/** action: للمستندات التي لها أمر حفظ خاص، وغيرها من القيم المشتركة. perms: من يملك إحداها يقدر أن يضيف */
private class Kind(val key: String, val label: String, val action: String, vararg val perms: String)
private val KINDS = listOf(
    Kind("pst_inv", "الفواتير", "save", "inv"), Kind("pst_rc", "الوصولات", "rsave", "rc"), Kind("pst_ship", "الشحنات", "shsave", "ship"),
    Kind("pst_cust", "العملاء", "", "cust", "ship", "inv", "rc", "deliver", "wh"), Kind("pst_wh", "حمولات المستودع", "", "wh", "ship"), Kind("pst_qt", "عروض الأسعار", "", "qt"),
    Kind("pst_cod", "تحصيلات التسليم", "", "deliver", "rc"), Kind("pst_icost", "تكاليف الفواتير", "", "cost"), Kind("pst_prod", "الأصناف المحفوظة", "", "inv", "ship"),
    Kind("pst_tpl", "قوالب الأعمدة", "", "inv"), Kind("pst_curr", "العملات", "", "settings"),
)
private val ONES = listOf("pst_foot", "pst_stamp", "pst_revpol")
private const val LIMIT = 80 * 1024 * 1024

/** files: عدد مستندات الحمولات والشحنات في الملف */
class Backup(val at: String, val data: Doc, val stock: Boolean, val files: Int = 0) {
    fun rows(k: String): Map<String, JsonElement> = (data[k] as? JsonObject).orEmpty()
    fun text(): String = doc("app" to "portist", "v" to 1, "at" to at, "data" to data).toString()
}

/** يقرأ ملف الموقع أو التطبيق، أو ملف نسخة الخادم المضغوط الذي ينزّله الموقع */
fun readBackup(file: InputStream): Backup {
    val bad = ApiException("هذا ليس ملف نسخة احتياطية صالحاً")
    val j = try {
        val s = BufferedInputStream(file).apply { mark(2) }; val zip = s.read() == 0x1f && s.read() == 0x8b; s.reset()
        val b = (if (zip) GZIPInputStream(s) else s).readNBytesUpTo(LIMIT + 1)
        if (b.size > LIMIT) throw ApiException("الملف أكبر من أن يُفتح على الجوال. استورده من الموقع")
        Json.parseToJsonElement(b.toString(Charsets.UTF_8).removePrefix("\uFEFF")) as? JsonObject
    } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null } ?: throw bad
    if (j.str("app") == "portist" && j["data"] is JsonObject) return Backup(j.str("at"), j.obj("data"), "xs" in j, j.obj("docs").docs("items").size)
    if (j["t"] is JsonObject) return fromSnapshot(j)
    throw bad
}
private fun InputStream.readNBytesUpTo(n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(64 * 1024); while (o.size() < n) { val r = read(b); if (r < 0) break; o.write(b, 0, r) }; return o.toByteArray() }
private fun fromSnapshot(j: Doc): Backup {
    val t = j.obj("t"); val m = linkedMapOf<String, JsonElement>()
    for ((table, key) in listOf("invoices" to "pst_inv", "receipts" to "pst_rc", "shipments" to "pst_ship")) m[key] = JsonObject(t.docs(table).filter { it["data"] is JsonObject }.associate { it.str("code") to it.getValue("data") })
    val kv = t.docs("kv").filter { !it.bool("del") && it.str("k") != "pst_log" && it["v"].let { v -> v != null && v != JsonNull } }
    kv.filter { it.str("id").isNotEmpty() }.groupBy { it.str("k") }.forEach { (k, l) -> m[k] = JsonObject(l.associate { it.str("id") to it.getValue("v") }) }
    kv.filter { it.str("id").isEmpty() }.forEach { m[it.str("k")] = it.getValue("v") }
    return Backup(j.str("at"), JsonObject(m), listOf("xs_inv", "xs_exp", "xs_hs").any { t.docs(it).isNotEmpty() })
}

suspend fun Portist.snapshots(): List<Doc> = api.call("snaplist").docs("items")
suspend fun Portist.takeSnapshot(): String { val id = api.call("snapnow").str("id"); log("نسخة احتياطية على الخادم", ""); return id }
/** نسخة من الخادم بصيغة ملف الموقع */
suspend fun Portist.snapshotFile(id: String): Backup { val b = readBackup(Base64.getDecoder().decode(api.call("snapget", "id" to id).str("gz")).inputStream()); log("تصدير نسخة احتياطية", ""); return b }

/** أمر يستبدل البيانات كلها: انقطاعه لا يعني أنه لم يُنفّذ */
private suspend fun <T> whole(run: suspend () -> T): T = try { run() } catch (e: NetworkException) { throw ApiException("لم يصل رد الخادم، وقد تكون العملية تمت. حدّث البيانات وتأكد قبل المحاولة من جديد") }
suspend fun Portist.restoreSnapshot(s: Doc) { whole { api.call("snaprestore", "id" to s.str("id")) }; log("استعادة نسخة احتياطية", s.str("id")) }
/** يمسح كل البيانات بعد أن يأخذ الخادم نسخة أمان بنفسه */
suspend fun Portist.resetAll(settings: Boolean) { whole { api.call("resetall", "settings" to if (settings) 1 else 0) }; log("تصفير البيانات", if (settings) "مع الإعدادات" else "البيانات فقط") }

// ---------- استيراد ملف ----------
/** gone: حُذف من الخادم سابقاً، فلا تعيده إلا كتابة صريحة */
class ImportItem internal constructor(val k: String, val id: String, val v: JsonElement, internal val gone: Boolean)
class ImportPart internal constructor(val label: String, val total: Int, val missing: List<ImportItem>, val allowed: Boolean)
class ImportPlan internal constructor(val at: String, val parts: List<ImportPart>, val stock: Boolean, val files: Int, internal val dseq: Double) { val size get() = parts.filter { it.allowed }.sumOf { it.missing.size } }
class ImportResult(val added: Int, val existing: Int, val failed: List<String>)

/** يقارن الملف بما على الخادم الآن: يُضاف الناقص فقط، ولا يتغير موجود */
suspend fun Portist.planImport(b: Backup): ImportPlan = coroutineScope {
    val u = user(); fun need(k: String, p: String) = u.can(p) && b.rows(k).isNotEmpty()
    val inv = async { if (need("pst_inv", "inv")) invoices().keys else emptySet() }; val rc = async { if (need("pst_rc", "rc")) receipts().keys else emptySet() }; val sh = async { if (need("pst_ship", "ship")) shipments().keys else emptySet() }
    val kv = api.call("kvget", "since" to 0, "keys" to KINDS.filter { it.action.isEmpty() }.map { it.key } + ONES).docs("items"); val (gone, live) = kv.partition { it.bool("del") }.let { (a, l) -> a.map { it.str("k") to it.str("id") }.toSet() to l.map { it.str("k") to it.str("id") }.toSet() }
    val docs = mapOf("pst_inv" to inv.await(), "pst_rc" to rc.await(), "pst_ship" to sh.await())
    val parts = KINDS.map { k -> val all = b.rows(k.key).filter { (id, v) -> id.isNotBlank() && id.length <= 200 && v != JsonNull }; ImportPart(k.label, all.size, all.filter { (id, _) -> docs[k.key]?.let { id !in it } ?: ((k.key to id) !in live) }.map { (id, v) -> ImportItem(k.key, id, v, (k.key to id) in gone) }, u.can(*k.perms)) }
    val ones = ONES.filter { b.data.str(it).isNotEmpty() }
    ImportPlan(b.at, (parts + ImportPart("الختم والتذييل والسياسة", ones.size, ones.filter { (it to "") !in live }.map { ImportItem(it, "", b.data.getValue(it), (it to "") in gone) }, u.can("settings"))).filter { it.total > 0 }, b.stock, b.files, if (u.can("deliver", "ship")) b.data.num("pst_dseq") else 0.0)
}
/** الاستيراد لا يكرر شيئاً، فإن انقطع يكفي استيراد الملف نفسه مرة أخرى */
suspend fun Portist.importBackup(plan: ImportPlan, step: (Int) -> Unit = {}): ImportResult {
    val todo = plan.parts.filter { it.allowed }.flatMap { it.missing }; val act = KINDS.associate { it.key to it.action }; val gate = Semaphore(4)
    val added = AtomicInteger(); val existing = AtomicInteger(plan.parts.sumOf { it.total - it.missing.size }); val failed = Collections.synchronizedList(mutableListOf<String>())
    try {
        // الفواتير قبل الشحنات: المرحَّلة منها تمنع إضافة فواتيرها بعدها
        for ((k, l) in todo.filter { act[it.k].orEmpty().isNotEmpty() }.groupBy { it.k }.toList().sortedBy { (k, _) -> KINDS.indexOfFirst { it.key == k } }) coroutineScope { l.map { x -> async { gate.withPermit {
            try { api.call(act.getValue(k), "code" to x.id, "d" to x.v, "isNew" to true); step(added.incrementAndGet()) }
            catch (e: ExistsException) { existing.incrementAndGet() } catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e } catch (e: ApiException) { failed += "${ltr(x.id)}: ${e.message}" }
        } } }.awaitAll() }
        for (l in todo.filter { act[it.k].isNullOrEmpty() }.chunked(150)) { put(l.map { x -> op(x.k, x.id, x.v).let { if (x.gone) it else it.with("isNew" to 1) } }); step(added.addAndGet(l.size)) }
        if (plan.dseq > 0) put(op("pst_dseq", "", plan.dseq).with("max" to 1))
    } catch (e: NetworkException) { throw ApiException("انقطع الاتصال بعد إضافة ${added.get()} من ${todo.size}. استورد الملف نفسه مرة أخرى ليكمل الباقي، ولن يتكرر شيء") }
    log("استيراد نسخة احتياطية", "↑${added.get()}")
    return ImportResult(added.get(), existing.get(), failed.toList())
}

// ---------- سجل أخطاء النظام ----------
suspend fun Portist.systemLog(): List<Doc> = api.call("syslog").docs("items")
suspend fun Portist.clearSystemLog() { api.call("sysclear") }
/** عطل في التطبيق نفسه: يذهب إلى سجل الأخطاء في خادم الشركة فقط */
suspend fun Portist.reportCrash(message: String, stack: String) { api.call("errrep", "msg" to message.take(300), "stack" to stack.take(1200)) }

// ---------- تخزين الملفات ----------
/** old: ملفات ما زالت داخل قاعدة البيانات وينبغي نقلها إلى التخزين الخاص */
class Storage(val on: Boolean, val old: Int, val moved: Int)
private fun storage(j: Doc) = Storage(j.bool("on"), (j.num("photos") + j.num("files")).toInt(), j.num("inBlob").toInt())
suspend fun Portist.fileStorage(): Storage = storage(api.call("blobstat"))
/** ينقل على دفعات صغيرة ويعيد ما بقي */
suspend fun Portist.moveOldFiles(step: (Int) -> Unit = {}): Int { while (true) { val j = api.call("blobmigrate"); val s = storage(j); step(s.old); if (s.old == 0 || j.num("moved") == 0.0) return s.old } }
