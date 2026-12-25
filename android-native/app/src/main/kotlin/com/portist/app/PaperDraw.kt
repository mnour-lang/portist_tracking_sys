package com.portist.app

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.portist.core.*
import java.io.File
import kotlin.math.max
import kotlin.math.min

/*
 * يرسم الورقة على صفحات A4 بألوان مستندات الموقع. الرسم نفسه يُستعمل لملف PDF وللمعاينة على الشاشة.
 * الوحدة نقطة (1/72 بوصة)، والصفحة 595×842 أو معكوسة.
 */

/** ما يُضبط من الموقع: سطر أسفل المستندات والختم */
class Look(val foot: String = "", val stamp: Bitmap? = null)

private const val TEAL = 0xFF2BB5A6.toInt(); private const val TEAL_D = 0xFF0E7A6F.toInt(); private const val CORAL = 0xFFE5485F.toInt(); private const val CORAL_D = 0xFFC93650.toInt()
private const val INK = 0xFF23363A.toInt(); private const val MUTED = 0xFF566A6E.toInt(); private const val LINE = 0xFFDBE6E6.toInt(); private const val TINT = 0xFFEEF8F7.toInt(); private const val WHITE = Color.WHITE
private const val GREEN = 0xFF157A48.toInt(); private const val AMBER = 0xFFA86A00.toInt(); private const val RED = 0xFFB02A2A.toInt(); private const val TRACK = 0xFFE3ECED.toInt()
private fun mm(v: Float) = v * 72f / 25.4f
private fun mm(v: Int) = mm(v.toFloat())
/** أرقام الهاتف في سطر عربي تبقى مقروءة من اليسار */
private val PHONE = Regex("\\+?\\d[\\d ()-]{6,}\\d")
fun fileName(p: Paper) = p.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}\u2066-\u2069]"), "-").trim().take(90) + ".pdf"

