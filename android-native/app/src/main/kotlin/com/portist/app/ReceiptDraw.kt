package com.portist.app

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import androidx.core.content.res.ResourcesCompat
import com.portist.core.*
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** الرسم المناسب لكل ورقة. a4: وصل الاستلام على ورقة كاملة بدل ورقة بحجمه */
fun drawn(ctx: Context, p: Paper, look: Look, a4: Boolean = Ui.fullSheet): Drawn = if (p.voucher == null) PaperDraw(ctx, p, look) else ReceiptDraw(ctx, p, look, a4)

/*
 * وصل الاستلام كما يرسمه الموقع (rcCopy في src/js/20-api-sync.js، و‎.rc في src/css/10-base.css): الترتيب والخط والألوان والمسافات نفسها.
 * الوحدة بكسل الموقع (1/96 بوصة) كي تبقى المقاسات كما هي في ملف الأنماط، وتُضرب في 0.75 فتصير نقاطاً.
 * بحجم الوصل نفسه: ورقة عرضها 198 مم وطولها بقدر ما فيها. وعلى A4 (a4) يبقى الوصل بمقاسه أعلى الورقة، ويُصغَّر أو يمتد إلى صفحات إن طالت أصنافه.
 */
class ReceiptDraw(private val ctx: Context, p: Paper, private val look: Look, private val a4: Boolean) : Drawn(p) {
    private val v = p.voucher!!; private val rtl = p.lang.rtl
    private fun font(id: Int) = ResourcesCompat.getFont(ctx, id)!!
    private val reg = font(R.font.cairo_regular); private val semi = font(R.font.cairo_semibold); private val bold = font(R.font.cairo_bold); private val heavy = font(R.font.cairo_extrabold)
    private val logo = drawable(ctx, R.drawable.paper_logo); private val seal = look.stamp ?: drawable(ctx, R.drawable.stamp)

    private val pad = if (a4) mm(10) else mm(6); private val bw = mm(186); private val bx = if (a4) mm(12) else mm(6); private val cw = bw - 2 * EDGE - 2 * mm(7); private val cx = bx + EDGE + mm(7)
    private val above = EDGE + mm(8); private val below = EDGE + mm(5); private val tint = flat(TINT)

