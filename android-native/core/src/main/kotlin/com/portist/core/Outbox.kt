package com.portist.core

/** أثر عملية ميدانية على الخادم. note: ما لم يكتمل ويحتاج متابعة. paper: المستند كما حُفظ، ومعه رقم شحنته كما أُرسل (WH للمستودع) */
class Done(val ship: Doc? = null, val load: Doc? = null, val no: String = "", val receipt: String = "", val note: String? = null, val notice: DeliveryNotice? = null, val paper: Attachment? = null)

/**
 * عملية ميدانية لا تنتظر الشبكة: تسليم، أو استلام حمولة، أو صورة، أو مستند، أو نقل مرحلة، أو تواصل مع مستلم. تُحفظ على الجوال أولاً ثم تُرسل.
 * معرّفها يُكتب مع أثرها على الخادم، فتُفحص كل خطوة قبل تنفيذها ولا يتكرر ما نُفّذ وانقطع رده.
 * tries: محاولات بدأت من قبل، نجحت أو انقطعت. note: سبب الرفض، أو ما لم يكتمل بعد الإرسال.
 */
data class FieldOp(val id: String, val kind: Kind, val by: String, val at: Long, val title: String, val args: Doc, val tries: Int = 0, val state: State = State.WAITING, val note: String = "") {
    enum class Kind { DELIVER, LOAD, PHOTO, STAGE, CALL, PAPER }
    /** REFUSED: لم يقبلها الخادم وتنتظر قرار صاحبها. REVIEW: نُفّذت وبقيت ملاحظتها ليقرأها */
    enum class State { WAITING, REFUSED, REVIEW }
    val waiting get() = state == State.WAITING
    fun on(ship: String, cargo: String = "") = args.str("ship") == ship && (cargo.isEmpty() || args.str("cid") == cargo)
    fun toDoc() = doc("id" to id, "kind" to kind.name, "by" to by, "at" to at, "title" to title, "args" to args, "tries" to tries, "state" to state.name, "note" to note)

    companion object {
        fun of(d: Doc) = Kind.entries.firstOrNull { it.name == d.str("kind") }?.let { FieldOp(d.str("id"), it, d.str("by"), d.long("at"), d.str("title"), d.obj("args"), d.num("tries").toInt(), State.entries.firstOrNull { s -> s.name == d.str("state") } ?: State.WAITING, d.str("note")) }
        private fun op(id: String, k: Kind, u: User, title: String, vararg a: Pair<String, Any?>) = FieldOp(id, k, u.id, System.currentTimeMillis(), title, doc(*a))
        fun deliver(u: User, ship: String, cargo: Doc, f: DeliveryInput, owed: String) = op(newId("d"), Kind.DELIVER, u, "تسليم ${packsText(f.packs)} لـ${own(cargo.str("cust"))}، ${ltr(ship)}" + (f.cash?.let { "، وقبض ${money(it.amount, it.cur)}" } ?: ""), "ship" to ship, "cid" to cargo.str("id"), "pk" to f.packs, "date" to f.date, "by" to f.by, "idn" to f.idn, "note" to f.note, "owed" to owed,
            "cash" to (f.cash?.let { doc("amt" to it.amount, "cur" to it.cur, "car" to it.carrier, "eq" to it.eq) } ?: EMPTY))
        /** معرّف العملية هو معرّف الحمولة نفسها، فتلحق بها صورها قبل أن تصل إلى الخادم */
        fun load(u: User, r: Doc) = op(newId("c"), Kind.LOAD, u, "استلام ${piecesText(loadTotals(r.docs("lines")).pk)} من ${own(r.str("cu").trim())}", "load" to r)
        fun photo(u: User, ship: String, cargo: String, of: String) = op(newId("p"), Kind.PHOTO, u, "صورة ${own(of)}", "ship" to ship, "cid" to cargo)
        /** رقمه يختاره الجوال، فلا يتكرر المستند إن أُعيد إرساله. ملفه يُحفظ بجوار القائمة */
        fun paper(u: User, h: Holder, k: AttachKind, title: String, no: String, date: String, name: String, mime: String) = op("DC-" + java.util.UUID.randomUUID().toString().replace("-", ""), Kind.PAPER, u, "${if (k == AttachKind.OTHER && title.isNotBlank()) own(title.trim()) else k.label}، ${if (h.name == WHOLE) h.name else own(h.name)}",
            "ship" to h.key.first, "cid" to h.key.second, "k" to k.key, "t" to if (k == AttachKind.OTHER) title.trim() else "", "no" to no.trim(), "date" to date, "name" to name, "mime" to mime, "ref" to h.ref)
        fun call(u: User, n: DeliveryNotice, note: String) = op(newId("n"), Kind.CALL, u, "تواصل مع ${own(n.who)}، ${ltr(n.no)}", "ship" to n.ship, "cid" to n.cid, "no" to n.no, "note" to note.trim())
        /** from: المرحلة التي رآها الموظف، ومنها ما نقله قبلها وما زال في القائمة */
        fun stage(u: User, sh: Doc, to: Stage, date: String, from: String = rawStage(sh)) = op(newId("s"), Kind.STAGE, u, "نقل ${ltr(sh.str("code"))} إلى «${to.label}»", "ship" to sh.str("code"), "from" to from, "st" to to.key, "date" to date)
    }
}

