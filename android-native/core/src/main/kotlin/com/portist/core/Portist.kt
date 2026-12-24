package com.portist.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class Session(val token: String, val user: User, val raw: Doc)
data class DeliveryInput(val packs: Double, val date: String, val by: String, val idn: String, val note: String, val cash: Cash? = null)
/** eq: ما يعادله المبلغ بعملة الفاتورة إن اختلفت */
data class Cash(val amount: Double, val cur: String, val carrier: String, val eq: Double = 0.0)
/** receipt: وصل الاستلام إن أُنشئ، وnote: ما لم يكتمل بعد تسجيل التسليم */
data class Delivered(val ship: Doc, val no: String, val receipt: String = "", val note: String? = null)
data class Photo(val id: String, val cid: String, val by: String, val ts: Long)

/** كل عمليات التطبيق على الخادم */
class Portist(internal val api: Api, private val me: () -> User?) {
    internal val writes = Mutex()
    internal fun today() = LocalDate.now().toString()
    internal fun user() = me() ?: throw SessionExpired()

    // ---------- الدخول ----------
    suspend fun login(login: String, password: String): Session {
        val salt = api.anonymous("usalt", "user" to login).str("salt")
        val j = try { api.anonymous("ulogin", "u" to login, "uh" to sha256("$salt|$password")) }
        catch (e: ApiException) { if (e.message!!.contains("غير مصرّح")) throw ApiException("اسم الدخول أو كلمة السر غير صحيحة") else throw e }
        val u = j.obj("user")
        return Session(j.str("tok"), User.of(u), u)
    }

    // ---------- القراءة ----------
    suspend fun signature() = api.call("sig").str("sig")
    suspend fun shipments(): Map<String, Doc> = api.call("shlist").docs("items").associate { it.str("code") to it.obj("d").with("code" to it.str("code")) }
    suspend fun invoices(): Map<String, Doc> = api.call("list").docs("items").associateBy { it.str("code") }
    suspend fun receipts(): Map<String, Doc> = api.call("rlist").docs("items").associateBy { it.str("code") }
    suspend fun invoice(code: String) = api.call("get", "code" to code).obj("d")
    suspend fun receipt(code: String) = api.call("rget", "code" to code).obj("d")
    suspend fun kv(vararg keys: String): Map<String, Map<String, Doc>> {
        val it = api.call("kvget", "since" to 0, "keys" to keys.toList()).docs("items").filter { !it.bool("del") }
        return keys.associateWith { k -> it.filter { x -> x.str("k") == k }.associate { x -> x.str("id") to (x["v"] as? Doc ?: doc("v" to x["v"])) } }
    }

    /** القيم المشتركة المفردة: تُحفظ بلا معرّف */
    suspend fun scalars(vararg keys: String): Map<String, String> = api.call("kvget", "since" to 0, "keys" to keys.toList()).docs("items").filter { !it.bool("del") && it.str("id").isEmpty() }.associate { it.str("k") to it.str("v") }

    internal suspend fun put(vararg ops: Doc) = put(ops.toList())
    internal suspend fun put(ops: List<Doc>) {
        val j = api.call("kvput", "ops" to ops)
        if (j.strs("denied").any { it != "pst_log" }) throw ApiException("لا تملك صلاحية هذا التعديل")
    }
    /** سجل العمليات في الموقع؛ تعذّره لا يُفشل العملية نفسها */
    internal suspend fun log(action: String, ref: String) {
        val u = user(); val id = newId("")
        try { put(doc("k" to "pst_log", "id" to id, "v" to doc("t" to System.currentTimeMillis(), "u" to u.login, "n" to u.name, "a" to action, "r" to "$ref · تطبيق أندرويد", "_id" to id))) } catch (_: ApiException) {}
    }

    // ---------- الشحنات ----------
    suspend fun nextShipmentCode() = api.call("shnext").str("code")

