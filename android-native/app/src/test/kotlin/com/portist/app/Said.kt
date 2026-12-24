package com.portist.app

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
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
    private fun bare(s: String) = s.filter { it !in '\u2066'..'\u2069' }
    private fun tell(s: String) { if (told.add(s)) synchronized(told) { log.appendText(s.replace("\n", "\\n") + "\n") } }
    fun start() { Tongue.of(lang).watch = { ar, out, left -> from.getOrPut(out) { ConcurrentHashMap.newKeySet() } += bare(ar); if (left > 0) tell("${if (ar.any { it in '\u2066'..'\u2068' }) "?" else "="}\t$ar\t$out") } }
    fun fits(shown: String, t: String, part: Boolean): Boolean { val x = bare(t); val ok = { s: String -> if (part) x in s else s == x }; return ok(bare(shown)) || from[shown]?.any(ok) == true }
    fun look(nodes: List<SemanticsNode>) { if (lang.isNotEmpty()) nodes.forEach { n -> (n.texts() + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).filter { arabic(it) && !from.containsKey(it) }.forEach { tell("!\t$it") } } }
}
private fun SemanticsNode.texts() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)

// بدائل أدوات Compose بالأسماء نفسها
fun hasText(t: String, substring: Boolean = false): SemanticsMatcher = if (Said.lang.isEmpty()) androidx.compose.ui.test.hasText(t, substring) else SemanticsMatcher("نص «$t»") { n -> n.texts().any { Said.fits(it, t, substring) } }
fun hasContentDescription(t: String, substring: Boolean = false): SemanticsMatcher = if (Said.lang.isEmpty()) androidx.compose.ui.test.hasContentDescription(t, substring) else SemanticsMatcher("وصف «$t»") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { Said.fits(it, t, substring) } }
fun SemanticsNodeInteractionsProvider.onNodeWithText(t: String, substring: Boolean = false) = onNode(hasText(t, substring))
fun SemanticsNodeInteractionsProvider.onAllNodesWithText(t: String, substring: Boolean = false) = onAllNodes(hasText(t, substring))
fun SemanticsNodeInteractionsProvider.onNodeWithContentDescription(t: String, substring: Boolean = false) = onNode(hasContentDescription(t, substring))
fun SemanticsNodeInteractionsProvider.onAllNodesWithContentDescription(t: String, substring: Boolean = false) = onAllNodes(hasContentDescription(t, substring))
