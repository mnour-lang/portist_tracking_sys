package com.portist.core

/**
 * ترجمة نصوص الواجهة لحظة عرضها فقط: البيانات والشيفرة تبقى بالعربية كما في الموقع، وما لا ترجمة له (اسم عميل أو ملاحظة) يظهر كما هو.
 * القاموس resources/ui.tsv يبنيه tools/words.js من قاموس الموقع وترجمات tools/ui-words.tsv.
 * الجمل المركّبة: قالب فيه {} لقيمة و{#} لعدد، ثم التقسيم عند الفواصل. لا يُقبل القالب إلا إن فُهمت قيمه كلها،
 * كي لا تُترجم كلمة من ملاحظة كتبها أحد؛ فما كتبه الناس داخل جملة من التطبيق يُعلَّم بـ own(…).
 */
class Tongue private constructor(val code: String) {
    private class Mold(key: String, val out: String) {
        val lits = key.split(GROUP); val count = GROUP.findAll(key).map { it.value == "{#}" }.toList(); val weight = lits.sumOf(::letters)
        /** كل الطرق الممكنة لمطابقة القالب، من الأقصر */
        fun fits(s: String, number: (String) -> Boolean): Sequence<List<String>> { if (!s.startsWith(lits[0]) || !s.endsWith(lits.last()) || s.length < lits.sumOf { it.length }) return emptySequence(); return step(s, 1, lits[0].length, number) }
        private fun step(s: String, k: Int, at: Int, number: (String) -> Boolean): Sequence<List<String>> = sequence {
            val l = lits[k]; val last = k == lits.size - 1; var i = if (last) s.length - l.length else s.indexOf(l, at)
            while (i >= at) {
                val g = s.substring(at, i)
                if (g.isNotBlank() && (!count[k - 1] || number(g))) { if (last) yield(listOf(g)) else step(s, k + 1, i + l.length, number).forEach { yield(listOf(g) + it) } }
                i = if (last) -1 else s.indexOf(l, i + 1)
            }
        }
        fun fill(v: List<String>) = SLOT.replace(out) { m -> v[m.groupValues[1].toInt() - 1] }
    }
    /** left: حروف عربية بلا ترجمة؛ said: من القاموس لا من البيانات؛ weak: تخمين لا يُعتد به بجوار نص لا ترجمة له */
    private class Out(val text: String, val left: Int, val said: Boolean = false, val weak: Boolean = false)