    // ---------- النص ----------
    /** LINEAR: بدونها يقيس أندرويد الحروف بمقاس صحيح (10 بدل 10.67)، فتأتي أضيق مما تُرسم ومما في الموقع */
    private fun paint(px: Float, face: Typeface, color: Int, alpha: Int = 255) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { textSize = px; typeface = face; this.color = color; this.alpha = alpha; hinting = Paint.HINTING_OFF }
    private fun wide(s: CharSequence, t: TextPaint) = Layout.getDesiredWidth(s, t)
    /** سطر أو أكثر بعرض w؛ وبلا عرض: سطر واحد بقدر نصه */
    private inner class Text(s: CharSequence, t: TextPaint, w: Float = 0f, at: At = At.START, right: Boolean = rtl) {
        private val l = paragraph(s, t, ceil(if (w > 0) w + .05f else wide(s, t) + 1), right, at); private val snug = w <= 0f
        val w = if (snug) l.getLineWidth(0) else w; val h = l.height.toFloat(); val base = l.getLineBaseline(0).toFloat()
        fun draw(c: Canvas, x: Float, y: Float) = c.text(l, if (snug) x - l.getLineLeft(0) else x, y)
    }
    /** عنوان، وتحته ترجمته أصغر منه في مستند بلغتين */
    private inner class Label(t: Tx, px: Float, color: Int, face: Typeface = reg, w: Float = 0f, at: At = At.START) {
        private val a = Text(t.s, paint(px, face, color), w, at); private val b = if (t.sub.isEmpty()) null else Text(ltr(t.sub), paint(px * SMALL, reg, color, 204), w, at)
        val w = if (w > 0) w else max(a.w, b?.w ?: 0f); val h = a.h + (b?.h ?: 0f); val base = a.base; val last = if (b == null) a.base else a.h + b.base; private val tight = w <= 0f
        fun draw(c: Canvas, x: Float, y: Float) { a.draw(c, if (tight) side(x, this.w, a.w) else x, y); b?.draw(c, if (tight) side(x, this.w, b.w) else x, y + a.h) }
    }
    private fun side(x: Float, w: Float, own: Float) = if (rtl) x + w - own else x
    /** موضع عنصر عرضه ew يبعد at عن بداية السطر */
    private fun from(at: Float, ew: Float) = if (rtl) cx + cw - at - ew else cx + at
    /** اسم أو جملة كتبها الناس: ما بُدئ منها بحرف لاتيني يبقى ترتيبه في وصل عربي */
    private fun said(s: String) = if (rtl && s.firstOrNull(Char::isLetter)?.let { it < '\u0590' } == true && '\u2066' !in s) "\u2068$s\u2069" else s
    private class Bold(val f: Typeface, val color: Int?) : MetricAffectingSpan() { override fun updateMeasureState(t: TextPaint) { t.typeface = f }; override fun updateDrawState(t: TextPaint) { t.typeface = f; color?.let { t.color = it } } }
    private fun SpannableStringBuilder.bold(s: String, color: Int? = null) = apply { val at = length; append(s); setSpan(Bold(bold, color), at, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }

    // ---------- الأجزاء بترتيبها ----------
    /** gap: المسافة قبله؛ tie: يبقى مع ما بعده في صفحة واحدة؛ row: سطر جدول، تُعاد فوقه الترويسة في صفحة جديدة؛ sink: ينزل إلى أسفل الوصل القصير */
    private class Part(val h: Float, val gap: Float, val row: Boolean = false, var tie: Boolean = false, val sink: Boolean = false, val draw: (Canvas, Float) -> Unit)
    private var head: Part? = null
    private val parts = buildList {
        add(top()); add(whole(Line(v.from, cw, v.phone))); v.sum?.let { add(sum(it)) }; add(pairs()); v.about?.let { add(whole(Line(it, cw))) }
        v.goods?.let { addAll(goods(it)) }; v.notes.forEach { add(whole(Line(it, cw))) }
        // التوقيع لا ينفرد بصفحة: معه آخر سطر قبله، والتذييل بعده
        last().tie = true; add(signs()); add(foot())
    }

    private fun top(): Part {
        val tp = paint(pt(21), heavy, TEAL); val sp = paint(pt(21) * SMALL, reg, TEAL, 204); val title = paper.sub.s; val small = paper.sub.sub; val badge = Text(v.no, paint(pt(10), bold, WHITE)); val pw = badge.w + 2 * mm(4); val ph = badge.h + 2 * mm(.4f)
        // سطر التاريخ من اليسار دائماً كما في الموقع، فيظهر في العربية يوماً ثم شهراً ثم سنة
        val (dl, day) = v.date; val dp = paint(pt(8.5f), reg, MUTED); val dates = if (dl.sub.isEmpty()) listOf(Text(SpannableStringBuilder("${dl.s}: ").bold(day), dp, right = false)) else listOf(Text(dl.s, dp, right = false), Text(dl.sub, paint(pt(8.5f) * SMALL, reg, MUTED, 204), right = false), Text(SpannableStringBuilder(": ").bold(day), dp, right = false))
        val a = Text(title, tp); val b = if (small.isEmpty()) null else Text(small, sp); val ah = pt(21) * 1.25f; val th = ah + (if (b == null) 0f else ah * SMALL); val tw = maxOf(a.w, b?.w ?: 0f, max(pw, dates.maxOf { it.w })); val bh = th + mm(1) + ph + mm(.5f) + dates.sumOf { it.h.toDouble() }.toFloat()
        val h = max(mm(17), bh); val x = if (rtl) cx else cx + cw - tw
        fun at(w: Float) = if (rtl) x else x + tw - w
        for ((t, w) in listOfNotNull(tp to a.w, if (b == null) null else sp to b.w)) t.shader = LinearGradient(x - at(w), 0f, x - at(w) + tw, 0f, TEAL, CORAL, Shader.TileMode.CLAMP)
        return Part(h + mm(2) + 2, 0f) { c, y ->
            c.image(logo, from(0f, mm(60)), y + (h - mm(17)) / 2, mm(60), mm(17), if (rtl) At.END else At.START); var yy = y + (h - bh) / 2
            a.draw(c, at(a.w), yy + (ah - a.h) / 2); b?.draw(c, at(b.w), yy + ah + (ah * SMALL - b.h) / 2); yy += th + mm(1)
            val px = at(pw); c.drawRoundRect(px, yy, px + pw, yy + ph, ph / 2, ph / 2, fade(px, pw, TEAL, TEAL_D)); badge.draw(c, px + mm(4), yy + mm(.4f)); yy += ph + mm(.5f)
            dates.forEach { it.draw(c, at(it.w), yy); yy += it.h }; c.drawRect(cx, y + h + mm(2), cx + cw, y + h + mm(2) + 2, tint)
        }
    }

    /** «عنوان وقيمة» وتحتهما نقاط: القيمة تلتف إن طالت، وtwo حقل ثانٍ قصير في آخر السطر نفسه */
    private inner class Line(f: Fact, val w: Float, two: Fact? = null) {
        private val gap = mm(3); private val a = Label(f.label, pt(8.5f), MUTED); private val c2 = two?.let { Label(it.label, pt(8.5f), MUTED) }; private val vp = paint(pt(10), bold, INK)
        private val d2 = two?.let { val room = w * .5f - c2!!.w; if (wide(it.value, vp) > room) Text(it.value, vp, room) else Text(it.value, vp) }; private val end = if (d2 == null) 0f else d2.w + c2!!.w + 2 * gap
        private val vw = max(w * .2f, w - a.w - gap - end); private val b = Text(said(f.value).ifEmpty { " " }, vp, vw); private val base = maxOf(a.base, b.base, max(c2?.base ?: 0f, d2?.base ?: 0f))
        val h = max(mm(6), base + maxOf(a.h - a.base, b.h - b.base, max(c2?.let { it.h - it.base } ?: 0f, d2?.let { it.h - it.base } ?: 0f)) + 2 * mm(.8f) + 1)
        /** x: طرفه الأيسر؛ tall: ارتفاعه مع جاره في الصف */
        fun draw(c: Canvas, x: Float, y: Float, tall: Float = h) {
            fun at(s: Float, ew: Float) = if (rtl) x + w - s - ew else x + s
            val y0 = y + mm(.8f) + base
            a.draw(c, at(0f, a.w), y0 - a.base); b.draw(c, at(a.w + gap, vw), y0 - b.base); c2?.draw(c, at(w - end + gap, c2.w), y0 - c2.base); d2?.draw(c, at(w - d2.w, d2.w), y0 - d2.base)
            c.drawLine(x, y + tall - .5f, x + w, y + tall - .5f, edge(DOTS, 1f).apply { pathEffect = DashPathEffect(floatArrayOf(1f, 1f), 0f) })
        }
    }
    private fun whole(l: Line) = Part(l.h, GAP) { c, y -> l.draw(c, cx, y) }
    private fun pairs(): Part { val w = (cw - mm(5)) / 2; val rows = v.pairs.map { Line(it, w) }.chunked(2); val hs = rows.map { r -> r.maxOf { it.h } }
        return Part(hs.sum(), GAP) { c, y -> var yy = y; rows.forEachIndexed { i, r -> r.forEachIndexed { k, l -> l.draw(c, from((w + mm(5)) * k, w), yy, hs[i]) }; yy += hs[i] } } }

    private fun sum(s: Voucher.Sum): Part {
        val iw = cw - 2 * EDGE - 2 * mm(5); val l = Label(s.label, pt(8.5f), MUTED, w = iw, at = At.CENTER); val np = paint(pt(22), heavy, TEAL_D); val n = Text(s.number, np, right = false); val cur = Text(s.cur.ifEmpty { " " }, paint(pt(12), heavy, TEAL_D)); val sp = wide(" ", np)
        val nh = pt(22) * 1.2f; val words = if (s.words.isEmpty()) null else Text(s.words, paint(pt(9), reg, INK), iw, At.CENTER)
        // العنوان في الموقع عنصر داخل سطر بخط أكبر منه (16 بكسل: 21 فوق خط الكتابة و9 تحته)، فالمسافة فوقه أوسع
        val up = max(21f, l.last) - l.last; val lh = up + l.last + max(9f, l.h - l.last); val h = 2 * EDGE + 2 * mm(2) + lh + nh + (words?.h ?: 0f)
        return Part(h, GAP) { c, y -> val k = (cw * .8660254f + h * .5f) / 2; val mx = cx + cw / 2; val my = y + h / 2
            c.drawRoundRect(cx + EDGE / 2, y + EDGE / 2, cx + cw - EDGE / 2, y + h - EDGE / 2, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(mx - .8660254f * k, my - .5f * k, mx + .8660254f * k, my + .5f * k, TINT, WHITE, Shader.TileMode.CLAMP) })
            c.drawRoundRect(cx + EDGE / 2, y + EDGE / 2, cx + cw - EDGE / 2, y + h - EDGE / 2, 10f, 10f, edge(TEAL, STROKE)); val x = cx + EDGE + mm(5); var yy = y + EDGE + mm(2); l.draw(c, x, yy + up); yy += lh
            // رمز العملة بعد الرقم في اتجاه القراءة، وعلى خط الكتابة نفسه
            val all = n.w + sp + cur.w; val x0 = cx + (cw - all) / 2; val base = yy + (nh - n.h) / 2 + n.base; n.draw(c, if (rtl) x0 + cur.w + sp else x0, base - n.base); cur.draw(c, if (rtl) x0 else x0 + n.w + sp, base - cur.base); yy += nh; words?.draw(c, x, yy) }
    }

