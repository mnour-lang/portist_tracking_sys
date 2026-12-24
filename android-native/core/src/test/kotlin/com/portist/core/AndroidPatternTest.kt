package com.portist.core

import java.io.File
import kotlin.test.*

/** محرك الأنماط في أندرويد يرفض } غير المهرّبة فيتوقف التطبيق عند فتحه، ومحرك الحاسوب يقبلها فلا تكشفها الاختبارات الأخرى: نفحص الشيفرة نفسها */
class AndroidPatternTest {
    private val call = Regex("Regex\\(\\s*(?:\"\"\"(.*?)\"\"\"|\"((?:\\\\.|[^\"\\\\])*)\")", RegexOption.DOT_MATCHES_ALL)
    /** ما يبقى بعد حذف المتغيرات والفئات والأحرف المهرّبة وعدد التكرار يجب ألا يحوي قوساً */
    private fun loose(p: String) = p.replace(Regex("\\$\\{[^}]*\\}"), "").replace(Regex("\\\\[pP]\\{[^}]*\\}"), "").replace(Regex("\\\\."), "").replace(Regex("\\{\\d+(,\\d*)?\\}"), "").any { it == '{' || it == '}' }

    @Test fun `braces are escaped`() {
        assertTrue(loose("\\{#?}")); assertTrue(loose("\\{(\\d)}")); assertFalse(loose("\\{#?\\}")); assertFalse(loose("^\\d{1,3}(,\\d{3})+[\\p{L}]{2,}$"))
        val all = listOf("src/main/kotlin", "../app/src/main/kotlin").flatMap { File(it).walk().filter { f -> f.extension == "kt" } }.flatMap { f -> call.findAll(f.readText()).map { m -> f.name to m.groupValues[1].ifEmpty { m.groupValues[2].replace("\\\\", "\\") } } }
        assertTrue(all.size > 20, "وُجد ${all.size}"); assertEquals(emptyList(), all.filter { loose(it.second) })
    }
}
