package com.portist.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/* تحديث أسعار الصرف من الإنترنت كما في الموقع (src/js/60-costs-currency.js): المصدران نفسهما بالترتيب نفسه */

/** credit: نص الإسناد الذي يشترطه المصدر، ويُعرض مع رابطه */
class RateSource(val name: String, val url: String, val credit: String, val link: String)
val RATE_SOURCES = listOf(
    RateSource("open.er-api.com", "https://open.er-api.com/v6/latest/USD", "Rates By Exchange Rate API", "https://www.exchangerate-api.com"),
    RateSource("frankfurter.dev", "https://api.frankfurter.dev/v1/latest?base=USD", "Frankfurter", "https://frankfurter.dev"))
/** rates: كم وحدة من كل عملة مقابل دولار واحد */
class OnlineRates(val source: RateSource, val date: String, val rates: Doc)
/** old صفر إن لم يكن للعملة سعر */
class RateChange(val cur: Doc, val old: Double, val new: Double) {
    val percent: Double? get() = if (old > 0) (new / old - 1) * 100 else null
    /** «ثابتة»: لا يمسّها التحديث إلا إن اختارها المستخدم */
    val fixed get() = cur.bool("fix")
}

private val web by lazy { OkHttpClient.Builder().callTimeout(9, TimeUnit.SECONDS).build() }
/** لا يُرسل إلى المصدر أي شيء عن الشركة أو المستخدم: طلب قراءة عام بلا معلومات */
suspend fun onlineRates(sources: List<RateSource> = RATE_SOURCES): OnlineRates = withContext(Dispatchers.IO) {
    for (s in sources) {
        val j = try { web.newCall(Request.Builder().url(s.url).build()).execute().use { r -> if (!r.isSuccessful) null else Json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject } } catch (_: Exception) { null } ?: continue
        if (j.str("result").let { it.isNotEmpty() && it != "success" }) continue
        val rates = j.obj("rates").let { if ("USD" in it) it else it.with("USD" to 1) }; if (rates.size <= 5) continue
        val at = j.long("time_last_update_unix"); return@withContext OnlineRates(s, if (at > 0) Instant.ofEpochSecond(at).atZone(ZoneOffset.UTC).toLocalDate().toString() else j.str("date"), rates)
    }
    throw NetworkException("تعذر جلب الأسعار. تحقق من الإنترنت، فبعض الشبكات تحجب مواقع الأسعار")
}
/** التغييرات المقترحة، ثم رموز العملات التي لا يعرفها المصدر */
fun rateChanges(c: Currencies, rates: Doc): Pair<List<RateChange>, List<String>> {
    val out = mutableListOf<RateChange>(); val missing = mutableListOf<String>()
    for (x in c.list) { val iso = x.str("iso"); if (iso.isEmpty() || iso == "USD" || x.str("tok") == "$") continue
        val r = rates.num(iso); if (r <= 0) missing += iso else out += RateChange(x, x.num("rate"), BigDecimal(1 / r).round(MathContext(10, RoundingMode.HALF_UP)).toDouble()) }
    return out to missing
}
/** يطبّق المختار على الجدول كما هو الآن على الخادم، ويعيد عدد العملات التي تغيّرت */
suspend fun Portist.applyRates(l: List<RateChange>, source: RateSource): Int {
    val now = Currencies(kv("pst_curr").getValue("pst_curr")); val new = l.associate { it.cur.str("tok") to plain(it.new) }
    val hit = now.all.filterKeys { it in new }.mapValues { (k, v) -> v.with("rate" to new.getValue(k)) }; if (hit.isEmpty()) return 0
    put((if (now.stored) hit else now.all + hit).map { (k, v) -> op("pst_curr", k, v) }); log("تحديث أسعار الصرف", "${hit.size} · ${source.name}")
    return hit.size
}

/** عملات مستعملة في الفواتير والوصولات والشحنات وليست في الجدول */
fun unlisted(c: Currencies, invoices: Collection<Doc>, receipts: Collection<Doc>, ships: Collection<Doc>): List<String> =
    (invoices.flatMap { listOf(it.str("cur"), it.str("cur2")) } + receipts.map { it.str("cur") } + ships.flatMap { s -> listOf(s.str("cur")) + s.docs("costs").map { it.str("cur") } }).filter { it.isNotBlank() && it !in c.all }.distinct()
