package com.portist.app

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.portist.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** وصل الاستلام بشكله في الموقع. الارتفاعات قيست في المتصفح لهذه البيانات نفسها (مم): كل فرق في خط أو مسافة أو التفاف سطر يغيّرها */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptDrawTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val look = Look("إسطنبول، تركيا · +90 555 000 00 00 · info@example.com")
    private fun draw(d: Doc, g: String, n: String, a4: Boolean = false) = drawn(ctx, receiptPaper(d, Lang(g)), look, a4).also { x -> File("build/shots").mkdirs(); for (i in 0 until x.count) File("build/shots/receipt-$n-${i + 1}.png").outputStream().use { o -> x.bitmap(i, 1123).compress(Bitmap.CompressFormat.PNG, 90, o) } }
    private fun item(d: String, q: Any, w: Any, c: String = "", nt: String = "") = doc("d" to d, "q" to "$q", "w" to "$w", "c" to c, "nt" to nt)

    private val both = doc("no" to "RC-0042", "date" to "2026-12-29", "from" to "مؤسسة الريان للتجارة", "phone" to "+90 555 000 00 01", "type" to "both", "amt" to "1850.5", "cur" to "$", "method" to "transfer", "ref" to "TR-99812", "for" to "دفعة عن الشحنة SH-0002", "inv" to "PST-0042, PST-0043", "bl" to "MEDU4412087", "emp" to "سامر الأحمد", "notes" to "الباقي عند التسليم", "why" to "", "void" to false,
        "items" to listOf(item("كرتون قطع غيار", 12, 240), item("باليت أقمشة قطنية", 2, 310.5, "n"), item("أدوات منزلية", 5, 64, "n", "كرتونة مبللة")))
    private val money = both.with("type" to "money", "items" to listOf(EMPTY))
    private val en = both.with("from" to "Al Rayan Trading Co.", "for" to "Payment for shipment SH-0002", "emp" to "Samer Ahmad", "notes" to "Balance on delivery", "items" to listOf(item("Cartons of spare parts", 12, 240), item("Pallets", 2, 310.5, "n")))
    private fun long(n: Int) = both.with("type" to "goods", "items" to List(n) { item("صنف رقم ${it + 1}", it % 9 + 1, 10 + it * 3) })
    private val wide = both.with("from" to "شركة البحر الأحمر للاستيراد والتصدير والتجارة العامة والمقاولات المحدودة", "for" to "دفعة أولى عن الشحنة SH-0002 وتكاليف التخليص الجمركي والنقل الداخلي من ميناء مرسين إلى مستودع اللاذقية", "notes" to "يُسلَّم الباقي عند استلام البضاعة كاملة وبعد مطابقة العدد والوزن مع قائمة التعبئة المرفقة بالشحنة",
        "items" to listOf(item("كراتين قطع غيار سيارات متنوعة مع ملحقاتها الأصلية وكتيبات التركيب الخاصة بكل قطعة", 12, 240, "n", "خمس كراتين منها مفتوحة من الأعلى")))

    @Test fun `same size as the site`() {
        fun same(n: String, d: Doc, mm: Double, g: String = "ar") { val x = draw(d, g, n); assertEquals(1, x.count); assertEquals("عرض $n", 198.0, x.w * 25.4 / 72, .2); assertEquals("ارتفاع $n", mm, x.h * 25.4 / 72, .6) }
        same("money", money, 171.07); same("goods", both.with("type" to "goods"), 174.07); same("both", both, 212.58); same("ae", both, 261.85, "ae"); same("at", money, 211.35, "at"); same("en", en, 198.69, "en")
        same("tr", en.with("from" to "Reyan Ticaret Ltd. Şti.", "type" to "money", "amt" to "125000", "cur" to "₺", "for" to "SH-0002 sevkiyatı için ödeme", "emp" to "Samer Ahmet", "notes" to "Kalan teslimatta"), 164.99, "tr")
        same("void", money.with("void" to true, "why" to "أُدخل مرتين"), 181.74); same("eur", money.with("amt" to "1234567.89", "cur" to "€", "method" to "sham", "ref" to ""), 171.07)
        same("bare", listOf("phone", "ref", "for", "inv", "bl", "emp", "notes").fold(money.with("amt" to "500", "method" to "cash")) { d, k -> d.with(k to "") }, 141.26)
        same("mid", long(28), 369.32); assertEquals(619.23, draw(long(60), "ar", "long").h * 25.4 / 72, 1.2)
        // اسم ووصف طويلان يلتفان حيث يلتفان في الموقع، إلا عنوان «الوزن (كغ)» الذي يبقى هنا في سطر واحد
        same("wide", wide, 221.29 - 5.55)
    }
    /** على A4 يبقى الوصل في صفحة، ويُصغَّر قليلاً إن طال؛ وما زاد ينتقل سطره كاملاً إلى صفحة تالية */
    @Test fun `on a full sheet`() {
        for ((n, d) in listOf("money" to money, "both" to both, "mid" to long(28))) draw(d, "ar", "$n-a4", true).let { assertEquals(n, 1, it.count); assertEquals(595 to 842, it.w to it.h) }
        assertEquals(3, draw(long(60), "ar", "long-a4", true).count); assertEquals(3, draw(long(45).with("void" to true, "why" to "أُدخل مرتين"), "ae", "void-a4", true).count); draw(long(53).with("notes" to ""), "ar", "rows-a4", true).let { assertEquals(3, it.count) }
        assertEquals("ملاحظة أطول من صفحة", 1, draw(both.with("notes" to List(60) { "سطر ${it + 1}" }.joinToString("\n")), "ar", "notes-a4", true).count)
    }
}
