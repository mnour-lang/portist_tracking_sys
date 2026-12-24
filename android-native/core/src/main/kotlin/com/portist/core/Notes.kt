package com.portist.core

import kotlinx.coroutines.sync.withLock

/* الإشعارات الدائنة والمدينة (src/js/50-documents-notes.js): سجل من نوع الفواتير يشير إلى فاتورته الأصلية */

/** أقصى ما يُخفَّض من فاتورة بعد الإشعارات الدائنة السابقة */
fun Ledger.creditRoom(i: Doc): Double = r2(i.num("t") - creditOf(i.str("code")))
fun Ledger.notesOf(code: String): List<Doc> = invoices.values.filter { it.str("ref") == code && it.str("note").isNotEmpty() }.sortedByDescending { it.str("code") }
fun nextNote(codes: Collection<String>, credit: Boolean): String { val p = if (credit) "CN" else "DN"; val re = Regex("^$p-(\\d+)$", RegexOption.IGNORE_CASE); return "$p-" + ((codes.mapNotNull { re.find(it)?.groupValues?.get(1)?.toLongOrNull() }.maxOrNull() ?: 0) + 1).toString().padStart(4, '0') }

/** يعيد رقم الإشعار، وتنبيهاً إن لم تُحدَّث حالة الفاتورة الأصلية */
suspend fun Portist.issueNote(ref: String, credit: Boolean, amount: Double, reason: String, date: String, lang: String = Tongue.docLang): Pair<String, String?> = writes.withLock {
    val a = r2(amount); val d = invoice(ref); var all = invoices(); val st = InvStatus.of(d.str("st"))
    if (d.str("note").isNotEmpty() || st == InvStatus.DRAFT || st == InvStatus.VOID) throw ApiException("الإشعارات للفواتير الصادرة فقط")
    if (a <= 0) throw ApiException("اكتب مبلغاً أكبر من صفر")
    val room = Ledger(all, Customers(emptyMap())).creditRoom(d.with("code" to ref)); if (credit && a > room + .004) throw ApiException("المبلغ أكبر من قيمة الفاتورة بعد الإشعارات السابقة، وهي ${money(room, curOf(d))}")
    if (reason.isBlank()) throw ApiException("اكتب سبب الإشعار")
    val ship = d.str("ship").ifEmpty { shipments().values.firstOrNull { h -> cargoOf(h).any { ref in it.str("inv").split(Regex("[,،\\s]+")) } }?.str("code").orEmpty() }
    var rec = doc("note" to if (credit) "cr" else "db", "ref" to ref, "refOff" to d.str("offno"), "rcv" to d.str("rcv"), "raddr" to d.str("raddr"), "rphone" to d.str("rphone"), "rmail" to d.str("rmail"), "rtax" to d.str("rtax"), "cref" to d.str("cref"), "date" to date.ifEmpty { today() }, "cur" to curOf(d),
        "t" to if (credit) -a else a, "pd" to 0, "st" to "sent", "due" to "", "ship" to ship, "cons" to d.str("cons"), "reason" to reason.trim(), "lang" to lang, "rows" to emptyList<Doc>(), "cols" to emptyList<Doc>(), "rcs" to emptyList<String>())
    var ok = false
    for (i in 0 until 4) {
        val code = nextNote(all.keys, credit); rec = rec.with("code" to code, "ts" to System.currentTimeMillis())
        try { api.call("save", "code" to code, "d" to rec, "isNew" to true); ok = true } catch (_: ExistsException) { all = invoices() } catch (e: NetworkException) {
            // انقطع الرد بعد الإرسال: إعادة المحاولة قد تصدر إشعاراً ثانياً بالمبلغ نفسه
            val there = try { invoice(code) } catch (_: NetworkException) { throw ApiException("انقطع الاتصال أثناء الحفظ، وربما صدر الإشعار ${ltr(code)}. تحقق من قائمة الفواتير قبل إعادة المحاولة") } catch (_: ApiException) { throw e }
            if (there.long("ts") != rec.long("ts") || there.str("ref") != ref) throw e
            ok = true
        }
        if (ok) break
    }
    if (!ok) throw ApiException("تعذر حجز رقم للإشعار. أعد المحاولة")
    val code = rec.str("code"); log(if (credit) "إشعار دائن" else "إشعار مدين", "$code · $ref · ${money(a, curOf(d))}")
    code to (if (credit) restate(ref)?.let { "صدر الإشعار ${ltr(code)}، $it" } else null)
}

/**
 * يعيد الخادم حساب حالة الفاتورة بعد إصدار إشعار دائن عليها أو إلغائه: بالتعديل الصفري لمن يملك الوصولات، وبإعادة حفظها كما هي لغيره.
 * يعيد وصف المشكلة إن لم تُحدَّث
 */
internal suspend fun Portist.restate(ref: String): String? = try {
    if (user().can("rc")) api.call("adj", "code" to ref, "delta" to 0, "no" to "", "keep" to false)
    else invoice(ref).let { api.call("save", "code" to ref, "d" to it.without("ver"), "isNew" to false, "bv" to it.long("ver")) }
    null
} catch (e: SessionExpired) { throw e } catch (e: ApiException) { "ولم تُحدَّث حالة الفاتورة ${ltr(ref)}: ${e.message}" }
