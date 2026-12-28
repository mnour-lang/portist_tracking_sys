package com.portist.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.portist.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** سطر «التنبيهات» في «المزيد» وفي حساب العميل */
fun alertsNote(c: Context) = if (Push.on(c)) "تصل إلى هذا الجوال فوراً" else "تصل إلى هذا الجوال خلال 15 دقيقة تقريباً"

/** أين وصلت التجربة: لم تبدأ، أو أُرسلت، أو وصلت، أو طال انتظارها */
private enum class Trial { NONE, SENT, CAME, LATE }

/** هل تصل التنبيهات إلى هذا الجوال لحظة صدورها، وما المانع إن لم تصل، وتجربة تمر بالطريق كله من الخادم إلى الجوال */
@Composable fun AlertsDrawer(model: AppModel, close: () -> Unit) {
    val ctx = LocalContext.current; var n by remember { mutableIntStateOf(0) }; var x by remember { mutableStateOf<Alerts?>(null) }
    var tries by remember { mutableIntStateOf(0) }; var trial by remember { mutableStateOf(Trial.NONE) }; var error by remember { mutableStateOf("") }
    // من عاد من إعدادات الجوال يرى أثر ما غيّره
    LifecycleResumeEffect(Unit) { n++; onPauseOrDispose { } }
    LaunchedEffect(n) { if (n > 0) { x = null; trial = Trial.NONE; error = ""; x = model.alerts() } }
    LaunchedEffect(tries) { if (tries > 0) { val from = System.currentTimeMillis(); error = ""; trial = Trial.SENT
        try { model.tryAlert(); trial = if (withTimeoutOrNull(WAIT) { Push.tested.first { it >= from } } != null) Trial.CAME else Trial.LATE } catch (e: ApiException) { trial = Trial.NONE; error = e.message.orEmpty() }
    } }
    Drawer("التنبيهات على هذا الجوال", close) {
        val a = x; if (a == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Muted("يسأل التطبيق الخادم وخدمات Google على هذا الجوال"); return@Drawer }
        val wide = Modifier.fillMaxWidth().heightIn(min = 48.dp); val shape = MaterialTheme.shapes.medium
        when {
            a.muted -> Notice("الإشعارات موقوفة في إعدادات الجوال", listOf("لا تظهر تنبيهات التطبيق حتى تسمح بها."), bad = true)
            a.held -> Notice("الجوال يمنع التطبيق من العمل في الخلفية", listOf("لا تصلك التنبيهات والتطبيق مغلق. ارفع المنع من إعدادات البطارية في صفحة التطبيق."), bad = true)
            // نتيجة التجربة تحل محل الحكم العام: لا يُقال «فورية» فوق تجربة فشلت
            a.bell == Bell.ON -> when {
                error.isNotEmpty() -> Notice("تعذر إرسال التنبيه التجريبي", listOf(error), bad = true)
                trial == Trial.CAME -> Notice("وصل التنبيه التجريبي", listOf("تنبيهات الشركة تصل إلى هذا الجوال بالطريق نفسه، لحظة صدورها."), good = true)
                trial == Trial.LATE -> Notice("لم يصل التنبيه التجريبي بعد", listOf("قد يؤخره توفير البطارية. اسمح للتطبيق بالعمل في الخلفية من إعدادات البطارية في الجوال، ثم أعد التجربة."))
                else -> Notice("التنبيهات فورية", listOf("يصلك التنبيه لحظة صدوره، ولو كان التطبيق مغلقاً."), good = true)
            }
            else -> Notice("التنبيهات تصل خلال 15 دقيقة تقريباً", listOf(when (a.bell) {
                Bell.NO_KEY -> a.why.ifEmpty { "التنبيهات الفورية غير مفعّلة على الخادم بعد." }
                Bell.NO_GOOGLE -> "التنبيهات الفورية تحتاج خدمات Google Play، وهي غير متاحة على هذا الجوال أو تحتاج تحديثاً."
                Bell.REFUSED -> "لم تسجّل خدمات Google هذا الجوال. تحقق من الإنترنت ومن تحديث «خدمات Google Play»، ثم أعد المحاولة."
                else -> "لا يوجد اتصال بالخادم الآن. أعد المحاولة عند توفر الشبكة."
            }))
        }
        if (a.bell == Bell.REFUSED) Muted(ltr(a.why))
        if (a.muted || a.held) { Button({ settings(ctx, a.muted) }, wide, shape = shape) { Text("فتح الإعدادات") }; return@Drawer }
        if (a.bell != Bell.ON) Button({ n++ }, wide, shape = shape) { Text("إعادة المحاولة") }
        else Button({ tries++ }, wide, enabled = trial != Trial.SENT, shape = shape) { Text(if (trial == Trial.SENT) "بانتظار وصول التنبيه…" else "إرسال تنبيه تجريبي") }
        OutlinedButton({ settings(ctx, true) }, wide, shape = shape) { Text("إعدادات الإشعارات في الجوال") }
    }
}
private const val WAIT = 30_000L
/** إشعارات التطبيق في إعدادات الجوال، أو صفحته كلها حيث البطارية */
private fun settings(c: Context, alerts: Boolean) { try { c.startActivity(if (alerts) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))) } catch (_: android.content.ActivityNotFoundException) {} }