    /** أعمدة الجدول تتسع بقدر ما فيها كما يفعل المتصفح: كلٌّ بنسبة أطول نص فيه، وعند الضيق لا ينزل عمود عن أطول كلمة */
    private fun goods(t: Voucher.Goods): List<Part> {
        val px = pt(8.5f); val pd = mm(1); val body = paint(px, reg, INK); val bolds = paint(px, bold, INK); val hp = paint(px, semi, TEAL_D); val sp = paint(px * SMALL, reg, INK); val foot = listOf(Tx(""), t.total, Tx(t.count), Tx(t.weight), Tx(""))
        fun cells(i: Int) = listOf(t.head[i].s to hp, t.head[i].sub to sp, foot[i].s to bolds, foot[i].sub to sp) + t.rows.map { it[i] to body }
        val most = List(5) { i -> cells(i).maxOf { (s, q) -> wide(s, q) } + 2 * pd }; val least = List(5) { i -> cells(i).maxOf { (s, q) -> s.split(' ').maxOf { wide(it, q) } } + 2 * pd }
        val ws = if (most.sum() <= cw) most.map { it * cw / most.sum() } else if (least.sum() >= cw) least.map { it * cw / least.sum() } else ((cw - least.sum()) / (most.sum() - least.sum())).let { k -> List(5) { least[it] + (most[it] - least[it]) * k } }
        val xs = ws.indices.map { i -> from(ws.take(i).sum(), ws[i]) }; fun at(i: Int) = if (i == 1) At.START else At.CENTER
        /** up وdown: نصيب السطر من الخطين فوقه وتحته */
        fun row(ls: List<Label>, up: Float, down: Float, gap: Float = 0f, tie: Boolean = false, line: Int = LINE, back: Boolean = false): Part { val h = up + pd + ls.maxOf { it.h } + pd + down
            return Part(h, gap, true, tie) { c, y -> if (back) c.drawRect(cx, y + if (up > 1) 0f else up, cx + cw, y + h, tint); ls.forEachIndexed { i, l -> l.draw(c, xs[i] + pd, y + up + pd + (h - up - down - 2 * pd - l.h) / 2) }; c.drawRect(cx, y + h - down, cx + cw, y + h + down, flat(line)) } }
        val hd = t.head.mapIndexed { i, x -> Label(x, px, TEAL_D, semi, ws[i] - 2 * pd, At.CENTER) }; val hh = 2 * pd + hd.maxOf { it.h } + 1
        val top = Part(hh, GAP, row = true) { c, y -> c.drawPath(Path().apply { addRoundRect(RectF(cx, y, cx + cw, y + hh), floatArrayOf(6f, 6f, 6f, 6f, 0f, 0f, 0f, 0f), Path.Direction.CW) }, tint); hd.forEachIndexed { i, l -> l.draw(c, xs[i] + pd, y + pd + (hh - 1 - 2 * pd - l.h) / 2) }; c.drawRect(cx, y + hh - 1, cx + cw, y + hh + 1, flat(TEAL)) }
        head = top; val end = row(foot.mapIndexed { i, x -> Label(x, px, INK, bold, ws[i] - 2 * pd, at(i)) }, .5f, .5f, back = true)
        val rows = t.rows.ifEmpty { listOf(List(5) { "" }) }.mapIndexed { k, r -> row(r.mapIndexed { i, s -> Label(Tx(said(s).ifEmpty { " " }), px, INK, reg, ws[i] - 2 * pd, at(i)) }, if (k == 0) 1f else .5f, .5f, tie = k >= t.rows.size - 1) }
        return listOf(top) + rows + end
    }

