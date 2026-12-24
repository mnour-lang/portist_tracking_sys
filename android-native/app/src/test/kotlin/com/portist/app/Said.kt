package com.portist.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.text.TextLayoutResult
import com.portist.core.Tongue
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * اختبارات الواجهة كلها تعمل بلغة أخرى أيضاً: gradle :app:testDebugUnitTest -PuiLang=en (أو tr).
 * الاختبار يذكر النص بالعربية كما في الشيفرة، ويُقابَل بما عُرض ترجمةً له. وما بقي على الشاشة بالعربية يُكتب في build/lang للمراجعة:
 * «?» جملة من التطبيق لم تُترجم (نقصت ترجمة أو علامة own)، و«=» نص بلا علامة (بيانات غالباً)، و«!» نص لم يمرّ على الترجمة أصلاً.
 */
object Said {
    val lang = System.getProperty("ui.lang").orEmpty()
    private val from = ConcurrentHashMap<String, MutableSet<String>>(); private val told = ConcurrentHashMap.newKeySet<String>()
    private val log by lazy { File("build/lang/$lang-${java.util.UUID.randomUUID()}.tsv").apply { parentFile.mkdirs() } }
    private fun arabic(s: String) = s.any { it in 'ء'..'ي' }
    /** بلا علامات الاتجاه التي تُضاف عند العرض (show في Language.kt)، والمسافة التي لا تنكسر مسافة عادية */
    private fun bare(s: String) = s.filter { it !in '\u2066'..'\u2069' && it != '\u200E' }.replace('\u00A0', ' ')
    private fun tell(s: String) { if (told.add(s)) synchronized(told) { log.appendText(s.replace("\n", "\\n") + "\n") } }
    fun start() { Tongue.of(lang).watch = { ar, out, left -> from.getOrPut(bare(out)) { ConcurrentHashMap.newKeySet() } += bare(ar); if (left > 0) tell("${if (ar.any { it in '\u2066'..'\u2068' }) "?" else "="}\t$ar\t$out") } }
    fun fits(shown: String, t: String, part: Boolean): Boolean { val x = bare(t); val ok = { s: String -> if (part) x in s else s == x }; val y = bare(shown); return ok(y) || from[y]?.any(ok) == true }
    fun look(nodes: List<SemanticsNode>) { if (lang.isNotEmpty()) nodes.forEach { n -> (n.texts() + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).filter { arabic(it) && !from.containsKey(bare(it)) }.forEach { tell("!\t$it") } } }
}
/** نص لا يتسع له مكانه في أي لغة: «…» مقصوص، و«-» كلمة انكسرت بين سطرين، و«=» زر من سطرين. يُكتب في build/lang/cut-* مع اسم الشاشة */
object Cut {
    private val told = ConcurrentHashMap.newKeySet<String>(); private val log by lazy { File("build/lang/cut-${Said.lang.ifEmpty { "ar" }}-${java.util.UUID.randomUUID()}.tsv").apply { parentFile.mkdirs() } }
    fun look(nodes: List<SemanticsNode>, screen: String) = nodes.forEach { n ->
        val l = ArrayList<TextLayoutResult>(); if (n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l) != true || l.isEmpty() || SemanticsProperties.EditableText in n.config) return@forEach
        val x = l[0]; val t = x.layoutInput.text.text; val button = generateSequence(n) { it.parent }.take(4).any { it.config.getOrNull(SemanticsProperties.Role) == Role.Button && SemanticsProperties.ContentDescription !in it.config }
        val m = x.multiParagraph; val why = if (m.didExceedMaxLines || m.height > x.size.height + 2 || (0 until x.lineCount).any { x.isLineEllipsized(it) || m.getLineWidth(it) > x.size.width + 2 }) "…" else if ((0 until x.lineCount - 1).any { i -> val e = x.getLineEnd(i); e in 1 until t.length && t[e - 1].isLetterOrDigit() && t[e].isLetterOrDigit() }) "-" else if (button && x.lineCount > 1) "=" else return@forEach
        if (told.add(why + t)) synchronized(told) { log.appendText("$why\t$screen\t${t.replace("\n", "\\n")}\n") }
    }
}
/** نصوص العنصر كما هي في الشيفرة: المسافة التي لا تنكسر (بين المبلغ وعملته) مسافة عادية */
fun SemanticsNode.texts() = (config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)).map { it.replace('\u00A0', ' ') }

// بدائل أدوات Compose بالأسماء نفسها
fun hasText(t: String, substring: Boolean = false): SemanticsMatcher = SemanticsMatcher("نص «$t»") { n -> n.texts().any { if (Said.lang.isNotEmpty()) Said.fits(it, t, substring) else if (substring) t in it else it == t } }
fun hasContentDescription(t: String, substring: Boolean = false): SemanticsMatcher = if (Said.lang.isEmpty()) androidx.compose.ui.test.hasContentDescription(t, substring) else SemanticsMatcher("وصف «$t»") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { Said.fits(it, t, substring) } }
fun SemanticsNodeInteractionsProvider.onNodeWithText(t: String, substring: Boolean = false) = onNode(hasText(t, substring))
fun SemanticsNodeInteractionsProvider.onAllNodesWithText(t: String, substring: Boolean = false) = onAllNodes(hasText(t, substring))
fun SemanticsNodeInteractionsProvider.onNodeWithContentDescription(t: String, substring: Boolean = false) = onNode(hasContentDescription(t, substring))
fun SemanticsNodeInteractionsProvider.onAllNodesWithContentDescription(t: String, substring: Boolean = false) = onAllNodes(hasContentDescription(t, substring))
