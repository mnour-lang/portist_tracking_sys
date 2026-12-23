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

/** يرسم كل الأوراق ببيانات وهمية، ويتحقق من تقسيم الجداول الطويلة على الصفحات */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperDrawTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val look = Look("إسطنبول، تركيا · +90 555 000 00 00 · info@example.com")
    private fun draw(p: Paper, n: String): PaperDraw = PaperDraw(ctx, p, look).also { d -> File("build/shots").mkdirs(); for (i in 0 until d.count) File("build/shots/paper-$n-${i + 1}.png").outputStream().use { o -> d.bitmap(i, 1000).compress(Bitmap.CompressFormat.PNG, 90, o) } }

    private val customers = Customers(mapOf("c1" to doc("id" to "c1", "name" to "مؤسسة الريان للتجارة", "code" to "RY-01", "phone" to "+905550000001", "addr" to "إسطنبول، باغجلار، شارع الاستقلال 14")))
    private fun rows(n: Int) = List(n) { i -> doc("name" to listOf("أجور شحن بحري", "تخليص جمركي وأرضيات", "Packing and handling", "نقل داخلي من الميناء إلى المستودع")[i % 4], "qty" to "${i + 1}", "unit" to "125.5", "cbm" to "2.75", "ship" to "${120 + i * 7}", "cus" to if (i % 3 == 0) "" else "35", "amt" to "18") }
    private fun invoice(n: Int) = doc("code" to "PST-0042", "rcv" to "مؤسسة الريان للتجارة", "cref" to "RY-01", "raddr" to "إسطنبول، باغجلار", "rphone" to "+905550000001", "date" to "2025-06-01", "due" to "2025-06-15", "st" to "partial", "pk" to "40", "cbm" to "6.2", "cur" to "$", "pd" to 500, "rcs" to listOf("RC-0001", "RC-0002"), "notes" to "الأسعار لا تشمل التأمين.\nPayment within 14 days.", "sb" to true, "bk" to listOf(true, true, false, true), "cols" to defaultColumns(), "rows" to rows(n), "rate" to "32.5", "cur2" to "₺")
    private val ship = doc("code" to "SH-0002", "st" to "ar", "mode" to "sea", "bl" to "BL-7702", "cont" to "MSKU1234567", "from" to "مرسين", "to" to "جدة", "car" to "خط الأناضول", "eta" to "2025-06-01", "cur" to "$", "hist" to listOf(doc("st" to "ld", "date" to "2025-05-01"), doc("st" to "tr", "date" to "2025-05-07"), doc("st" to "ar", "date" to "2025-05-29")),
        "cons" to listOf(doc("id" to "k2", "cust" to "مؤسسة الريان للتجارة", "goods" to "قطع غيار", "pk" to "25", "cbm" to "3.1", "kg" to "640", "dl" to listOf(doc("no" to "DL-0001", "date" to "2025-06-02", "pk" to 10, "by" to "ماجد", "idn" to "+967700000001", "paid" to "350.00 $", "note" to "استُلمت من المستودع")))))

    @Test fun `invoice in every language`() {
        for (g in LANGS) assertTrue(draw(invoicePaper(invoice(4), 50.0, Lang(g.first)), "invoice-${g.first}").count in 1..2)
        val long = draw(invoicePaper(invoice(60).with("land" to true), 0.0, Lang("ar")), "invoice-long"); assertTrue("${long.count}", long.count >= 3); assertEquals(842, long.w)
        draw(invoicePaper(invoice(2).with("st" to "void", "sb" to false, "pd" to 0), 0.0, Lang("ar")), "invoice-void")
    }
    @Test fun `other papers`() {
        val rc = doc("code" to "RC-0009", "no" to "RC-0009", "date" to "2025-06-03", "from" to "مؤسسة الريان للتجارة", "phone" to "+905550000001", "type" to "both", "amt" to "1850.5", "cur" to "$", "method" to "transfer", "ref" to "TR-99812", "inv" to "PST-0042, PST-0043", "for" to "دفعة عن الشحنة SH-0002", "emp" to "سامر", "notes" to "", "items" to listOf(doc("d" to "كرتون قطع غيار", "q" to "12", "w" to "240", "c" to "g"), doc("d" to "باليت", "q" to "2", "w" to "310.5", "c" to "n")))
        assertEquals(1, draw(receiptPaper(rc, Lang("ar")), "receipt").count); draw(receiptPaper(rc.with("void" to true, "why" to "أُدخل مرتين"), Lang("ae")), "receipt-void")
        val q = doc("code" to "QT-0007", "date" to "2025-06-01", "valid" to "2025-06-30", "cu" to "معرض السلام", "cc" to "SL-03", "ph" to "+905550000003", "ref" to "شحن أثاث مكتبي", "cur" to "$", "lines" to listOf(doc("n" to "شحن بحري من إسطنبول إلى بنغازي", "q" to "9.8", "u" to "م³", "p" to "145"), doc("n" to "تغليف", "q" to "1", "u" to "", "p" to "80")), "disc" to "30", "taxp" to "18", "notes" to "يشمل العرض التخليص في ميناء المغادرة.", "terms" to "نصف المبلغ عند التحميل.\nالباقي قبل التسليم.", "sb" to true, "bk" to listOf(true))
        draw(quotePaper(q, Lang("ar")), "quote"); draw(quotePaper(q, Lang("at")), "quote-at")
        val inv = mapOf("PST-0042" to doc("code" to "PST-0042", "t" to 1850, "cur" to "$", "st" to "sent"))
        draw(notePaper(doc("code" to "CN-0003", "note" to "cr", "ref" to "PST-0042", "date" to "2025-06-04", "rcv" to "مؤسسة الريان للتجارة", "ship" to "SH-0002", "reason" to "تلف جزء من البضاعة", "cur" to "$", "t" to -150, "st" to "sent"), inv["PST-0042"], 150.0, Lang("ar")), "note")
        draw(deliveryPaper(ship, cargoOf(ship)[0], "DL-0001", Lang("ar")), "delivery"); draw(statusPaper(ship, cargoOf(ship)[0], "2025-06-03", Lang("ar")), "status"); draw(statusPaper(ship, cargoOf(ship)[0], "2025-06-03", Lang("en")), "status-en")
    }
    @Test fun `long statement`() {
        val inv = List(48) { i -> doc("code" to "PST-%04d".format(java.util.Locale.US, i + 1), "rcv" to "مؤسسة الريان للتجارة", "date" to "2025-%02d-%02d".format(java.util.Locale.US, i / 5 + 1, i % 5 * 5 + 1), "t" to 1200.5 + i * 37, "pd" to if (i % 3 == 0) 1200.5 + i * 37 else if (i % 3 == 1) 400 else 0, "cur" to if (i % 7 == 6) "€" else "$", "st" to if (i % 11 == 10) "void" else "sent", "ship" to if (i % 2 == 0) "SH-0002" else "", "note" to "", "cons" to "") }
        val rc = inv.filterIndexed { i, _ -> i % 3 == 0 }.mapIndexed { i, x -> doc("code" to "RC-%04d".format(java.util.Locale.US, i + 1), "rcv" to x.str("rcv"), "date" to x.str("date"), "cur" to x.str("cur"), "t" to x.num("t") + 20, "type" to "money", "method" to "transfer", "alApplied" to listOf(doc("inv" to x.str("code"), "amt" to x.num("t")))) }
        val a = accountOf(customers.all.getValue("c1"), inv, rc, listOf(ship), customers); val d = draw(statementPaper(a, Ledger(inv.associateBy { it.str("code") }, customers), "2025-12-01", Lang("ar")), "statement"); assertTrue("${d.count}", d.count >= 3)
        draw(statementPaper(accountOf(customers.all.getValue("c1"), inv.take(5), rc.take(2), listOf(ship), customers), Ledger(inv.associateBy { it.str("code") }, customers), "2025-12-01", Lang("ae")), "statement-ae")
        assertEquals("كشف حساب - مؤسسة الريان للتجارة.pdf", fileName(statementPaper(a, Ledger(emptyMap(), customers), "2025-12-01", Lang("ar")))); assertEquals("a-b-c.pdf", fileName(Paper("", Tx(""), Lang("ar"), emptyList(), "", "a/b:c", "")))
    }
}