    private fun signs(): Part {
        val mid = mm(46); val gap = mm(5); val w = (cw - mid - 2 * gap) / 2; val px = pt(8.5f)
        val two = listOf(v.giver, v.taker).map { f -> Label(f.label, px, MUTED, w = w, at = At.CENTER) to if (f.value.isBlank()) null else Text(said(f.value), paint(px, reg, MUTED), w, At.CENTER) }
        val sh = max(mm(17), two.maxOf { (l, n) -> l.h + 1 + (n?.h ?: 0f) }); val h = max(mm(19), sh)
        return Part(h, GAP, tie = true, sink = true) { c, y ->
            two.forEachIndexed { i, (l, n) -> val x = from(if (i == 0) 0f else w + mid + 2 * gap, w); val y0 = y + h - sh; val nh = n?.h ?: 0f; val ly = y0 + l.h + (sh - l.h - 1 - nh) / 2; l.draw(c, x, y0); c.drawRect(x, ly, x + w, ly + 1, flat(MUTED)); n?.draw(c, x, y + h - nh) }
            // ختم أصغر من مكانه يبقى بحجمه
            val k = minOf(1f, mid / seal.width, mm(19) / seal.height); val iw = seal.width * k; val ih = seal.height * k; c.image(seal, from(w + gap, mid) + (mid - iw) / 2, y + h - mm(19) + (mm(19) - ih) / 2, iw, ih)
        }
    }
    private fun foot(): Part {
        val s = SpannableStringBuilder(); if (look.line.isNotEmpty()) s.append(look.line).append('\n'); s.bold("Portist Lojistik", TEAL_D).append(" · Import & Export"); val q = mm(13); val w = cw - q - mm(4); val l = Text(s, paint(pt(8), reg, MUTED), w); val h = max(q, l.h)
        return Part(1 + mm(1.5f) + h, GAP) { c, y -> c.drawRect(cx, y, cx + cw, y + 1, flat(LINE)); val y0 = y + 1 + mm(1.5f); c.qr(v.qr, from(0f, q), y0 + (h - q) / 2, q, Color.BLACK); l.draw(c, from(q + mm(4), w), y0 + (h - l.h) / 2) }
    }