    private val whole = HashMap<String, String>(); private val molds: List<Mold>
    init {
        val at = if (code == "tr") 2 else 1; val all = ArrayList<Mold>()
        Tongue::class.java.getResourceAsStream("/ui.tsv")!!.bufferedReader().useLines { ls -> ls.forEach { l ->
            val p = l.split('\t').map { it.replace("\\n", "\n") }; if (p.size == 3) { if ('{' in p[0]) all += Mold(p[0], p[at]) else whole[p[0]] = p[at] }
        } }
        molds = all.sortedWith(compareByDescending<Mold> { it.weight }.thenByDescending { m -> m.lits.sumOf { it.length } })
    }
    private val seen = object : LinkedHashMap<String, String>(256, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, String>?) = size > 3000 }

    @Synchronized fun tr(s: String): String = if (s.isEmpty()) s else seen.getOrPut(s) { find(s) }
    private fun find(s: String): String {
        val kept = ArrayList<String>(); val t = shelve(s, kept) ?: return s; val o = Run(kept).go(t); val all = letters(t)
        val r = if (o.left > 0 && o.left == all && ARROW !in t) aside(t) else o.text
        return buildString { for (c in r) if (c >= SHELF && c - SHELF < kept.size) append(kept[c - SHELF]) else append(c) }.also { watch?.invoke(s, it, o.left) }
    }
    /** للاختبارات: كل نص عُرض وترجمته، وعدد الحروف التي بقيت بلا ترجمة */
    @Volatile var watch: ((String, String, Int) -> Unit)? = null

    /** kept: ما عُزل في النص من رموز وأرقام وأسماء، ومكان كل منها فيه حرف واحد فلا يُفتَّش داخله */
    private inner class Run(private val kept: List<String>) {
        private val memo = HashMap<String, Out>(); private var fuel = 600
        fun go(s: String): Out = memo[s] ?: find(s).also { memo[s] = it }
        private fun number(s: String) = NUMBER.matches(if (s.length == 1 && s[0] >= SHELF && s[0] - SHELF < kept.size) bare(kept[s[0] - SHELF]) else s)

        private fun find(s: String): Out {
            if (letters(s) == 0) return Out(latin(s), 0)
            val t = s.trim(); if (t.length < s.length) { val i = s.indexOf(t); return go(t).let { Out(s.substring(0, i) + it.text + s.substring(i + t.length), it.left, it.said, it.weak) } }
            whole[t]?.let { return Out(it, 0, true) }
            val leaf = leaf(t); if (fuel-- <= 0) return leaf
            // كل قيم القالب مفهومة، وإلا فلا يُستعمل. والقيمة التي فيها فاصل بين جزأين يسبقها التقسيم عنده
            val loose = ArrayList<Pair<Mold, List<String>>>()
            for (m in molds) for (g in m.fits(t, ::number)) if (g.any(::wide)) loose += m to g else mold(m, g)?.let { return it }
            // علامة في آخر النص، أو قوسان حوله أو في آخره، أو رمز بعد كلمة
            END[t.last()]?.let { p -> val o = go(t.dropLast(1)); if (o.left == 0) return Out(o.text + p, 0, o.said, o.weak) }
            for ((a, b) in PAIRS) if (t.length > 2 && t.first() == a[0] && t.indexOf(a[1]) == t.length - 1) { val o = go(t.substring(1, t.length - 1)); if (o.left == 0) return Out(b[0] + o.text + b[1], 0) }
            TAIL.matchEntire(t)?.let { m -> val a = go(m.groupValues[1]); if (a.left == 0) { val b = go(m.groupValues[2]); if (b.left == 0) return Out("${a.text} (${b.text})", 0, a.said, a.weak) } }
            var best: Out? = null
            for ((sep, to) in SPLIT) if (sep in t) split(t, sep, to)?.let { if (it.left == 0) return it; if (best.let { b -> b == null || it.left < b.left }) best = it }
            for ((m, g) in loose) mold(m, g)?.let { return it }
            if (t.last() >= SHELF && t[t.length - 2] == ' ') go(t.dropLast(2)).let { if (it.left == 0) return Out(it.text + t.takeLast(2), 0, it.said, it.weak) }
            // عدد يسبق المعدود
            COUNTED.matchEntire(t)?.let { m -> val o = go(m.groupValues[2]); if (o.left == 0) return Out(m.groupValues[1] + " " + lower(o.text), 0, weak = true) }
            return best ?: leaf
        }
        private fun leaf(t: String) = Out("\u2068$t\u2069", letters(t))
        private fun mold(m: Mold, g: List<String>): Out? = Out(m.fill(g.map { v -> go(v).also { if (it.left > 0) return null }.text }), 0, true)
        private fun split(t: String, sep: String, to: String): Out? {
            val s = if (sep == STOP) t.split(SENTENCE) else t.split(sep); var p = s.map(::go); if (p.any { it.left > 0 }) p = p.mapIndexed { i, o -> if (o.weak) leaf(s[i]) else o }; val left = p.sumOf { it.left }
            if (left == letters(t) && sep != ARROW) return null
            return Out(p.mapIndexed { i, o -> if (i > 0 && to == ", " && o.said) lower(o.text) else o.text }.joinToString(to), left)
        }
    }
    /** كلمة من القاموس بعد فاصلة لا تبدأ بحرف كبير، إلا الأسماء */
    private fun lower(s: String): String = if (s.length > 1 && s[0].isUpperCase() && s[1].isLowerCase() && NAMES.none { s.startsWith(it) }) s.substring(0, 1).lowercase(java.util.Locale(code)) + s.substring(1) else s

    companion object {
        // القوس } يُكتب \} دائماً: محرك أندرويد يرفضه دونها ويتوقف التطبيق، ولا يظهر ذلك في اختبارات الحاسوب
        private val GROUP = Regex("""\{#?\}"""); private val SLOT = Regex("""\{(\d)\}"""); private val NUMBER = Regex("""-?\d[\d.,]*"""); private val SENTENCE = Regex("""(?<=[.؟!]) """); private val TAIL = Regex("""(.+) \(([^()]+)\)""")
        private const val ARROW = " ← "; private const val STOP = ". "
        private val SPLIT = listOf("\n" to "\n", " · " to " · ", STOP to " ", "، " to ", ", "  " to "  ", ": " to ": ", ARROW to " → ", " — " to " — ", " × " to " × ")
        private val COUNTED = Regex("(-?\\d[\\d.,]*) ([^\\d].*)")
        /** قيمة فيها فاصل بين جزأين، أو تنتهي به، أو هي القوسان في آخر عنوان: «متأخرة (3)» */
        private fun wide(v: String) = SPLIT.any { it.first in v } || v.trim().let { it.isNotEmpty() && (it.last() in "·،:←—" || it.first() in "·،:←—" || it.first() == '(' && it.last() == ')') }
        private val END = mapOf('.' to ".", '؟' to "?", '!' to "!", ':' to ":", '…' to "…", '،' to ",")
        private val PAIRS = listOf("()" to "()", "«»" to "“”")
        private val NAMES = listOf("WhatsApp", "Android", "Portist", "Excel", "English", "Arabic", "Turkish", "Türk", "Arap", "İngiliz")
        private const val SHELF = '\uE000'
        /** يضع مكان كل نص معزول (ltr وown وmoney) حرفاً واحداً */
        private fun shelve(s: String, kept: MutableList<String>): String? {
            if (s.any { it in SHELF..'\uF8FF' }) return null
            if (s.none { it in '\u2066'..'\u2068' }) return s
            val b = StringBuilder(); var deep = 0; var from = 0
            s.forEachIndexed { i, c -> if (c in '\u2066'..'\u2068') { if (deep++ == 0) from = i } else if (c == '\u2069' && deep > 0) { if (--deep == 0) { b.append(SHELF + kept.size); kept += s.substring(from, i + 1) } } else if (deep == 0) b.append(c) }
            return if (deep > 0 || kept.size > 6000) null else b.toString()
        }
        private fun bare(s: String) = s.filter { it !in '\u2066'..'\u2069' }
        private fun letter(c: Char) = c in 'ء'..'ي' || c in 'ٱ'..'ۓ'
        private fun letters(s: String) = s.count(::letter)
        /** ملاحظة عربية فيها أرقام أو ترقيم تُعزل كي لا ينقلب ترتيبها داخل صفحة تُقرأ من اليسار */
        private fun aside(s: String) = if (s.all { letter(it) || it == ' ' }) s else s.split('\n').joinToString("\n") { if (letters(it) > 0) "\u2068$it\u2069" else it }
        private fun latin(s: String) = if (s.none { it in "،؛؟←«»" }) s else s.map { when (it) { '،' -> ','; '؛' -> ';'; '؟' -> '?'; '←' -> '→'; '«' -> '“'; '»' -> '”'; else -> it } }.joinToString("")
        private val made = HashMap<String, Tongue>()
        @Synchronized fun of(code: String): Tongue = made.getOrPut(code) { Tongue(code) }
        /** لغة الواجهة، وبها تبدأ المستندات الجديدة وما يكتبه التطبيق فيها من نفسه (بيان الوصل مثلاً)، كما في الموقع */
        @Volatile var docLang = "ar"
        fun write(ar: String) = if (docLang == "ar") ar else bare(of(docLang).tr(ar))
        /** لغات الواجهة كما في الموقع */
        val ALL = listOf("ar" to "العربية", "en" to "English", "tr" to "Türkçe")
    }
}
/** اسم أو نص كتبه الناس داخل جملة من التطبيق: تُترجم الجملة حوله ويبقى كما كُتب. للعرض فقط، لا فيما يُحفظ أو يُنسخ */
fun own(s: String): String = if (s.isBlank() || Tongue.docLang == "ar") s else "\u2068$s\u2069"
/** كلمة قد تكون من كلمات التطبيق وقد يكون كتبها أحد (اسم عمود، نوع تكلفة، «الناقل») داخل جملة */
fun term(s: String): String = if (Tongue.docLang == "ar") s else own(Tongue.of(Tongue.docLang).tr(s))

