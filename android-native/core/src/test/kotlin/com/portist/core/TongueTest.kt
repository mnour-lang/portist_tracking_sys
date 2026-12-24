package com.portist.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

/** ترجمة الواجهة: كل نص في الشيفرة له ترجمة، والجمل المركّبة تُترجم وتبقى البيانات كما هي */
class TongueTest {
    private val en = Tongue.of("en"); private val tr = Tongue.of("tr")
    private fun bare(s: String) = s.filter { it !in '\u2066'..'\u2069' }
    private fun both(ar: String, e: String, t: String) { assertEquals(e, bare(en.tr(ar)), ar); assertEquals(t, bare(tr.tr(ar)), ar) }

    @Test fun `every text has its translation and the generated files are current`() {
        val p = ProcessBuilder("node", "../tools/words.js", "--check").directory(File(".").absoluteFile).redirectErrorStream(true).start(); val out = p.inputStream.bufferedReader().readText()
        assertEquals(0, p.waitFor(), out)
    }

    @Test fun `composed texts`() {
        both("الشحنات", "Shipments", "Sevkiyatlar")
        both("3 طرود", "3 packages", "3 koli"); both("طرد واحد", "1 package", "1 koli"); both("طردان", "2 packages", "2 koli"); both("12 طرداً", "12 packages", "12 koli")
        both("المتبقي ${money(1250.0, "$")}", "Remaining 1,250.00 $", "Kalan 1,250.00 $")
        both("SH-0002 · في الطريق", "SH-0002 · In transit", "SH-0002 · Yolda")
        both("5 عمليات بانتظار الإرسال", "5 actions waiting to be sent", "Gönderilmeyi bekleyen 5 işlem")
        both("متأخرة (3)", "Late (3)", "Gecikmiş (3)"); both("فاتورة متأخرة", "Overdue invoice", "Gecikmiş fatura"); both("فاتورة واحدة متأخرة", "1 overdue invoice", "1 gecikmiş fatura"); both("تطابق الوصولات مع «المدفوع» في الفواتير", "Receipts reconcile with “Paid” on invoices", "Makbuzlar faturalardaki “Ödenen” ile uyuşuyor")
        both("متأخرة يوماً", "1 day late", "1 gün gecikmiş"); both("متأخرة 5 أيام", "5 days late", "5 gün gecikmiş"); both("3 رسائل غير مقروءة · 5 مهام مفتوحة", "3 unread messages · 5 open tasks", "3 okunmamış mesaj · 5 açık görev")
        both("المتبقي للتسليم 7 من 12", "Remaining to deliver 7 of 12", "Teslim edilecek kalan 7 / 12")
        both("Istanbul ← Aleppo", "Istanbul → Aleppo", "Istanbul → Aleppo")
        both("الفاتورة PST-9 غير موجودة", "Invoice PST-9 not found", "PST-9 faturası bulunamadı")
    }

    @Test fun `names and notes stay as they are`() {
        for (s in listOf("مؤسسة الريان للتجارة", "تصل يوم الأحد، والباقي مع السائق", "قطع غيار سيارات", "أبو محمد", "كرتونتان مبللتان، 3 سليمة.\nاتصل قبل الوصول", "تخليص حاوية", "دفعة أولى", "استلام البضاعة من الميناء", "صور للعميل", "من الميناء إلى المستودع")) both(s, s, s)
        both("مؤسسة الريان، 3 طرود", "مؤسسة الريان, 3 packages", "مؤسسة الريان, 3 koli")
        both("إسطنبول ← حلب", "إسطنبول → حلب", "إسطنبول → حلب")
        assertTrue('\u2068' in en.tr("مؤسسة الريان، 3 طرود"), "الاسم العربي معزول الاتجاه داخل الجملة")
    }

    @Test fun `sentences around names`() = with(Tongue) {
        assertEquals("مؤسسة الريان", own("مؤسسة الريان")); assertEquals("الوزن", term("الوزن"))
        try {
            docLang = "en"; val x = own("مؤسسة الريان، حلب")
            both("حذف «$x»؟", "Delete “مؤسسة الريان، حلب”?", "“مؤسسة الريان، حلب” silinsin mi?")
            both("دفعة من $x", "Payment from مؤسسة الريان، حلب", "Ödeyen: مؤسسة الريان، حلب")
            both("تسليم 7 طرود لـ$x، ${ltr("SH-0002")}، وقبض ${money(75.0, "$")}", "Deliver 7 packages to مؤسسة الريان، حلب, SH-0002, and 75.00 $ collected", "مؤسسة الريان، حلب için 7 koli teslimatı, SH-0002, 75.00 $ tahsil edildi")
            both("شحنة ${ltr("SH-0002")}", "Shipment SH-0002", "Sevkiyat SH-0002"); both("عميل $x", "Customer مؤسسة الريان، حلب", "Müşteri مؤسسة الريان، حلب")
            both("اليوم (3)", "Today (3)", "Bugün (3)")
            both("قيمة 1 ${own("ل.س")} بعملة ${own("$")}", "Value of 1 ل.س in $", "1 ل.س kaç $")
            assertEquals("Weight", bare(term("الوزن"))); assertEquals("رسوم المكتب", bare(term("رسوم المكتب")))
        } finally { docLang = "ar" }
    }
}