    private fun validate(d: Doc) {
        for (c in cargoOf(d)) {
            if (c.str("cust").isBlank()) throw ApiException("اكتب اسم العميل لكل حمولة")
            if (c.num("pk") <= 0) throw ApiException("اكتب عدد الطرود لحمولة «${own(c.str("cust"))}»")
            if (c.num("pk") < deliveredPk(c)) throw ApiException("عدد الطرود أقل مما سُلّم من حمولة «${own(c.str("cust"))}»")
        }
    }
    internal suspend fun store(d0: Doc, isNew: Boolean): Doc {
        val d = d0.with("ts" to System.currentTimeMillis(), "stat" to rawStage(d0))
        val j = api.call("shsave", "code" to d.str("code"), "d" to d, "isNew" to isNew)
        return d.with("ver" to j.long("ver"))
    }
    suspend fun createShipment(head: Doc): Doc = writes.withLock {
        val base = doc("mode" to "sea", "bl" to "", "cont" to "", "car" to "", "from" to "", "to" to "", "sd" to "", "eta" to "", "freight" to "", "cur" to "$", "notes" to "",
            "st" to "ld", "hist" to listOf(doc("st" to "ld", "date" to today())), "costs" to emptyList<Doc>(), "cons" to emptyList<Doc>())
        var d = JsonMerge(base, head)
        repeat(3) {
            d = d.with("code" to nextShipmentCode())
            try { return@withLock store(d, true).also { log("حفظ شحنة", it.str("code")) } } catch (_: ExistsException) {}
        }
        throw ApiException("تعذر حجز رقم للشحنة. أعد المحاولة")
    }
    /** يبني التعديل على النسخة المعروضة؛ إن تغيّرت على الخادم يُرفض (ConflictException) ولا يُكتب فوقها */
    suspend fun saveShipment(d: Doc, action: String = "حفظ شحنة"): Doc = writes.withLock {
        validate(d); store(d, false).also { log(action, d.str("code")) }
    }
    suspend fun moveStage(sh: Doc, st: Stage, date: String = today()): Doc {
        if (rawStage(sh) == "dn") throw ApiException("الشحنة مسلّمة بالكامل")
        return saveShipment(withStage(sh, st, date), "تغيير حالة شحنة")
    }
    suspend fun saveCargo(sh: Doc, c: Doc): Doc {
        if (posted(sh)) throw ApiException("الشحنة مُرحَّلة والحمولات مقفلة")
        val L = cargoOf(sh)
        val n = if (L.any { it.str("id") == c.str("id") }) L.map { if (it.str("id") == c.str("id")) c else it } else L + c
        val saved = saveShipment(sh.with("cons" to n), "حفظ حمولة")
        return saved
    }
    suspend fun removeCargo(sh: Doc, id: String): Doc {
        if (posted(sh)) throw ApiException("الشحنة مُرحَّلة والحمولات مقفلة")
        val c = cargoOf(sh).first { it.str("id") == id }
        if (c.docs("dl").isNotEmpty()) throw ApiException("لا يمكن حذف حمولة لها تسليمات مسجلة")
        val saved = saveShipment(sh.with("cons" to cargoOf(sh).filter { it.str("id") != id }), "حذف حمولة")
        // حمولة المستودع تعود إليه مع صورها
        if (c.str("wid").isNotEmpty()) kv("pst_wh")["pst_wh"]?.get(c.str("wid"))?.let { r ->
            api.call("phmove", "fs" to sh.str("code"), "fc" to id, "ts" to "WH", "tc" to r.str("id"))
            put(doc("k" to "pst_wh", "id" to r.str("id"), "v" to r.with("ship" to "", "cons" to "")))
        }
        return saved
    }

