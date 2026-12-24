package com.portist.app

import android.graphics.Path
import android.graphics.RectF
import android.icu.text.Bidi
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.portist.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

/** ترتيب الكلمات في كل سطر كما يرسمه أندرويد، مقابل معيار يونيكود. انظر fromLeft: نص عُزل فيه رمز كان ينقلب في السطر الثاني */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LineOrderTest {
    private val word = Regex("[^\\s\u00A0\u2066-\u2069\u200E]+")
    /** لكل سطر: الكلمات بترتيب المعيار للنص الأصلي s، وبترتيب رسم أندرويد للنص x الذي يعرضه التطبيق */
    private fun lines(s: String, x: String, w: Int, rtl: Boolean): List<Pair<String, String>> {
        assertEquals(s.length, x.length)
        val l = StaticLayout.Builder.obtain(x, 0, x.length, TextPaint().apply { textSize = 16f }, w).setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).build()
        val b = Bidi(s, if (rtl) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT)
        // بلا الحرف الأخير من الكلمة: التحديد الذي يبلغ آخر السطر يمتد إلى حافة الفقرة
        return (0 until l.lineCount).map { n -> val from = l.getLineStart(n); val line = b.setLine(from, l.getLineEnd(n)); val words = word.findAll(x.substring(from, l.getLineEnd(n))).toList()
            fun String.at(m: MatchResult) = substring(from + m.range.first, from + m.range.last + 1)
            words.sortedBy { line.getVisualIndex(it.range.first) }.joinToString("|") { s.at(it) } to
                words.sortedBy { m -> val p = Path(); l.getSelectionPath(from + m.range.first, from + maxOf(m.range.last, m.range.first + 1), p); RectF().also { r -> p.computeBounds(r, true) }.centerX() }.joinToString("|") { x.at(it) } }
    }
    private fun wrong(s: String, x: String, rtl: Boolean): List<String> = (90..420 step 10).flatMap { w -> lines(s, x, w, rtl).filter { it.first != it.second }.map { "$w: $it" } }

    @Test fun sentences() {
        for (lang in listOf("en", "tr")) {
            Ui.pick(RuntimeEnvironment.getApplication(), lang); val name = own("معرض السلام"); val long = own("شركة البيان للتجارة والنقل")
            for (s in listOf("تسليم ${packsText(5.0)} لـ$name، ${ltr("SH-0002")}، وقبض ${money(75.0, "$")}", "تسليم ${packsText(5.0)} لـ$long، ${ltr("SH-0002")}، وقبض ${money(1300.0, "ر.س")}",
                "$long، ${money(920.5, "$")}، $name، ${ltr("+967 711 000 001")}، ${ltr("2026-12-22")}", "$name  ${ltr("SH-0002")}  ${ltr("07:18")}")) {
                val t = show(s); assertFalse(s, t.alone); assertEquals("$lang $s", emptyList<String>(), wrong(glue(tr(s)), t.text, false)) }
            // كلام الناس وحده: فقرته من اتجاهه
            val note = "تم الاتفاق على تسليم 12 طرداً يوم 25 ودفع 300 دولار نقداً ثم 4 طرود يوم 30 من الشهر."; val t = show("$note\n12:30")
            assertTrue(t.alone); assertEquals("$note\n12:30", t.text); assertEquals(emptyList<String>(), wrong(note, note, true))
        }
    }
    @Test fun arabic() {
        Ui.pick(RuntimeEnvironment.getApplication(), "ar")
        for (s in listOf("تسليم ${packsText(5.0)} لـ${own("معرض السلام")}، ${ltr("SH-0002")}، وقبض ${money(75.0, "$")} من شركة ABC Trading يوم ${ltr("2026-12-22")}", "المتبقي ${money(1300.0, "€")} على فاتورة ${ltr("PST-0005")}، متأخرة 12 يوماً، هاتف ${ltr("+967 711 000 001")}")) {
            val t = show(s); assertFalse(t.alone); assertEquals(emptyList<String>(), wrong(s, t.text, true)) }
    }
}