/** تسليمات الحمولة التي لم تصل إلى الخادم؛ ما سُجّل تسليمه وبقي مبلغه أو وصله لا يُحسب مرتين */
fun List<FieldOp>.deliveries(ship: String, cargo: Doc) = filter { o -> o.kind == FieldOp.Kind.DELIVER && o.waiting && o.on(ship, cargo.str("id")) && cargo.docs("dl").none { it.str("uid") == o.id } }
fun List<FieldOp>.packs() = sumOf { it.args.num("pk") }
/** مستندات هذه الحمولة أو الشحنة التي لم تصل إلى الخادم */
fun List<FieldOp>.papers(h: Holder) = filter { it.kind == FieldOp.Kind.PAPER && it.args.str("ship") == h.key.first && it.args.str("cid") == h.key.second }

/** ينفّذ العملية على آخر حالة في الخادم. يرمي NetworkException إن انقطع الاتصال، وتُعاد وقتها كما هي. paper: ملف المستند، وstep: وصل منه هذا العدد من الأجزاء */
suspend fun Portist.perform(op: FieldOp, paper: () -> java.io.File? = { null }, step: (Int) -> Unit = {}, photo: suspend () -> Pair<String, String>? = { null }): Done {
    val a = op.args; val ship = a.str("ship"); val again = op.tries > 0
    return when (op.kind) {
        FieldOp.Kind.DELIVER -> { val m = a.obj("cash"); deliver(ship, a.str("cid"), DeliveryInput(a.num("pk"), a.str("date"), a.str("by"), a.str("idn"), a.str("note"), if (m.num("amt") > 0) Cash(m.num("amt"), m.str("cur"), m.str("car"), m.num("eq")) else null), a.str("owed"), op.id).let { Done(it.ship, null, it.no, it.receipt, it.note) } }
        FieldOp.Kind.CALL -> Done(notice = contacted(a.str("no"), a.str("note")))
        FieldOp.Kind.PAPER -> Done(paper = Attachment(upload(op, paper() ?: throw ApiException("ملف المستند غير موجود على هذا الجوال"), step).d.with("ship" to ship)))
        FieldOp.Kind.LOAD -> { val k = kv("pst_cust", "pst_wh"); val all = k.getValue("pst_wh"); val r = all[op.id] ?: saveLoad(a.obj("load"), Customers(k.getValue("pst_cust")), all, op.id)
            rememberReceiver(r.str("cu"), Receiver(r.str("rcN"), r.str("rcP"), r.str("rcC"), r.str("rcA")), true); Done(load = r) }
        FieldOp.Kind.PHOTO -> {
            var to = ship; var cid = a.str("cid"); val name = "android-${op.id}.jpg"
            // حمولة المستودع قد تُحمَّل في شحنة قبل وصول صورتها، فتلحق الصورة بها. وصورة انتظرت خلف غيرها قد تكون هذه أول محاولة لها
            if (ship == "WH" && (again || System.currentTimeMillis() - op.at > 60_000)) kv("pst_wh").getValue("pst_wh")[cid]?.let { w -> if (w.str("ship").isNotEmpty() && w.str("cons").isNotEmpty()) { to = w.str("ship"); cid = w.str("cons") } }
            if (!again || api.call("phlist", "ship" to to).docs("items").none { it.str("name") == name }) { val (full, thumb) = photo() ?: throw ApiException("ملف الصورة غير موجود على هذا الجوال"); addPhoto(to, cid, name, full, thumb) }
            Done()
        }
        FieldOp.Kind.STAGE -> {
            val st = Stage.of(a.str("st")); var i = 0
            while (true) {
                val sh = shipments()[ship] ?: throw ApiException("الشحنة ${ltr(ship)} غير موجودة. ربما حُذفت من جهاز آخر"); val now = rawStage(sh)
                if (now == st.key && sh.docs("hist").any { it.str("st") == st.key && it.str("date") == a.str("date") }) return Done(sh)
                // سبقها موظف آخر أثناء انقطاع الشبكة: لا تُعاد الشحنة إلى مرحلة تجاوزتها
                if (now != a.str("from") && now != st.key) throw ApiException("لم تُنقل ${ltr(ship)} إلى «${st.label}» لأنها أصبحت «${Stage.of(now).label}»")
                try { return Done(moveStage(sh, st, a.str("date"))) } catch (e: ConflictException) { if (i++ == 2) throw e }
            }
            @Suppress("UNREACHABLE_CODE") Done()
        }
    }
}