class PaperDraw(ctx: Context, private val p: Paper, private val look: Look) {
    val w = if (p.land) 842 else 595; val h = if (p.land) 595 else 842
    private val rtl = p.lang.rtl; private val mx = mm(12); private val cw = w - mx * 2; private val top = mm(9); private val end = h - mm(9)
    private val reg = ResourcesCompat.getFont(ctx, R.font.plex_arabic_regular)!!; private val semi = ResourcesCompat.getFont(ctx, R.font.plex_arabic_semibold)!!
    private val res = ctx.resources; private fun pic(id: Int) = BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })
    private val logo = pic(R.drawable.paper_logo); private val seal = look.stamp ?: pic(R.drawable.stamp)
    private val pages = ArrayList<ArrayList<(Canvas) -> Unit>>(); private var y = top
    private val marks = ArrayList<(Canvas) -> Unit>(); private var next: Block? = null
    val count get() = pages.size

    init {
        page(); header(); p.blocks.forEachIndexed { i, b -> next = p.blocks.getOrNull(i + 1); block(b) }; footer()
    }

    // ---------- النص ----------
    private fun paint(size: Float, color: Int = INK, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) semi else reg; hinting = Paint.HINTING_OFF }
    private enum class At { START, CENTER, END }
    /** free: اتجاه الفقرة من نصها نفسه (ملاحظات كتبها المستخدم)، وإلا اتجاه المستند */
    private fun lay(s: CharSequence, t: TextPaint, width: Float, at: At = At.START, free: Boolean = false, ltr: Boolean = false): StaticLayout {
        // في ورقة تُقرأ من اليسار: بيان عربي فيه أرقام فقرته من اليمين ومكانه كما هو، وغيره علامات اتجاه محل العزل (انظر fromLeft)
        val left = ltr || !rtl && !free; val turn = left && !ltr && s.any { it in 'ء'..'ي' } && s.none { it in 'A'..'Z' || it in 'a'..'z' || it in '\u2066'..'\u2069' }
        val x = same(s) { v -> glue(v).let { if (left) fromLeft(it) else it } }
        return StaticLayout.Builder.obtain(x, 0, x.length, t, max(1, width.toInt())).setIncludePad(false).setLineSpacing(0f, .96f)
            .setAlignment(when (at) { At.CENTER -> Layout.Alignment.ALIGN_CENTER; if (turn) At.END else At.START -> Layout.Alignment.ALIGN_NORMAL; else -> Layout.Alignment.ALIGN_OPPOSITE })
            .setTextDirection(if (turn) TextDirectionHeuristics.RTL else if (left) TextDirectionHeuristics.LTR else if (rtl && !free) TextDirectionHeuristics.RTL else if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).build()
    }
    /** يبدّل حروفاً بحروف مكانها، وتبقى ألوان النص */
    private fun same(s: CharSequence, f: (String) -> String): CharSequence { val v = f(s.toString()); return if (s is String || v == s.toString()) (if (s is String) v else s) else SpannableStringBuilder(s).also { b -> v.forEachIndexed { i, c -> if (c != s[i]) b.replace(i, i + 1, c.toString()) } } }
    /** لا يُكسر رقم أو رقم حساب على سطرين: يُصغَّر حتى يتسع */
    private fun fit(s: CharSequence, t: TextPaint, width: Float): TextPaint { val n = Layout.getDesiredWidth(s, t) + 1; if (n > width) t.textSize = max(t.textSize * .55f, t.textSize * width / n); return t }
    private fun one(s: String) = s.none { it == ' ' || it == '\n' } || s.length <= 26 && s.startsWith('\u2066') && s.indexOf('\u2069') == s.length - 1
    private fun Canvas.text(l: Layout, x: Float, y: Float) { save(); translate(x, y); l.draw(this); restore() }
    private fun Canvas.box(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Paint) = drawRoundRect(x, y, x + w, y + h, r, r, fill)
    private fun flat(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
    private fun edge(c: Int, width: Float = .7f) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = Paint.Style.STROKE; strokeWidth = width }
    private fun fade(x: Float, w: Float, a: Int, b: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(x, 0f, x + w, 0f, a, b, Shader.TileMode.CLAMP) }
    private fun Canvas.image(b: Bitmap, x: Float, y: Float, w: Float, h: Float, at: At = At.CENTER, alpha: Int = 255) {
        val k = min(w / b.width, h / b.height); val iw = b.width * k; val ih = b.height * k; val left = when (at) { At.START -> x; At.END -> x + w - iw; else -> x + (w - iw) / 2 }
        drawBitmap(b, null, RectF(left, y + (h - ih) / 2, left + iw, y + (h + ih) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.alpha = alpha })
    }
    /** موضع عنصر عرضه ew يبدأ من بداية السطر بمسافة at */
    private fun from(at: Float, ew: Float) = if (rtl) mx + cw - at - ew else mx + at

    // ---------- الصفحات ----------
    private fun page() {
        val n = pages.size; val ops = ArrayList<(Canvas) -> Unit>(); pages += ops; y = top
        ops += { c -> c.drawRect(0f, 0f, w.toFloat(), mm(5), fade(0f, w.toFloat(), TEAL, CORAL)); c.image(logo, (w - mm(105)) / 2, (h - mm(105)) / 2, mm(105), mm(105), alpha = 16) }
        ops += { c -> if (pages.size > 1) lay("${n + 1} / ${pages.size}", paint(7.5f, MUTED), mm(20), At.CENTER, ltr = true).let { c.text(it, (w - mm(20)) / 2, h - mm(6)) } }
        if (n > 0) y += mm(2)
    }
    /** يحجز ارتفاعاً ويرسم فيه؛ need: أقل ما يلزم بعده في الصفحة نفسها */
    private fun put(height: Float, gap: Float = 0f, need: Float = 0f, draw: (Canvas, Float) -> Unit) {
        if (y + gap + height + need > end && y > top + mm(4)) page() else y += gap
        val at = y; pages.last() += { c -> draw(c, at) }; y += height
    }

    private fun header() {
        val ih = if (p.badge != null) mm(24) else mm(26); val main = p.title.ifEmpty { p.sub.s }; val small = if (p.title.isEmpty()) p.sub.sub else p.sub.toString()
        val tw = cw - mm(40); val tp = fit(main, paint(25f, TEAL, true), tw); val t = lay(main, tp, tw, if (rtl) At.END else At.END); val s = if (small.isEmpty()) null else lay(small, paint(9f, MUTED), tw, At.END)
        put(ih, mm(3)) { c, y0 ->
            c.image(logo, from(0f, mm(36)), y0, mm(36), ih, if (rtl) At.END else At.START); val x = from(mm(40), tw)
            val b = p.badge; var ty = y0 + (ih - t.height - (s?.height ?: 0) - (if (b == null) 0f else 32f)) / 2; val mw = Layout.getDesiredWidth(main, tp); val tx = if (rtl) x else x + tw - mw
            tp.shader = LinearGradient(tx - x, 0f, tx - x + mw, 0f, TEAL, CORAL, Shader.TileMode.CLAMP); c.text(t, x, ty); ty += t.height; s?.let { c.text(it, x, ty); ty += it.height }
            if (b != null) {
                val bp = paint(10f, WHITE, true); val bw = Layout.getDesiredWidth(b.first, bp) + 22; val bx = if (rtl) x else x + tw - bw; c.box(bx, ty + 2, bw, 16f, 8f, fade(bx, bw, TEAL, TEAL_D)); lay(b.first, bp, bw, At.CENTER).let { c.text(it, bx, ty + 2 + (16 - it.height) / 2f) }
                lay(b.second, paint(8.5f, MUTED), tw, At.END).let { c.text(it, x, ty + 20) }
            }
        }
        put(1.5f, mm(3)) { c, y0 -> c.drawRect(mx, y0, mx + cw, y0 + 1.5f, flat(TINT)) }
        p.mark?.let { m ->
            val color = when (m.tone) { MarkTone.GREEN -> 0xFF1A9A5B.toInt(); MarkTone.AMBER -> 0xFFD98A00.toInt(); MarkTone.RED -> 0xFF9C1F31.toInt() }; val red = m.tone == MarkTone.RED; val tpM = paint(if (red) 46f else if (m.tone == MarkTone.AMBER) 16f else 23f, color, true); val l = lay(m.s, tpM, Layout.getDesiredWidth(m.s, tpM) + 4, At.CENTER)
            marks += { c -> val bw = l.width + mm(12); val bh = l.height + mm(3); val cx = if (red) w / 2f else w / 2f + if (rtl) mm(6) else -mm(6); val cy = if (red) h * .62f else top + mm(14)
                val layer = c.saveLayerAlpha(null, if (red) 165 else 150); c.rotate(if (red) -16f else -14f, cx, cy); c.drawRoundRect(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, 6f, 6f, edge(color, if (red) 3.5f else 2.2f)); c.text(l, cx - l.width / 2f, cy - l.height / 2f); c.restoreToCount(layer) }
        }
    }

    private fun footer() {
        val body = SpannableStringBuilder(); if (look.foot.isNotBlank()) body.append(PHONE.replace(look.foot.trim()) { ltr(it.value) }).append('\n')
        val s = body.length; body.append("Portist Lojistik"); body.setSpan(ForegroundColorSpan(TEAL_D), s, body.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); body.append(" · Import & Export"); if (p.note.isNotEmpty()) body.append(if (p.stamp) "\n" else " · ").append(p.note)
        val sw = if (p.stamp) mm(48) else 0f; val l = lay(body, paint(8.5f, MUTED), cw - sw - (if (p.stamp) mm(4) else 0f), if (p.stamp) At.START else At.CENTER); val fh = max(l.height.toFloat(), if (p.stamp) mm(17) else 0f) + mm(3)
        if (y + mm(4) + fh > end) page()
        val at = end - fh; pages.last() += { c -> c.drawRect(mx, at, mx + cw, at + 1.5f, flat(TINT)); c.text(l, from(0f, l.width.toFloat()), at + mm(3) + (fh - mm(3) - l.height) / 2); if (p.stamp) c.image(seal, from(cw - sw, sw), at + mm(3), sw, mm(17)) }
    }

    // ---------- الأجزاء ----------
    private var afterHead = false; private var afterBand = false
    private fun block(b: Block) { when (b) {
        is Steps -> steps(b); is Bars -> bars(b); is Band -> { band(b); afterBand = true; return }
        is Progress -> put(mm(2.4f), mm(2)) { c, y0 -> c.track(0f, y0, cw, mm(2.4f), b.share, TRACK, TEAL) }
        is Points -> b.items.forEach { s -> val l = lay(s, paint(9f), cw - mm(4)); put(l.height.toFloat(), mm(1.4f)) { c, y0 -> c.drawCircle(from(mm(1.4f), 0f), y0 + l.getLineBottom(0) / 2f, 1.6f, flat(TEAL)); c.text(l, from(mm(4), l.width.toFloat()), y0) } }
        is Facts -> facts(b); is Cards -> cards(b); is Table -> table(b); is Amount -> money(b); is Banks -> banks(b); is Signs -> signs(b)
        is Heading -> { val l = lay("${b.t} ${b.tail}".trim(), paint(11f, TEAL_D, true), cw); put(l.height.toFloat(), mm(4), mm(if (next is Band) 44 else 18)) { c, y0 -> c.text(l, mx, y0) }; y += mm(1); afterHead = true; return }
        is Para -> para(b)
        is Grand -> { val v = lay(b.value, paint(18f, WHITE, true), cw * .5f, At.END); val l = lay(b.label.toString(), paint(11f, WHITE, true), cw * .5f - mm(12)); val bh = max(v.height, l.height) + mm(5)
            put(bh, mm(4)) { c, y0 -> c.box(mx, y0, cw, bh, 6f, if (rtl) fade(mx, cw, CORAL_D, CORAL) else fade(mx, cw, CORAL, CORAL_D)); c.text(l, from(mm(6), l.width.toFloat()), y0 + (bh - l.height) / 2); c.text(v, from(cw - mm(6) - v.width, v.width.toFloat()), y0 + (bh - v.height) / 2) } }
        is Strip -> if (b.tone != null) { val red = b.tone == MarkTone.RED; val (a, v) = b.items[0]; val l = lay(a, paint(10f), cw * .4f); val r = lay(v, paint(10.5f, if (red) RED else GREEN, true), cw * .55f, At.END); val bh = max(l.height, r.height) + mm(4)
            put(bh, mm(3)) { c, y0 -> c.box(mx, y0, cw, bh, 6f, flat(if (red) 0xFFFDF1F1.toInt() else 0xFFEEF9F2.toInt())); c.box(mx, y0, cw, bh, 6f, edge(if (red) 0xFFE7B3B3.toInt() else 0xFFB9DFC9.toInt())); c.text(l, from(mm(4), l.width.toFloat()), y0 + (bh - l.height) / 2); c.text(r, from(cw - mm(4) - r.width, r.width.toFloat()), y0 + (bh - r.height) / 2) }
        } else { val iw = cw / b.items.size - mm(3); val ls = b.items.map { (a, v) -> lay(duo("$a: ", v), paint(9.5f), iw, At.CENTER) }; val bh = ls.maxOf { it.height } + mm(3); put(bh, mm(2)) { c, y0 -> c.box(mx, y0, cw, bh, 5f, flat(TINT)); ls.forEachIndexed { i, l -> c.text(l, from(cw / ls.size * i + mm(1.5f), iw), y0 + (bh - l.height) / 2) } } }
        is Person -> { val iw = cw - mm(10); val ls = listOf(lay(b.label, paint(8.5f, MUTED), iw), lay(b.name, paint(17f, TEAL_D, true), iw)) + b.lines.mapIndexed { i, x -> lay(x.s, paint(if (x.missing) 10f else if (i == 0) 13f else 11f, if (x.missing) AMBER else INK, i == 0 && !x.missing), iw) }; val bh = ls.sumOf { it.height } + mm(1) * b.lines.size + mm(5)
            put(bh, mm(3.5f)) { c, y0 -> c.box(mx, y0, cw, bh, 8f, edge(TEAL, 1.2f)); var yy = y0 + mm(2.2f); ls.forEachIndexed { i, l -> if (i > 1) yy += mm(1); c.text(l, mx + mm(5), yy); yy += l.height } } }
        is Verdict -> { val (fg, bg, ln) = when (b.tone) { MarkTone.GREEN -> Triple(GREEN, 0xFFEEF9F2, 0xFFB9DFC9); MarkTone.RED -> Triple(RED, 0xFFFDF1F1, 0xFFE7B3B3); MarkTone.AMBER -> Triple(AMBER, 0xFFFFF8EA, 0xFFECD3A0) }; val l = lay(b.s, paint(13f, fg, true), cw * .5f); val r = if (b.tail.isEmpty()) null else lay(b.tail, paint(11f, INK, true), cw * .5f - mm(10), At.END); val bh = max(l.height, r?.height ?: 0) + mm(6)
            put(bh, mm(1.5f)) { c, y0 -> c.box(mx, y0, cw, bh, 6f, flat(bg.toInt())); c.box(mx, y0, cw, bh, 6f, edge(ln.toInt())); c.text(l, from(mm(5), l.width.toFloat()), y0 + (bh - l.height) / 2); r?.let { c.text(it, from(cw - mm(5) - it.width, it.width.toFloat()), y0 + (bh - it.height) / 2) } } }
        is Sums -> { y += mm(2); b.items.forEach { (a, v) -> val sw = mm(78); val l = lay(a, paint(9.5f, MUTED), sw / 2); val r = lay(v, paint(9.5f, INK, true), sw / 2, At.END); put(max(l.height, r.height) + 2f) { c, y0 -> val at = cw - sw; c.text(l, from(at, sw / 2), y0); c.text(r, from(at + sw / 2, sw / 2), y0) } } }
        is Notes -> { val a = lay(b.label.toString(), paint(9.5f, TEAL_D, true), cw - mm(7)); val l = lay(b.s, paint(10f), cw - mm(7), free = true); val bh = a.height + l.height + mm(4.5f); put(bh, mm(3)) { c, y0 -> c.box(mx, y0, cw, bh, 5f, edge(LINE)); c.text(a, mx + mm(3.5f), y0 + mm(1.8f)); c.text(l, mx + mm(3.5f), y0 + mm(2.2f) + a.height) } }
        is Boxes -> { val gap = mm(6); val bw = (cw - gap * (b.items.size - 1)) / b.items.size; val bh = mm(30); val ls = b.items.map { lay(it, paint(9f, MUTED), bw - mm(6)) }; put(bh, mm(3)) { c, y0 -> ls.forEachIndexed { i, l -> val x = from((bw + gap) * i, bw); c.box(x, y0, bw, bh, 6f, edge(LINE)); c.text(l, x + mm(3), y0 + mm(2)) } } }
    }; afterHead = false; afterBand = false }
    private fun duo(a: String, v: String, ca: Int = MUTED, cv: Int? = null) = SpannableStringBuilder(a).apply { setSpan(ForegroundColorSpan(ca), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); val at = length; append(v); if (cv != null) setSpan(ForegroundColorSpan(cv), at, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }

    private fun para(b: Para) {
        when (b.style) {
            Style.BOX -> { val l = lay("${b.label} ${b.s}", paint(9.5f, TEAL_D, true), cw - mm(8)); val bh = l.height + mm(4); put(bh, mm(3)) { c, y0 -> c.box(mx, y0, cw, bh, 6f, edge(TEAL).apply { pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f) }); c.text(l, mx + mm(4), y0 + mm(2)) } }
            Style.CENTER -> lay(b.s, if (b.tone == null) paint(10f, MUTED) else paint(10f, if (b.tone == MarkTone.GREEN) GREEN else AMBER, true), cw, At.CENTER).let { l -> put(l.height.toFloat(), mm(1.5f)) { c, y0 -> c.text(l, mx, y0) } }
            Style.SMALL -> lay(b.s, paint(8.5f, MUTED), cw).let { l -> put(l.height.toFloat(), mm(2.5f)) { c, y0 -> c.text(l, mx, y0) } }
            // الفقرات الطويلة تنقسم بين الصفحات
            Style.BODY -> { y += mm(if (b.label.isEmpty()) .5f else 2f); (if (b.label.isEmpty()) b.s else "${b.label} ${b.s}").split('\n').forEach { s -> val l = lay(s.ifEmpty { " " }, paint(9.5f), cw, free = true); for (i in 0 until l.lineCount) { val a = l.getLineTop(i); val z = l.getLineBottom(i); put((z - a).toFloat()) { c, y0 -> c.save(); c.clipRect(0f, y0, w.toFloat(), y0 + z - a); c.text(l, mx, y0 - a); c.restore() } } } }
        }
    }

    private fun facts(b: Facts) {
        val n = b.cols; val gx = mm(3); val pad = mm(4); val col = (cw - pad * 2 - gx * (n - 1)) / n; val lines = ArrayList<ArrayList<Pair<Int, Fact>>>(); var at = n
        for (f in b.items) { val span = min(f.wide, n); if (at + span > n) { lines += ArrayList<Pair<Int, Fact>>(); at = 0 }; lines.last() += at to f; at += span }
        class One(val x: Float, val a: StaticLayout, val v: StaticLayout)
        val laid = lines.map { r -> r.map { (i, f) -> val fw = col * min(f.wide, n) + gx * (min(f.wide, n) - 1); val vp = paint(10.5f, INK, true); if (one(f.value)) fit(f.value, vp, fw); One(from(pad + (col + gx) * i, fw), lay(f.label.toString(), paint(8f, MUTED), fw), lay(f.value, vp, fw)) } }
        val hs = laid.map { r -> r.maxOf { it.a.height + it.v.height } + mm(1.4f) }; val title = b.title?.let { lay(it.toString(), paint(8.5f, TEAL_D, true), cw - pad * 2) }; val th = title?.let { it.height + mm(1) } ?: 0f; val bh = hs.sum() + th + mm(3.6f)
        put(bh, mm(3.5f)) { c, y0 ->
            c.box(mx, y0, cw, bh, 6f, flat(TINT)); c.box(from(0f, 2.4f), y0, 2.4f, bh, 1.2f, flat(TEAL)); title?.let { c.text(it, mx + pad, y0 + mm(1.8f)) }; var yy = y0 + mm(2.2f) + th
            laid.forEachIndexed { i, r -> r.forEach { c.text(it.a, it.x, yy); c.text(it.v, it.x, yy + it.a.height) }; yy += hs[i] }
        }
    }
    private fun cards(b: Cards) {
        val gap = mm(3); val bw = (cw - gap * (b.items.size - 1)) / b.items.size; val iw = bw - mm(7)
        val ls = b.items.map { k -> val on = k.shade != Shade.PLAIN; Triple(lay("${k.label} ${k.tail}".trim(), paint(8.5f, if (on) WHITE else MUTED), iw), lay(k.value, fit(k.value, paint(15f, if (on) WHITE else TEAL_D, true), iw), iw), if (k.sub.isEmpty()) null else lay(k.sub, paint(8f, if (on) WHITE else MUTED), iw)) }; val bh = ls.maxOf { it.first.height + it.second.height + (it.third?.height ?: 0) } + mm(4)
        put(bh, mm(3)) { c, y0 -> b.items.forEachIndexed { i, k -> val x = from((bw + gap) * i, bw)
            when (k.shade) { Shade.PLAIN -> { c.box(x, y0, bw, bh, 6f, flat(WHITE)); c.box(x, y0, bw, bh, 6f, edge(LINE)) }; Shade.DUE -> c.box(x, y0, bw, bh, 6f, fade(x, bw, CORAL, CORAL_D)); Shade.TEAL -> c.box(x, y0, bw, bh, 6f, fade(x, bw, TEAL, TEAL_D)) }
            c.text(ls[i].first, x + mm(3.5f), y0 + mm(2)); c.text(ls[i].second, x + mm(3.5f), y0 + mm(2) + ls[i].first.height); ls[i].third?.let { c.text(it, x + mm(3.5f), y0 + mm(2) + ls[i].first.height + ls[i].second.height) } } }
    }
    private fun money(b: Amount) {
        val l = lay(b.label.toString(), paint(8.5f, MUTED), cw, At.CENTER); val v = lay(b.value, paint(23f, TEAL_D, true), cw, At.CENTER); val t = if (b.words.isEmpty()) null else lay(b.words, paint(9.5f), cw - mm(10), At.CENTER); val bh = l.height + v.height + (t?.height ?: 0) + mm(5)
        put(bh, mm(3.5f)) { c, y0 -> c.box(mx, y0, cw, bh, 8f, flat(TINT)); c.box(mx, y0, cw, bh, 8f, edge(TEAL, 1.2f)); var yy = y0 + mm(2); c.text(l, mx, yy); yy += l.height; c.text(v, mx, yy); yy += v.height; t?.let { c.text(it, mx + mm(5), yy) } }
    }

    /** شريط يمتلئ من بداية السطر */
    private fun Canvas.track(at: Float, y0: Float, w: Float, h: Float, share: Double, back: Int, fill: Int) { box(from(at, w), y0, w, h, h / 2, flat(back)); if (share > 0) max(h, w * min(1.0, share).toFloat()).let { box(from(at, it), y0, it, h, h / 2, flat(fill)) } }
    private fun steps(b: Steps) {
        val n = b.items.size; val sw = cw / n; val iw = sw - mm(3); val r = mm(4.2f); val off = 0xFFCDDADC.toInt()
        val ls = b.items.mapIndexed { i, s -> lay(s.label, paint(9.5f, if (i == b.at) TEAL_D else if (i < b.at) INK else MUTED, true), iw, At.CENTER) to lay(s.sub, paint(8.5f, if (s.warm) AMBER else MUTED), iw, At.CENTER) }; val lh = ls.maxOf { it.first.height }
        put(r * 2 + mm(2) + lh + ls.maxOf { it.second.height }, mm(4)) { c, y0 -> val cy = y0 + r
            for (i in 1 until n) { val x = from(sw * (i - .5f), sw); c.drawRect(x, cy - mm(.5f), x + sw, cy + mm(.5f), flat(if (i <= b.at) TEAL else off)) }
            ls.forEachIndexed { i, (a, s) -> val x = from(sw * (i + .5f), 0f)
                if (i < b.at) { c.drawCircle(x, cy, r, flat(TEAL)); c.drawPath(Path().apply { moveTo(x - r * .42f, cy + r * .04f); lineTo(x - r * .1f, cy + r * .36f); lineTo(x + r * .44f, cy - r * .3f) }, edge(WHITE, mm(.8f)).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }) }
                else { if (i == b.at) c.drawCircle(x, cy, r + mm(1.1f), flat(0xFFD3EEEA.toInt())); c.drawCircle(x, cy, r, flat(WHITE)); c.drawCircle(x, cy, r - mm(.5f), edge(if (i == b.at) TEAL else off, mm(1))); if (i == b.at) c.drawCircle(x, cy, mm(1.7f), flat(TEAL)) else lay("${i + 1}", paint(9.5f, MUTED, true), r * 2, At.CENTER).let { c.text(it, x - r, cy - it.height / 2f) } }
                c.text(a, from(sw * i + mm(1.5f), iw), y0 + r * 2 + mm(1.6f)); c.text(s, from(sw * i + mm(1.5f), iw), y0 + r * 2 + mm(2) + lh) }
        }
    }
    private fun bars(b: Bars) {
        val most = max(1.0, b.items.maxOfOrNull { it.left + it.done } ?: 0.0); val nw = mm(44); val vw = mm(26); val bw = cw - nw - vw; val h = mm(4.4f)
        b.items.forEachIndexed { i, k -> val name = lay(duo("${k.label} ", k.count, INK, MUTED), paint(9f), nw - mm(7)); val v = lay(k.value, paint(9f, INK, true), vw, At.END); val rh = max(name.height.toFloat(), h) + mm(1.6f)
            put(rh, if (i == 0) mm(1.5f) else 0f) { c, y0 -> val cy = y0 + rh / 2; val x = from(nw, bw); val a = (k.left / most * bw).toFloat(); val z = (k.done / most * bw).toFloat(); val gap = if (a > 0 && z > 0) 1.5f else 0f
                c.drawCircle(from(mm(1.6f), 0f), cy, mm(1.4f), flat(k.color)); c.text(name, from(mm(5), name.width.toFloat()), cy - name.height / 2f); c.box(x, cy - h / 2, bw, h, 3f, flat(TRACK))
                c.save(); c.clipPath(Path().apply { addRoundRect(RectF(x, cy - h / 2, x + bw, cy + h / 2), 3f, 3f, Path.Direction.CW) }); if (a > 0) from(nw, a).let { c.drawRect(it, cy - h / 2, it + a, cy + h / 2, flat(k.color)) }
                if (z > 0) { if (gap > 0) from(nw + a, gap).let { c.drawRect(it, cy - h / 2, it + gap, cy + h / 2, flat(WHITE)) }; from(nw + a + gap, z - gap).let { c.drawRect(it, cy - h / 2, it + z - gap, cy + h / 2, flat(k.color).apply { alpha = 90 }) } }; c.restore()
                c.text(v, from(cw - vw, vw), cy - v.height / 2f) } }
    }
    /** ترويسة قسم ملوّنة، ويليها جدولها ملتصقاً بها */
    private fun band(b: Band) {
        val pad = mm(4); val bar = mm(32); val tp = paint(12f, WHITE, true); val t = lay(b.title, tp, min(cw * .34f, Layout.getDesiredWidth(b.title, tp) + 2)); val iw = cw - pad * 2 - t.width - bar - mm(10); val l = lay(b.parts.joinToString("   ·   "), paint(8.5f, WHITE), iw); val bh = max(t.height, l.height) + mm(3.6f)
        put(bh, mm(5), mm(26)) { c, y0 -> c.drawPath(Path().apply { addRoundRect(RectF(mx, y0, mx + cw, y0 + bh), floatArrayOf(6f, 6f, 6f, 6f, 0f, 0f, 0f, 0f), Path.Direction.CW) }, flat(b.color)); c.text(t, from(pad, t.width.toFloat()), y0 + (bh - t.height) / 2); c.text(l, from(pad + t.width + mm(5), iw), y0 + (bh - l.height) / 2); c.track(cw - pad - bar, y0 + (bh - mm(2)) / 2, bar, mm(2), b.share, 0x4DFFFFFF, WHITE) }
    }

    private fun table(b: Table) {
        val n = b.w.size; val plain = b.head.isEmpty(); val size = if (!b.solid) (if (plain) 9.5f else 8.5f) else if (n > 10) 7f else if (n > 8) 8f else 9f; val pad = mm(1.5f); val real = b.rows.filter { !it.wide }
        // لا تنكسر كلمة ولا يصغر رقم: ما ينقص عموداً يؤخذ من عمود النص العريض، ثم مما يزيد عن حاجة بقية الأعمدة
        val width = b.w.map { it / b.w.sum() * cw }.toFloatArray(); val wide = b.w.indices.maxByOrNull { b.w[it] }!!
        fun least(s: String, z: Float) = glue(s).let { g -> if (one(g) || g.startsWith('\u2066')) listOf(g) else g.split(' ', '\n') }.maxOf { Layout.getDesiredWidth(it, paint(z, INK, true)) } + pad * 2 + 1
        val want = FloatArray(n) { i -> min(cw * .3f, (real.flatMap { r -> r.cells[i].let { listOf(it.s to size, it.sub to size * .86f) } } + listOf(b.foot.getOrNull(i).orEmpty() to size, b.head.getOrNull(i)?.s.orEmpty() to size)).maxOf { (s, z) -> if (s.isEmpty()) 0f else least(s, z) }) }
        val need = (0 until n).sumOf { if (it == wide) 0.0 else max(0f, want[it] - width[it]).toDouble() }.toFloat(); val spare = FloatArray(n) { if (it == wide) 0f else max(0f, width[it] - want[it]) }
        if (need > 0) { val give = min(need, max(0f, width[wide] - max(want[wide], cw * (if (n > 7) .18f else .24f)))); val more = min(need - give, spare.sum())
            for (i in 0 until n) if (i == wide) width[i] -= give else if (want[i] > width[i]) width[i] += (want[i] - width[i]) * (give + more) / need else if (more > 0) width[i] -= spare[i] * more / spare.sum() }
        val xs = FloatArray(n); var acc = 0f; for (i in 0 until n) { xs[i] = from(acc, width[i]); acc += width[i] }
        fun at(i: Int) = if (i == b.lead || b.solid && i == 0 || i in b.start) At.START else if (plain) At.END else At.CENTER
        fun part(s: String, i: Int, z: Float, color: Int, bold: Boolean, strike: Boolean = false): StaticLayout { val tp = paint(z, color, bold); tp.isStrikeThruText = strike; val iw = width[i] - pad * 2; if (one(s)) fit(s, tp, iw); return lay(s, tp, iw, at(i)) }

        val hd = b.head.mapIndexed { i, t -> part(t.s, i, size, if (b.solid) WHITE else TEAL_D, true) to (if (t.sub.isEmpty()) null else part(ltr(t.sub), i, size * .78f, if (b.solid) WHITE else MUTED, false)) }; val hh = if (plain) 0f else hd.maxOf { it.first.height + (it.second?.height ?: 0) } + mm(if (b.solid) 3.6f else 2.2f)
        val head = { c: Canvas, y0: Float ->
            if (b.solid) { val r = 5f; c.drawPath(Path().apply { addRoundRect(RectF(mx, y0, mx + cw, y0 + hh), floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW) }, if (rtl) fade(mx, cw, TEAL_D, TEAL) else fade(mx, cw, TEAL, TEAL_D)) }
            else if (!plain) { c.drawRect(mx, y0, mx + cw, y0 + hh, flat(TINT)); c.drawRect(mx, y0 + hh - 1.4f, mx + cw, y0 + hh, flat(TEAL)) }
            hd.forEachIndexed { i, (a, s) -> val th = a.height + (s?.height ?: 0); val yy = y0 + (hh - th) / 2; c.text(a, xs[i] + pad, yy); s?.let { c.text(it, xs[i] + pad, yy + a.height) } }
        }
        var first = true
        /** keep: ارتفاع ما يجب أن يبقى مع السطر في الصفحة نفسها */
        fun line(rh: Float, keep: Float = 0f, draw: (Canvas, Float) -> Unit) {
            val gap = if (!first || afterBand) 0f else if (afterHead) mm(.5f) else mm(3.5f)
            if (first || y + rh + keep > end) { if (!first || y + gap + hh + rh + keep > end) page(); if (first) y += gap; first = false; val at = y; pages.last() += { c -> head(c, at) }; y += hh }
            val at = y; pages.last() += { c -> draw(c, at) }; y += rh
        }
        val vp = mm(if (b.solid) 2.8f else 2f); class Laid(val h: Float, val draw: (Canvas, Float) -> Unit)
        val laid = b.rows.mapIndexed { k, r ->
            val last = b.rows.getOrNull(k + 1)?.wide != true
            if (r.wide) { val before = (0 until b.lead).sumOf { width[it].toDouble() }.toFloat(); val l = lay(r.cells[0].s, paint(size * .95f, MUTED), cw - before - pad * 2); val rh = l.height + mm(1.4f)
                return@mapIndexed Laid(rh) { c, y0 -> c.drawRect(mx, y0, mx + cw, y0 + rh, flat(0xFFF8FCFB.toInt())); c.text(l, from(before + pad, l.width.toFloat()), y0 + mm(.7f)); if (last) c.drawRect(mx, y0 + rh - .6f, mx + cw, y0 + rh, flat(LINE)) } }
            val col = if (r.muted) 0xFF9AA9AC.toInt() else INK
            val ls = r.cells.mapIndexed { i, x -> part(x.s, i, size, if (b.solid && x.bold && !r.muted) TEAL_D else col, x.bold, r.void) to (if (x.sub.isEmpty()) null else part(x.sub.removePrefix("· "), i, size * .86f, if (r.muted) col else MUTED, false)) }; val rh = ls.maxOf { it.first.height + (it.second?.height ?: 0) } + vp
            Laid(rh) { c, y0 -> if (r.tint) c.box(mx, y0, cw, rh, 4f, flat(TINT)); if (b.solid) c.drawRect(xs[n - 1], y0, xs[n - 1] + width[n - 1], y0 + rh, flat(TINT)); if (last) c.drawRect(mx, y0 + rh - .6f, mx + cw, y0 + rh, flat(LINE)); ls.forEachIndexed { i, (a, s) -> val th = a.height + (s?.height ?: 0); val yy = y0 + (rh - th) / 2; c.text(a, xs[i] + pad, yy); s?.let { c.text(it, xs[i] + pad, yy + a.height) } } }
        }
        laid.forEachIndexed { k, x -> var keep = 0f; var j = k + 1; if (!b.rows[k].wide) while (b.rows.getOrNull(j)?.wide == true) keep += laid[j++].h; line(x.h, keep, x.draw) }
        if (b.foot.isNotEmpty()) { val ls = b.foot.mapIndexed { i, s -> part(s, i, size, INK, true) }; val rh = ls.maxOf { it.height } + vp; line(rh) { c, y0 -> c.box(mx, y0, cw, rh, 4f, flat(TINT)); ls.forEachIndexed { i, l -> c.text(l, xs[i] + pad, y0 + (rh - l.height) / 2) } } }
        if (b.rows.isEmpty() && b.foot.isEmpty()) line(mm(6)) { c, y0 -> c.drawRect(mx, y0 + mm(6) - .6f, mx + cw, y0 + mm(6), flat(LINE)) }
    }

    /** بيانات الحسابات تُكتب من اليسار بالأحرف اللاتينية في كل اللغات */
    private fun banks(b: Banks) {
        val real = b.list.filter { it < BANK_INFO.size }; val sham = BANK_INFO.size in b.list; val n = real.size + if (sham) 1 else 0; val bw = cw / n; val pad = mm(3); val iw = bw - pad * 2
        val title = lay(if (real.isEmpty()) "معلومات الدفع · Payment Details" else "Hesap Bilgileri · Bank Details", paint(8.5f, WHITE, true), cw - pad * 2, ltr = true); val acc = if (real.isEmpty()) null else lay("Account Name: $ACCOUNT_NAME", paint(8f, INK, true), cw - pad * 2, ltr = true)
        val col = real.map { i -> val k = BANK_INFO[i]; listOf(lay(k.name, paint(8.5f, TEAL_D, true), iw, ltr = true)) + (listOf("Swift: " to k.swift) + k.ibans.map { "IBAN ${it.first}: " to it.second }).map { (a, v) -> val s = duo(a, v); lay(s, fit(s, paint(8f), iw), iw, ltr = true) } }
        val qr = pic(R.drawable.sham_qr); val shamName = lay(BANKS.last(), paint(8.5f, TEAL_D, true), iw, At.CENTER); val who = lay(SHAM_NAME, paint(8.5f, INK, true), iw, At.CENTER); val code = lay(SHAM_CODE, fit(SHAM_CODE, paint(6.5f), iw), iw, At.CENTER, ltr = true)
        val hh = title.height + mm(2); val ah = acc?.let { it.height + mm(2) } ?: 0f; val bh = hh + ah + max(col.maxOfOrNull { l -> l.sumOf { it.height }.toFloat() + mm(3) } ?: 0f, if (sham) shamName.height + mm(27) + who.height + code.height + mm(3) else 0f)
        put(bh, mm(3.5f)) { c, y0 ->
            c.drawPath(Path().apply { addRoundRect(RectF(mx, y0, mx + cw, y0 + hh), floatArrayOf(5f, 5f, 5f, 5f, 0f, 0f, 0f, 0f), Path.Direction.CW) }, fade(mx, cw, TEAL, TEAL_D)); c.text(title, mx + pad, y0 + mm(1)); acc?.let { c.text(it, mx + pad, y0 + hh + mm(1)); c.drawRect(mx, y0 + hh + ah - .6f, mx + cw, y0 + hh + ah, flat(LINE)) }
            c.box(mx, y0, cw, bh, 5f, edge(LINE)); val y1 = y0 + hh + ah + mm(1.5f)
            col.forEachIndexed { i, l -> var yy = y1; val x = mx + bw * i; l.forEach { c.text(it, x + pad, yy); yy += it.height }; if (i < n - 1) c.drawRect(x + bw - .6f, y0 + hh + ah, x + bw, y0 + bh, flat(LINE)) }
            if (sham) { val x = mx + bw * (n - 1) + pad; c.text(shamName, x, y1); c.image(qr, x, y1 + shamName.height + mm(1), iw, mm(25)); c.text(who, x, y1 + shamName.height + mm(27)); c.text(code, x, y1 + shamName.height + mm(27) + who.height) }
        }
    }
    private fun signs(b: Signs) {
        val bh = mm(24); val qw = mm(21); val sw = mm(54); val gap = mm(4); val two = b.to != null; val lw = if (two) (cw - sw - qw - gap * 3) / 2 else mm(58)
        fun Canvas.sign(at: Float, t: Tx, name: String, y0: Float) { val x = from(at, lw); text(lay(t.toString(), paint(8.5f, MUTED), lw, if (two) At.CENTER else At.START), x, y0 + mm(1)); drawRect(x, y0 + mm(18), x + lw, y0 + mm(18) + .7f, flat(MUTED)); if (name.isNotEmpty()) text(lay(name, paint(8.5f), lw, At.CENTER), x, y0 + mm(19)) }
        put(bh, mm(5)) { c, y0 -> c.sign(0f, b.from, b.fromName, y0); val sx = if (two) lw + gap else (cw - sw) / 2 + mm(6); c.image(seal, from(sx, sw), y0, sw, mm(23)); if (two) c.sign(sx + sw + gap, b.to!!, b.toName, y0); c.qr(b.qr, from(cw - qw, qw), y0 + mm(1), qw) }
    }
    private fun Canvas.qr(s: String, x: Float, y: Float, size: Float) {
        val m = QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8")); val k = size / m.width; val f = Paint().apply { color = INK }
        for (r in 0 until m.height) { var a = 0; while (a < m.width) { if (!m[a, r]) { a++; continue }; var z = a; while (z < m.width && m[z, r]) z++; drawRect(x + a * k, y + r * k, x + z * k, y + (r + 1) * k + .05f, f); a = z } }
    }

    // ---------- الإخراج ----------
    fun draw(c: Canvas, i: Int) { pages[i].forEach { it(c) }; if (i == 0) marks.forEach { it(c) } }
    fun bitmap(i: Int, px: Int): Bitmap { val k = px / w.toFloat(); return Bitmap.createBitmap(px, (h * k).toInt(), Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(WHITE); scale(k, k); draw(this, i) } } }
    /** ملف في مجلد مؤقت يُتاح للمشاركة؛ وتُحذف ملفات الأيام السابقة */
    fun pdf(dir: File): File {
        dir.mkdirs(); dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000) it.delete() }
        val f = File(dir, fileName(p)); val d = PdfDocument()
        try { for (i in pages.indices) { val pg = d.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create()); draw(pg.canvas, i); d.finishPage(pg) }; f.outputStream().use(d::writeTo) } finally { d.close() }
        return f
    }
}