/*
 * الرسم في فقرة تُقرأ من اليسار (الإنجليزية والتركية): أندرويد يخطئ ترتيب الأجزاء من السطر الثاني فصاعداً إن عُزل بينها رمز أو مبلغ،
 * أو كان في النص العربي رقم، لأن AndroidBidi.directions يقرأ مستويات أول الفقرة بدل أول السطر. الفقرة التي تُقرأ من اليمين سليمة. يختبره LineOrderTest.
 */
/** علامتا اتجاه محل عزل الرموز والمبالغ: الترتيب نفسه بلا ذلك الخطأ. الطول لا يتغير */
fun fromLeft(s: String): String {
    if ('\u2066' !in s) return s
    val b = StringBuilder(s); var deep = 0; var open = false
    for (i in b.indices) when (b[i]) {
        '\u2066' -> if (deep == 0 && !open) { b.setCharAt(i, '\u200E'); open = true } else deep++
        '\u2067', '\u2068' -> deep++
        '\u2069' -> if (deep > 0) deep-- else if (open) { b.setCharAt(i, '\u200E'); open = false }
    }
    return b.toString()
}
/** ما كتبه الناس وحده، لا كلام من التطبيق معه: بلا عزل، ليأخذ اتجاه فقرته من كلامه. وإلا null */
fun alone(s: String): String? {
    if ('\u2068' !in s) return null
    return s.split('\n').map { l ->
        var deep = 0; val whole = l.length > 2 && l[0] == '\u2068' && l.indexOfFirst { c -> if (c in '\u2066'..'\u2068') deep++ else if (c == '\u2069') deep--; deep == 0 } == l.length - 1
        if (whole) l.substring(1, l.length - 1) else if (l.any { it.isLetter() || it in '\u2066'..'\u2069' }) return null else l
    }.joinToString("\n")
}