    // ---------- الصفحات ----------
    /** scale: تصغير الورقة كلها كي تكفيها صفحة A4 واحدة؛ split: أطول من ذلك، فتُقسم أسطرها على صفحات. جزء أطول من صفحة (ملاحظات طويلة جداً) لا يُقسم فيُصغَّر */
    private val need = parts.indices.sumOf { (parts[it].h + if (it == 0) 0f else parts[it].gap).toDouble() }.toFloat() + above + below; private val tall = max(mm(128), need) + 2 * pad
    private val scale = if (!a4) 1f else min(1f, mm(297) / tall); private val split = scale < .72f && parts.none { it.h > mm(230) }; private val pages = ArrayList<ArrayList<(Canvas) -> Unit>>()
    override val w = if (a4) 595 else (mm(198) * PT).toInt(); override val h = if (a4) 842 else ceil(tall * PT).toInt(); override val count get() = pages.size

    init {
        if (!split) { val ops = ArrayList<(Canvas) -> Unit>(); pages += ops; ops += { c -> frame(c, pad, tall - 2 * pad) }; var y = pad + above
            parts.forEachIndexed { i, p -> if (i > 0) y += p.gap; if (p.sink) y += tall - 2 * pad - need; val at = y; ops += { c -> p.draw(c, at) }; y += p.h }; ops += { c -> void(c, pad, tall - 2 * pad) }
        } else {
            // قائمة لا تكفيها صفحة: ينتقل السطر كاملاً، ويبقى إطار الوصل مفتوحاً حتى آخر صفحة
            val end = mm(287); var y = pad + above; pages += ArrayList<(Canvas) -> Unit>()
            fun room(i: Int): Float = parts[i].h + if (parts[i].tie) parts[i + 1].gap + room(i + 1) else if (i == parts.size - 1) below else 0f
            parts.forEachIndexed { i, p -> var gap = if (i == 0) 0f else p.gap
                if (y + gap + room(i) > end) { pages += ArrayList<(Canvas) -> Unit>(); y = pad + mm(4); gap = 0f; if (p.row) head!!.let { t -> val at = y; pages.last() += { c -> t.draw(c, at) }; y += t.h } }
                y += gap; val at = y; pages.last() += { c -> p.draw(c, at) }; y += p.h }
            val stop = y + below; val n = pages.size
            pages.forEachIndexed { i, ops -> ops.add(0) { c -> c.save(); c.clipRect(0f, pad, mm(210), if (i == n - 1) stop + 2 else end); frame(c, if (i == 0) pad else pad - mm(40), (if (i == n - 1) stop else end + mm(40)) - (if (i == 0) pad else pad - mm(40)), (pad + if (i == n - 1) stop else end) / 2, i == 0); c.restore() }
                ops += { c -> Text("${i + 1} / $n", paint(pt(7.5f), reg, MUTED), mm(20), At.CENTER, false).draw(c, mm(95), mm(289)) } }
            pages[0] += { c -> void(c, pad, end - pad) }
        }
    }
    /** الإطار وشريطه الملوّن، والشعار الباهت في وسطه (mid) */
    private fun frame(c: Canvas, y: Float, h: Float, mid: Float = y + h / 2, strip: Boolean = true) {
        val r = mm(4); c.image(logo, bx + bw / 2 - mm(39), mid - mm(50), mm(78), mm(100), alpha = 18)
        if (strip) c.drawPath(Path().apply { addRoundRect(RectF(bx + EDGE, y + EDGE, bx + bw - EDGE, y + EDGE + mm(2.8f)), floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW) }, fade(bx, bw, TEAL, CORAL))
        c.drawRoundRect(bx + EDGE / 2, y + EDGE / 2, bx + bw - EDGE / 2, y + h - EDGE / 2, r, r, edge(TEAL, STROKE))
    }
    private fun void(c: Canvas, y: Float, h: Float) { if (v.void.isEmpty()) return
        val t = Text(v.void, paint(pt(34), heavy, RED_V, 128)); val x0 = bx + bw / 2; val y0 = y + EDGE + (h - 2 * EDGE) * .45f; val w2 = t.w / 2 + mm(8) + 2; val h2 = t.h / 2 + 2
        c.save(); c.rotate(-16f, x0, y0); c.drawRoundRect(x0 - w2, y0 - h2, x0 + w2, y0 + h2, 8f, 8f, edge(RED_V, 4f).apply { alpha = 128 }); t.draw(c, x0 - t.w / 2, y0 - t.h / 2); c.restore() }

    override fun draw(c: Canvas, i: Int) { c.save(); val k = if (split) 1f else scale; if (k < 1f) c.translate(595 * (1 - k) / 2, 0f); c.scale(PT * k, PT * k); pages[i].forEach { it(c) }; c.restore() }

    private companion object {
        const val PT = .75f; const val EDGE = 1f; const val STROKE = 1.3f; const val SMALL = .78f; const val DOTS = 0xFFB7C6C6.toInt(); const val RED_V = 0xFFC0392B.toInt()
        fun mm(v: Float) = v * 96f / 25.4f; fun mm(v: Int) = mm(v.toFloat()); fun pt(v: Float) = v * 4f / 3f; fun pt(v: Int) = pt(v.toFloat()); val GAP = mm(2.2f)
    }
}
