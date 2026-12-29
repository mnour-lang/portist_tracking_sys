package com.portist.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portist.core.Tongue
import com.portist.core.alone
import com.portist.core.fromLeft
import java.util.Locale

/** لغة الواجهة: تُحفظ على هذا الجوال وحده كما يحفظها الموقع في المتصفح، وتبقى بعد تسجيل الخروج. وهي لغة المستندات الجديدة مبدئياً */
object Ui {
    var lang by mutableStateOf("ar"); private set
    val arabic get() = lang == "ar"
    /** الأرقام لاتينية في كل اللغات كما في الموقع */
    val locale: Locale get() = Locale.forLanguageTag(if (arabic) "ar-u-nu-latn" else lang)
    private fun prefs(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
    /** حجم ملف وصل الاستلام عند الحفظ والمشاركة: بحجم الوصل نفسه، أو ورقة A4 كاملة. يُحفظ على هذا الجوال كما يحفظه الموقع في المتصفح */
    var fullSheet by mutableStateOf(false); private set
    fun load(c: Context) { fullSheet = prefs(c).getString("rpage", null) == "a4"; use(prefs(c).getString("lang", null).orEmpty()) }
    fun sheet(c: Context, full: Boolean) { prefs(c).edit().putString("rpage", if (full) "a4" else "fit").apply(); fullSheet = full }
    fun pick(c: Context, v: String) { prefs(c).edit().putString("lang", v).commit(); use(v); (c.applicationContext as? PortistApp)?.nameChannel() }
    private fun use(v: String) { lang = Tongue.ALL.firstOrNull { it.first == v }?.first ?: "ar"; Tongue.docLang = lang }
    /** نصوص أندرويد نفسه (التقويم ونوافذ النظام داخل التطبيق) تتبع لغة الواجهة لا لغة الجوال */
    fun wrap(c: Context): Context { load(c); val l = locale; return c.createConfigurationContext(Configuration().apply { fontScale = 0f; setLocale(l); setLayoutDirection(l) }) }
}

/** النص بلغة الواجهة؛ والبيانات التي لا ترجمة لها تبقى كما هي */
fun tr(s: String): String = if (Ui.arabic) s else Tongue.of(Ui.lang).tr(s)

/** المبلغ ورمز عملته قطعة واحدة لا تنكسر بين سطرين. للعرض فقط */
internal fun glue(s: String): String { if ('\u2066' !in s) return s
    val b = StringBuilder(s); var from = -1; for (i in b.indices) if (b[i] == '\u2066') from = i else if (b[i] == '\u2069' && from >= 0) { if (i - from <= 24) for (k in from until i) if (b[k] == ' ') b.setCharAt(k, '\u00A0'); from = -1 }; return b.toString()
}

/** النص كما يُعطى لأندرويد ليرسمه. alone: كلام كتبه الناس وحده، فاتجاه فقرته منه ومكانه كما هو */
internal class Shown(val text: String, val alone: Boolean = false)
internal fun show(s: String): Shown { val t = glue(tr(s)); if (Ui.arabic) return Shown(t); val a = alone(t); return if (a == null) Shown(fromLeft(t)) else Shown(a, true) }

/** حقل حر له كلمات مقترحة: تُعرض الكلمة بلغة الواجهة، وتُحفظ بالعربية فيقرؤها كل مستخدم بلغته */
fun shown(v: String, words: List<String>) = if (v in words) tr(v) else v
fun stored(v: String, words: List<String>) = if (Ui.arabic) v else words.firstOrNull { tr(it).equals(v.trim(), true) } ?: v

// بديلا Text وIcon في material3 لكل شاشات التطبيق: يترجمان ما يُعرض. ما يكتبه الناس بعضهم لبعض (المحادثة والتعليقات) يُمرَّر AnnotatedString فلا يُترجم
@Composable fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontWeight: FontWeight? = null, textAlign: TextAlign? = null, overflow: TextOverflow = TextOverflow.Clip, maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current) { val x = show(text)
    val side = if (!x.alone) textAlign else when (val a = textAlign ?: style.textAlign) { TextAlign.End -> TextAlign.Right; TextAlign.Start, TextAlign.Unspecified -> TextAlign.Left; else -> a }
    androidx.compose.material3.Text(x.text, modifier, color, fontWeight = fontWeight, textAlign = side, overflow = overflow, maxLines = maxLines, style = if (x.alone) style.copy(textDirection = TextDirection.Content) else style)
}
@Composable fun Icon(icon: ImageVector, label: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) = androidx.compose.material3.Icon(icon, label?.let(::tr), modifier, tint)

internal tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }
/** اختيار اللغة: أسماؤها بلغاتها. تُعاد الشاشة نفسها باللغة الجديدة، وتبقى الصفحة المفتوحة وما كُتب فيها */
@Composable fun LanguageChips(modifier: Modifier = Modifier) { val ctx = LocalContext.current
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Tongue.ALL.forEach { (k, n) -> Choice(k == Ui.lang, { androidx.compose.material3.Text(AnnotatedString(n)) }) { if (k != Ui.lang) { Ui.pick(ctx, k); ctx.activity()?.recreate() } } } }
}
@Composable fun LanguagePanel() = Panel { Title("لغة الواجهة والتقارير"); Muted("تُحفظ على هذا الجوال، وبها تبدأ المستندات الجديدة"); Spacer(Modifier.height(6.dp)); LanguageChips() }