    /**
     * يسجّل التسليم على آخر نسخة من الشحنة؛ والمبلغ المقبوض يُحفظ في «تحصيلات التسليم»، ومعه وصل استلام إن كان المستخدم يملك صلاحيته.
     * key معرّف يُكتب مع كل أثر: إعادة المحاولة بالمعرّف نفسه بعد انقطاع الرد تكمل ما نقص ولا تكرر ما حُفظ.
     */
    suspend fun deliver(code: String, cargoId: String, f: DeliveryInput, owed: String, key: String = newId("d")): Delivered {
        if (f.packs <= 0) throw ApiException("اكتب عدد الطرود")
        if (f.cash != null && f.cash.amount <= 0) throw ApiException("اكتب المبلغ المقبوض")
        var no = ""; var saved = EMPTY; var c = EMPTY; var before = false
        for (i in 0 until 3) {
            val all = shipments(); val sh = all[code] ?: throw ApiException("الشحنة ${ltr(code)} غير موجودة. ربما حُذفت من جهاز آخر")
            c = cargoOf(sh).firstOrNull { it.str("id") == cargoId } ?: throw ApiException("حُذفت هذه الحمولة من الشحنة ${ltr(code)}")
            val done = c.docs("dl").firstOrNull { it.str("uid") == key }; if (done != null) { no = done.str("no"); saved = sh; before = true; break }
            if (f.packs > leftPk(c)) throw ApiException(if (leftPk(c) > 0) "أكبر من المتبقي (${qty(leftPk(c))})" else "سُلّمت هذه الحمولة كاملة من قبل")
            if (no.isEmpty()) {
                val used = (api.call("kvget", "since" to 0, "keys" to listOf("pst_dseq")).docs("items").firstOrNull()?.num("v") ?: 0.0).toLong()
                val inDocs = all.values.flatMap(::cargoOf).flatMap { it.docs("dl") }.mapNotNull { Regex("^DL-(\\d+)$").find(it.str("no"))?.groupValues?.get(1)?.toLongOrNull() }.maxOrNull() ?: 0
                val n = maxOf(used, inDocs) + 1; put(doc("k" to "pst_dseq", "id" to "", "v" to n, "max" to 1)); no = "DL-" + n.toString().padStart(4, '0')
            }
            val x = doc("no" to no, "date" to f.date, "pk" to f.packs, "by" to f.by.trim(), "idn" to f.idn.trim(), "note" to f.note.trim(), "owed" to owed, "paid" to (f.cash?.let { money(it.amount, it.cur) } ?: ""), "uid" to key)
            var d = sh.with("cons" to cargoOf(sh).map { if (it.str("id") == cargoId) it.with("dl" to it.docs("dl") + x) else it })
            if (rawStage(d) == "dn") d = d.with("hist" to d.docs("hist").filter { it.str("st") != "dn" } + doc("st" to "dn", "date" to f.date))
            // عُدّلت الشحنة بين القراءة والحفظ: يُعاد التسليم على نسختها الجديدة
            try { saved = saveShipment(d, "تسليم $no"); break } catch (e: ConflictException) { if (i == 2) throw e }
        }
        if (f.cash == null) return Delivered(saved, no)
        val id = "cod$key"
        // isNew: لا يكتب فوق تحصيل حُفظ في محاولة سابقة، فقد يكون المحاسب تابعه منذئذ
        try { put(doc("k" to "pst_cod", "id" to id, "isNew" to 1, "v" to doc("id" to id, "ship" to code, "cid" to cargoId, "cust" to c.str("cust"), "dl" to no, "date" to f.date, "by" to user().name, "rc" to "", "rems" to emptyList<Doc>(), "ts" to System.currentTimeMillis(),
            "amt" to f.cash.amount, "cur" to f.cash.cur, "holder" to if (f.cash.carrier.isBlank()) "staff" else "car", "car" to f.cash.carrier.trim(), "eq" to if (f.cash.eq > 0) r2(f.cash.eq) else ""))) }
        catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e }
        catch (e: ApiException) { return Delivered(saved, no, note = "سُجّل التسليم ${ltr(no)}، لكن تعذّر حفظ المبلغ المقبوض ${money(f.cash.amount, f.cash.cur)}: ${e.message}") }
        if (!before) log("قبض عند التسليم", "$no · $code · ${money(f.cash.amount, f.cash.cur)}")
        if (!user().can("rc")) return Delivered(saved, no)
        return try { receiptForCash(id).let { Delivered(saved, no, it.no, it.note) } } catch (e: SessionExpired) { throw e } catch (e: NetworkException) { throw e }
        catch (e: ApiException) { Delivered(saved, no, note = "سُجّل التسليم ${ltr(no)} والمبلغ، ولم يُنشأ وصل الاستلام: ${e.message}. أنشئه من «تحصيلات التسليم»") }
    }

    // ---------- العملاء ----------
    /** يكمل رقم العميل برمز دولته ولا يمس بقية سجله. رقم غيّره غيرنا في هذه الأثناء يبقى كما كتبه */
    suspend fun setPhone(id: String, old: String, full: String) {
        val c = kv("pst_cust")["pst_cust"]!![id] ?: return; if (c.str("phone") != old) return
        put(doc("k" to "pst_cust", "id" to id, "v" to c.with("phone" to withPhone(old, full)))); log("تعديل عميل", c.str("name"))
    }
    suspend fun saveCustomer(c0: Doc, existing: Customers): Doc {
        val name = c0.str("name").trim(); val id = c0.str("id")
        if (name.isEmpty()) throw ApiException("اسم العميل مطلوب")
        existing.find(name)?.let { if (it.str("id") != id) throw ApiException("الاسم مستخدم للعميل «${own(it.str("name"))}»") }
        val code = c0.str("code").trim().ifEmpty { existing.nextCode() }
        existing.byCode(code)?.let { if (it.str("id") != id) throw ApiException("الكود مستخدم للعميل «${own(it.str("name"))}»") }
        val old = existing.all[id]
        var c = c0.with("name" to name, "code" to code)
        if (old == null) c = c.with("id" to newId("c"), "ts" to System.currentTimeMillis())
        else if (norm(old.str("name")) != norm(name)) c = c.with("aliases" to (old.strs("aliases") + old.str("name")).distinct())   // الاسم القديم يبقى مرتبطاً بفواتيره
        put(doc("k" to "pst_cust", "id" to c.str("id"), "v" to c))
        log(if (old == null) "إضافة عميل" else "تعديل عميل", name)
        return c
    }

    // ---------- المستودع ----------
    /** فحص الحمولة قبل حفظها أو وضعها في قائمة الإرسال؛ يعيد عميلها المرسل وسطورها المكتوبة */
    fun checkLoad(r: Doc, customers: Customers): Pair<Doc, List<Doc>> {
        val cust = customers.find(r.str("cu")) ?: customers.byCode(r.str("cu")) ?: throw ApiException("اختر العميل المرسل من العملاء المسجلين")
        if (cust.str("code").isBlank()) throw ApiException("العميل بلا كود. عيّن له كوداً أولاً")
        if (r.str("rcN").isBlank()) throw ApiException("اكتب اسم المستلم")
        val lines = r.docs("lines").filter { it.num("n") != 0.0 || it.num("kg") != 0.0 || it.num("l") != 0.0 || it.str("u").isNotBlank() }
        if (loadTotals(lines).pk <= 0) throw ApiException("أدخل عدد القطع")
        checkAmounts(r.num("pr"), r.num("pd")); return cust to lines
    }
    /** key: معرّف الحمولة الجديدة، يُحجز على الجوال قبل الإرسال كي لا تتكرر عند إعادة المحاولة */
    suspend fun saveLoad(r0: Doc, customers: Customers, all: Map<String, Doc>, key: String = newId("c")): Doc {
        val (cust, lines) = checkLoad(r0, customers); val t = loadTotals(lines)
        val isNew = r0.str("id").isEmpty()
        val code = r0.str("code").ifBlank { api.call("whnext", "cc" to cust.str("code")).str("code") }
        val id = r0.str("id").ifEmpty { key }
        if (all.values.any { it.str("id") != id && norm(it.str("code")) == norm(code) }) throw ApiException("كود الحمولة مستخدم لحمولة أخرى")
        val r = r0.with("id" to id, "code" to code, "cu" to cust.str("name"), "cc" to cust.str("code"), "ci" to cust.str("id"), "lines" to lines,
            "pk" to t.pk, "cbm" to t.cbm, "kg" to t.kg, "by" to user().name, "ts" to System.currentTimeMillis(), "date" to r0.str("date").ifEmpty { today() })
            .let { if (isNew) JsonMerge(doc("ship" to "", "cons" to "", "snP" to cust.str("phone"), "snA" to cust.str("addr"), "nt" to "", "goods" to "", "rcP" to "", "rcC" to "", "rcA" to "", "pr" to "", "pd" to "", "pcu" to "$"), it) else it }
        put(doc("k" to "pst_wh", "id" to id, "v" to r))
        log("حفظ حمولة مستودع", code)
        return r
    }
    /**
     * يضيف حمولات من المستودع إلى شحنة غير مُرحَّلة: تُحفظ الشحنة مرة واحدة، ثم تنتقل صور كل حمولة ويُكتب مكانها الجديد.
     * إعادة المحاولة بعد انقطاع الرد تكمل ما نقص ولا تضيف الحمولة مرتين.
     */
    suspend fun loadIntoShipment(ids: Collection<String>, sh: Doc): Doc {
        if (posted(sh)) throw ApiException("الشحنة مُرحَّلة والحمولات مقفلة")
        val code = sh.str("code"); val (wh, ships) = coroutineScope { val a = async { kv("pst_wh").getValue("pst_wh") }; val b = async { shipments() }; a.await() to b.await() }
        val loads = ids.map { wh[it] ?: throw ApiException("هذه الحمولة لم تعد في المستودع") }
        loads.forEach { r -> loadedIn(r, ships)?.let { if (it != code) throw ApiException("الحمولة ${ltr(r.str("code"))} محمّلة في الشحنة ${ltr(it)}") } }
        val has = cargoOf(sh).map { it.str("wid") }.toSet(); val new = loads.filter { it.str("id") !in has }.map(::cargoFrom)
        val saved = if (new.isEmpty()) sh else saveShipment(sh.with("cons" to cargoOf(sh) + new), "حفظ حمولة")
        val at = cargoOf(saved).associate { it.str("wid") to it.str("id") }
        loads.forEach { r -> api.call("phmove", "fs" to "WH", "fc" to r.str("id"), "ts" to code, "tc" to at.getValue(r.str("id"))) }
        put(loads.map { r -> doc("k" to "pst_wh", "id" to r.str("id"), "v" to r.with("ship" to code, "cons" to at.getValue(r.str("id")))) })
        return saved
    }
    suspend fun loadIntoShipment(r: Doc, sh: Doc): Doc = loadIntoShipment(listOf(r.str("id")), sh)
    private fun cargoFrom(r: Doc): Doc {
        fun n(k: String) = r.num(k).let { if (it == 0.0) "" else js(it).toString() }
        return doc("id" to newId("c"), "cust" to r.str("cu"), "custOk" to true, "goods" to r.str("goods"), "pk" to n("pk"), "cbm" to n("cbm"), "kg" to n("kg"), "sm" to "", "inv" to "", "dl" to emptyList<Doc>(),
            "snN" to r.str("cu"), "snP" to r.str("snP"), "snA" to r.str("snA"), "rcN" to r.str("rcN"), "rcP" to r.str("rcP"), "rcC" to r.str("rcC"), "rcA" to r.str("rcA"), "wid" to r.str("id"), "wcode" to r.str("code"), "wcc" to r.str("cc"))
    }

    // ---------- الصور ----------
    suspend fun photos(ship: String) = api.call(if (user().customer) "ptlph" else "phlist", "ship" to ship).docs("items").map { Photo(it.str("id"), it.str("cid"), it.str("by"), it.long("ts")) }
    /** يعيد JPEG بترميز base64 دون البادئة */
    suspend fun photo(id: String, thumb: Boolean): String { val a = if (user().customer) "ptlphget" else "phget"; return (if (thumb) api.call(a, "id" to id, "th" to 1) else api.call(a, "id" to id)).str("d").substringAfter("base64,") }
    suspend fun addPhoto(ship: String, cid: String, name: String, full64: String, thumb64: String) {
        val p = "data:image/jpeg;base64,"
        api.call("phadd", "ship" to ship, "cid" to cid, "name" to name, "d" to p + full64, "t" to p + thumb64)
    }
    suspend fun deletePhoto(id: String) { api.call("phdel", "id" to id) }

    /** ما ينتظر الموظف: رسائل وإشارات ومهام */
    suspend fun inbox() = api.call("inbox")
}

internal fun JsonMerge(a: Doc, b: Doc): Doc = kotlinx.serialization.json.JsonObject(a + b)
