package com.portist.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portist.core.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Data(
    val ships: Map<String, Doc> = emptyMap(), val invoices: Map<String, Doc> = emptyMap(), val receipts: Map<String, Doc> = emptyMap(),
    val customers: Customers = Customers(emptyMap()), val loads: Map<String, Doc> = emptyMap(), val currency: Currencies = Currencies(emptyMap()),
    val quotes: Map<String, Doc> = emptyMap(), val products: Map<String, Doc> = emptyMap(), val templates: Map<String, List<Doc>> = emptyMap(), val icosts: Map<String, Doc> = emptyMap(), val cod: Map<String, Doc> = emptyMap(), val policy: String = "cash", val users: List<Doc> = emptyList(),
    val inbox: Doc = EMPTY, val syncedAt: Long = 0, val refreshing: Boolean = false, val offline: Boolean = false,
    /** بيانات بوابة العميل، لحساب العميل وحده */
    val portal: Doc = EMPTY,
    /** عملياتي التي لم تصل إلى الخادم بعد */
    val ops: List<FieldOp> = emptyList(),
    /** إشعارات التسليم: المرسلة إليّ، وكلها لمن يصدرها أو يتابع التحصيل */
    val notices: List<DeliveryNotice> = emptyList(),
    /** مستندات حُدّدت مطلوبة ولم تُضف بعد، في كل الشحنات والمستودع. files: يتغير على الخادم مع كل مستند */
    val missing: List<Missing> = emptyList(), val files: String = "",
) {
    val ledger by lazy { Ledger(invoices, customers) }
    val currencies get() = currency.active
    /** كل بنود التكاليف: داخل الشحنات، وعلى الفواتير التي بلا شحنة */
    val costs: List<CostAt> by lazy { costsAt(ships.values, icosts, invoices) }
    val suppliers by lazy { costs.map { it.x.str("sup").trim() }.filter { it.isNotEmpty() }.distinct() }
    /** مدن التسليم المستعملة من قبل */
    val cities by lazy { (ships.values.flatMap(::cargoOf) + loads.values).map { it.str("rcC").trim() }.filter { it.isNotEmpty() }.distinct() }
    val links by lazy { linkCases(ships, ledger) }
    /** فواتير قُبض منها بعملة غير عملة شحنتها: تلزم وصولاتها لحساب فرق الصرف */
    fun foreignPaid(l: Collection<Doc>) = l.flatMap { sh -> ledger.links(sh).values.map { it.invoice }.filter { ledger.live(it) && it.num("pd") > 0 && curOf(it) != curOf(sh) } }.map { it.str("code") }.distinct()
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppModel(app: Application) : AndroidViewModel(app) {
    private val a = app as PortistApp
    val api get() = a.portist
    private val _user = MutableStateFlow(a.sessions.current?.user)
    val user: StateFlow<User?> = _user
    /** آخر حساب لقائمة «ما يحتاج إجراء»، كي لا تقفز الصفحة عند العودة إليها */
    var todo by mutableStateOf<Map<Todo, List<TodoItem>>>(emptyMap())
    /** مرحلة لُمست في الشاشة الرئيسية، يفتح قسم الشحنات عليها ثم ينساها */
    var shipFilter by mutableStateOf<String?>(null)
    /** حمولة حُفظت لتُصوَّر الآن: تفتح صفحة صورها الكاميرا مباشرة، ثم تنساها */
    var shoot = ""
    /** ما حُفظ الآن وله ورقة تُرسل */
    var after by mutableStateOf<After?>(null)
    /** إشعارات تسليم صدرت الآن ويبقى إرسالها إلى موظفها */
    var issued by mutableStateOf(emptyList<DeliveryNotice>())
    /** صفحة طلبها تنبيه لُمس على الجوال، تُفتح ثم تُنسى */
    var open by mutableStateOf<String?>(null)
    private val attached = mutableStateMapOf<String, Attachments>()
    /** مستندات مكان فُتح من قبل: الشحنة بحمولاتها، أو حمولة واحدة في المستودع (ship = WH) */
    fun attachments(ship: String, cid: String) = attached[spot(ship, cid)]
    /** ما حُدّد مطلوباً يظهر فور حفظه: من يفتح نافذته ثانية على شبكة بطيئة لا يحفظ فوق حالة قديمة */
    fun asked(ship: String, cid: String, of: String, l: List<AttachKind>) { attached[spot(ship, cid)]?.let { attached[spot(ship, cid)] = it.asking(of, l) } }
    private fun spot(ship: String, cid: String) = if (ship == "WH") "WH/$cid" else ship
    /** يزيد حين يغيّر هذا الجوال مستنداً، فتُجلب من جديد في الصفحة المفتوحة */
    var fresh by mutableIntStateOf(0); private set
    private val _data = MutableStateFlow(Data())
    val data: StateFlow<Data> = _data
    private val _msg = Channel<String>(Channel.BUFFERED)
    val messages = _msg.receiveAsFlow()
    private val sync = Mutex()
    private var sig = ""
    private val images = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }

    val outbox get() = a.outbox
    val drafts get() = a.drafts

    init {
        if (_user.value != null) viewModelScope.launch { loadCache(); InboxWorker.start(a); Push.start(a) }
        viewModelScope.launch { _user.flatMapLatest { a.outbox.of(it?.id) }.collect { l -> _data.update { it.copy(ops = l) } } }
        // رسالة من الخادم والتطبيق مفتوح: يُجلب الجديد الآن بدل انتظار المزامنة
        viewModelScope.launch { a.nudges.collect { try { refresh(_user.value?.customer == true) } catch (e: SessionExpired) { signOut(); say(e.message!!) } catch (_: ApiException) {} } }
        viewModelScope.launch { a.outbox.done.collect { x -> x.ship?.let(::putShip); x.load?.let { r -> puts++; _data.update { it.copy(loads = it.loads + (r.str("id") to r)) } }; x.notice?.let(::putNotice); x.paper?.let { p -> landed(p); launch { filed() } } } }
    }

    fun say(m: String) { _msg.trySend(m) }

    /** ينفّذ عملية في نطاق النموذج (لا تنقطع بتدوير الشاشة) ويعرض سبب الفشل للمستخدم */
    fun act(busy: MutableState<Boolean>? = null, block: suspend () -> Unit) {
        if (busy?.value == true) return
        busy?.value = true
        viewModelScope.launch {
            try { block() }
            catch (e: SessionExpired) { signOut(); say(e.message!!) }
            catch (e: ConflictException) { say(e.message!!); refresh(true) }
            catch (e: ApiException) { say(e.message ?: "تعذر تنفيذ العملية"); if (e is NetworkException) _data.update { it.copy(offline = true) } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { android.util.Log.e("Portist", "act", e); say("حدث خطأ غير متوقع. أعد المحاولة") }
            finally { busy?.value = false }
        }
    }

    fun signIn(login: String, pw: String, busy: MutableState<Boolean>) = act(busy) {
        val s = api.login(login.trim(), pw); a.sessions.save(s); _user.value = s.user; InboxWorker.start(a); Push.start(a, true); if (a.outbox.ready().isNotEmpty()) a.outbox.send(); refresh(true); a.sendCrash()
    }
    fun signOut() { Push.stop(a); a.sessions.clear(); a.cache.clear(); images.evictAll(); sig = ""; rcFull = null; _rates.value = EMPTY; todo = emptyMap(); after = null; issued = emptyList(); open = null; attached.clear(); a.scope.launch(Dispatchers.IO) { listOf("attach", "attachnew", "papers/out").forEach { File(a.cacheDir, it).deleteRecursively() } }; _data.value = Data(); _user.value = null; InboxWorker.stop(a) }

    /** يحدّث الجلسة المحفوظة بعد تغيير حسابي أو كلمة سري */
    fun keepSession(raw: Doc?, token: String?) { val s = a.sessions.current ?: return; val n = Session(token ?: s.token, raw?.let(User::of) ?: s.user, raw ?: s.raw); a.sessions.save(n); _user.value = n.user }

    fun selfDoc(): Doc = a.sessions.current?.raw ?: EMPTY

    /** هل تصل التنبيهات إلى هذا الجوال فوراً */
    suspend fun alerts() = Push.look(a)
    suspend fun tryAlert() = Push.test(a)

    private suspend fun loadCache() = withContext(Dispatchers.IO) {
        val c = a.cache
        val d = Data(c.read("ships"), c.read("invoices"), c.read("receipts"), Customers(c.read("customers")), c.read("loads"), Currencies(c.read("currencies")), c.read("quotes"), c.read("products"), icosts = c.read("icosts"), cod = c.read("cod"), policy = c.read("policy")[""]?.str("v") ?: "cash", portal = c.read("portal")[""] ?: EMPTY, syncedAt = c.time, notices = c.read("notices").values.map(::DeliveryNotice), missing = c.read("missing")[""]?.docs("l").orEmpty().map(Missing::of))
        _data.update { if (it.syncedAt == 0L) d.copy(refreshing = it.refreshing, ops = it.ops) else it }; _rates.value = kept("rates")
    }

    // ---------- أسعار الصرف من الإنترنت ----------
    private val _rates = MutableStateFlow(EMPTY)
    /** آخر تحديث من هذا الجوال: at و src و date، و auto للتحديث اليومي */
    val rates: StateFlow<Doc> = _rates
    private var ratesNext = 0L
    suspend fun keepRates(d: Doc) { _rates.value = d; keep("rates", d) }
    suspend fun onlineRates() = onlineRates(a.rateSources)
    suspend fun applyRates(l: List<RateChange>, r: OnlineRates): Int { val n = if (l.isEmpty()) 0 else api.applyRates(l, r.source); keepRates(_rates.value.with("at" to System.currentTimeMillis(), "src" to r.source.name, "date" to r.date)); if (n > 0) sync(); return n }
    /** مرة كل يوم ما دام التطبيق مفتوحاً، ولا يمسّ العملات الثابتة */
    private suspend fun ratesTick() {
        val r = _rates.value; val now = System.currentTimeMillis()
        if (!r.bool("auto") || _user.value?.can("settings") != true || now - r.long("at") < 20 * 3_600_000L || now < ratesNext) return
        ratesNext = now + 30 * 60_000L; val o = onlineRates(); val n = applyRates(rateChanges(_data.value.currency, o.rates).first.filter { !it.fixed }, o)
        if (n > 0) say("تحدّثت أسعار الصرف من الإنترنت")
    }

    /** بعد حفظ ناجح: يجلب النتيجة، وانقطاع الاتصال هنا لا يعني فشل الحفظ */
    suspend fun sync() { try { refresh(true) } catch (_: NetworkException) {} }
    fun refreshNow() = act { refresh(true) }
    /** يفحص الطريق إلى الخادم من هذه الشبكة. وإن وصل بعد انقطاع حدّث المعروض فوراً */
    suspend fun checkup(): Pair<Net, Checkup> { val c = a.api.checkup(a.outside); if (c.ok && _data.value.offline) { _data.update { it.copy(offline = false) }; act { sync() } }; return network(a) to c }

    /** يسأل الخادم عن توقيع التغيّر أولاً، ولا يجلب القوائم إلا إن تغيّر شيء */
    suspend fun refresh(force: Boolean = false) = sync.withLock {
        val u = _user.value ?: return@withLock
        // العميل لا توقيع تغيّر له: تُجلب بوابته كاملة عند الفتح والسحب، ثم كل ثلاث دقائق
        if (u.customer && !force && System.currentTimeMillis() - _data.value.syncedAt < 180_000) return@withLock
        // خرج أثناء الجلب: لا تُكتب بياناته بعد خروجه
        fun left() = _user.value?.id != u.id
        if (force) _data.update { it.copy(refreshing = true) }
        try {
            if (u.customer) {
                val x = api.portal(); if (left()) return@withLock; _data.update { it.copy(portal = x, offline = false, syncedAt = System.currentTimeMillis()) }; InboxWorker.seen(a, Portal(x).stages())
                withContext(Dispatchers.IO) { a.cache.write("portal", mapOf("" to x)); a.cache.time = 0 }; return@withLock
            }
            // المستندات في آخر التوقيع: تغيّرها وحدها لا يجلب بقية القوائم
            val all = api.signature().split('|'); val s = all.take(5).joinToString("|"); val files = all.getOrElse(5) { "" }
            if (force || s != sig) {
                var n = puts; var got = lists(u, files); var i = 0
                // حفظ هذا الجوال سجلاً أثناء الجلب، وما وصل أقدم منه: يُجلب من جديد بدل أن تعود الشحنة إلى حالها السابق حتى المزامنة التالية
                while (n != puts && i++ < 2) { n = puts; got = lists(u, files) }
                val (k, d) = got; if (left()) return@withLock
                // قائمة الإرسال تتغير أثناء الجلب، ولا يعيدها تحديث لاحق: تبقى كما هي لحظة الكتابة، فلا يظهر من جديد ما وصل أو حُذف
                _data.update { d.copy(inbox = it.inbox, ops = it.ops) }; sig = s
                // صلاحياتي قد يغيّرها المدير وأنا داخل
                d.users.firstOrNull { it.str("id") == u.id }?.let { x -> if (User.of(x) != u) keepSession(x, null) }
                // خبر وصل والتطبيق مفتوح: سطر قصير يكفي، فالقائمة نفسها تحدّثت، ويزول تنبيه سابق عن الإشعار نفسه. وإن أُغلقت الشاشة أثناء الجلب تُرك للتنبيه
                if (MainActivity.visible) InboxWorker.news(a, u, d.notices).let { l -> l.forEach { InboxWorker.clear(a, it.no) }; if (!force && l.isNotEmpty()) say(if (l.size == 1) "${l[0].title}: ${l[0].text}" else newsText(l.size)) }
                withContext(Dispatchers.IO) { a.cache.run { write("notices", d.notices.associate { it.no to it.d }); write("missing", mapOf("" to doc("l" to d.missing.map { it.toDoc() }))); write("ships", d.ships); write("invoices", d.invoices); write("receipts", d.receipts); write("customers", k["pst_cust"]!!); write("loads", d.loads); write("currencies", k["pst_curr"]!!); write("quotes", d.quotes); write("products", d.products); write("icosts", d.icosts); write("cod", d.cod); write("policy", k["pst_revpol"]!!); time = 0 } }
            } else if (files != _data.value.files) { val l = missing(u); _data.update { it.copy(missing = l, files = files) }; keep("missing", doc("l" to l.map { it.toDoc() })) }
            if (left()) return@withLock
            val box = try { api.inbox() } catch (e: SessionExpired) { throw e } catch (e: ApiException) { _data.value.inbox }
            if (left()) return@withLock
            _data.update { it.copy(inbox = box, offline = false, syncedAt = System.currentTimeMillis()) }; if (MainActivity.visible) InboxWorker.read(a, box)
        } catch (e: NetworkException) { _data.update { it.copy(offline = true) }; if (force) throw e }
        finally { _data.update { it.copy(refreshing = false) } }
    }
    /** كل القوائم معاً، ومعها السجلات كما جاءت لتُحفظ للعمل دون اتصال */
    private suspend fun lists(u: User, files: String): Pair<Map<String, Map<String, Doc>>, Data> = coroutineScope {
        val ships = async { api.shipments() }
        val inv = async { if (u.can("inv", "rc", "cust", "bal", "cost", "audit")) api.invoices() else emptyMap() }
        val rc = async { if (u.can("rc", "cust", "audit")) api.receipts() else emptyMap() }
        val kv = async { api.kv("pst_cust", "pst_wh", "pst_curr", "pst_qt", "pst_prod", "pst_tpl", "pst_icost", "pst_cod", "pst_revpol") }
        val users = async { api.users() }
        val dlv = async { if (u.notices) try { api.notices() } catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e } catch (e: ApiException) { _data.value.notices } else emptyList() }
        val lack = async { missing(u) }
        val k = kv.await(); val cus = k["pst_cust"]!!; val wh = k["pst_wh"]!!
        k to Data(ships.await(), inv.await(), rc.await(), Customers(cus), wh, Currencies(k["pst_curr"]!!), k["pst_qt"]!!, k["pst_prod"]!!, k["pst_tpl"]!!.mapValues { it.value.docs("v") }, k["pst_icost"]!!, k["pst_cod"]!!, k["pst_revpol"]!![""]?.str("v") ?: "cash", users.await(), syncedAt = System.currentTimeMillis(), notices = dlv.await(), missing = lack.await(), files = files)
    }
    /** مزامنة هادئة أثناء بقاء التطبيق مفتوحاً */
    suspend fun poll() {
        while (true) {
            if (_user.value != null) try { if (a.outbox.ready().isNotEmpty()) a.outbox.flush(); refresh(); a.sendCrash(); ratesTick() } catch (e: SessionExpired) { signOut(); say(e.message!!) } catch (_: ApiException) {}
            delay(20_000)
        }
    }
    /** قيمة صغيرة تبقى على الجهاز للعمل دون اتصال، وتُمسح عند الخروج */
    suspend fun keep(k: String, d: Doc) = withContext(Dispatchers.IO) { a.cache.write(k, mapOf("" to d)) }
    suspend fun kept(k: String): Doc = withContext(Dispatchers.IO) { a.cache.read(k)[""] ?: EMPTY }
    private val rcLock = Mutex()
    private var rcFull: Map<String, Doc>? = null
    /** الوصولات كاملةً على الجهاز: يُجلب الجديد والمعدَّل وحده. false إن تعذر الجلب فبقيت آخر نسخة */
    suspend fun fullReceipts(): Pair<Map<String, Doc>, Boolean> = rcLock.withLock {
        val have = rcFull ?: withContext(Dispatchers.IO) { a.cache.read("rcfull") }; val list = _data.value.receipts
        try { api.fullReceipts(list, have).also { n -> rcFull = n; if (n != have) withContext(Dispatchers.IO) { a.cache.write("rcfull", n) } } to true }
        catch (e: SessionExpired) { signOut(); say(e.message!!); have to false } catch (_: ApiException) { have to false }
    }
    /** ما طُلب ولم يُضف. خادم لا يعرفها بعد يبقى معه آخر ما وصل */
    private suspend fun missing(u: User): List<Missing> = if (!u.seesAttachments(true)) emptyList() else try { api.missingAttachments() } catch (e: NetworkException) { throw e } catch (e: SessionExpired) { throw e } catch (_: ApiException) { _data.value.missing }
    /** أُضيف مستند من هذا الجوال أو تغيّر: تتحدّث الصفحات المفتوحة وما ينقص دون انتظار المزامنة */
    suspend fun filed() { fresh++; val u = _user.value ?: return; try { val l = missing(u); _data.update { it.copy(missing = l) } } catch (_: ApiException) {} }
    /** وصل مستند أُرسل من هنا: يحل محل ما كان ينتظر الإرسال في اللحظة نفسها. وحمولة المستودع قد تكون في شحنة */
    private fun landed(p: Attachment) { val d = _data.value; val ship = p.d.str("ship"); val load = if (ship == "WH") d.loads[p.cid] else null
        for ((s, c) in listOfNotNull(ship to p.cid, load?.let { loadedIn(it, d.ships) }?.let { it to load.str("cons") })) attached[spot(s, c)]?.let { attached[spot(s, c)] = it.with(Attachment(p.d.with("cid" to c))) }
    }
    /** false: تعذر الجلب فبقي آخر ما وصل */
    suspend fun loadAttached(ship: String, cid: String = ""): Boolean = try { attached[spot(ship, cid)] = api.attachments(ship, if (ship == "WH") cid else ""); true } catch (e: SessionExpired) { signOut(); say(e.message!!); false } catch (_: ApiException) { false }
    fun putNotice(n: DeliveryNotice) { puts++; _data.update { x -> x.copy(notices = if (x.notices.any { it.no == n.no }) x.notices.map { if (it.no == n.no) n else it } else listOf(n) + x.notices) } }
    /** فتح الموظف إشعاره، ويصل ذلك إلى من أصدره. دون شبكة يصل عند فتحه من جديد */
    fun opened(n: DeliveryNotice) { InboxWorker.clear(a, n.no); if (n.mine && n.fresh) viewModelScope.launch { try {
        api.openedNotices(listOf(n.no)); putNotice(DeliveryNotice(n.d.with("seen" to System.currentTimeMillis(), "k" to if (n.reach == NoticeStep.NEW) NoticeStep.SEEN.key else n.reach.key)))
    } catch (_: ApiException) {} } }
    /** سجلات حفظها هذا الجوال وكُتبت هنا قبل أن يجلبها التحديث */
    private var puts = 0
    fun putShip(d: Doc) { puts++; _data.update { it.copy(ships = it.ships + (d.str("code") to d)) } }

    suspend fun image(id: String, thumb: Boolean): Bitmap? {
        val k = "$id$thumb"; images.get(k)?.let { return it }
        return try {
            val b = api.photo(id, thumb)
            withContext(Dispatchers.Default) { val x = Base64.decode(b, Base64.DEFAULT); BitmapFactory.decodeByteArray(x, 0, x.size) }?.also { images.put(k, it) }
        } catch (e: ApiException) { null } catch (e: IllegalArgumentException) { null }
    }
}
