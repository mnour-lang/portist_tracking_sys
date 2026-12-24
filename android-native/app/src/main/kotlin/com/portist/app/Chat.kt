package com.portist.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.portist.core.*

/* محادثة واتساب مع رقم محفوظ مباشرة، دون البحث عن صاحبه في قائمة المحادثات */

/** فقاعة فيها سماعة: لا تلتبس بأيقونة تعليقات السجل، وهي في الصفحة نفسها */
val PhoneChat: ImageVector by lazy { val ink = SolidColor(Color.Black); fun line(d: String) = PathParser().parsePathString(d).toNodes()
    ImageVector.Builder("PhoneChat", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(line("M12,2C6.48,2 2,6.48 2,12c0,1.77 0.46,3.43 1.27,4.87L2,22l5.26,-1.22C8.66,21.56 10.28,22 12,22c5.52,0 10,-4.48 10,-10S17.52,2 12,2zM12,20.1c-1.5,0 -2.91,-0.41 -4.12,-1.13l-0.34,-0.2 -2.86,0.66 0.69,-2.76 -0.23,-0.37C4.37,15.05 3.9,13.58 3.9,12c0,-4.47 3.63,-8.1 8.1,-8.1s8.1,3.63 8.1,8.1 -3.63,8.1 -8.1,8.1z"), PathFillType.EvenOdd, fill = ink)
        group(scaleX = .46f, scaleY = .46f, translationX = 6.5f, translationY = 6.5f) { addPath(line("M20.01,15.38c-1.23,0 -2.42,-0.2 -3.53,-0.56 -0.35,-0.12 -0.74,-0.03 -1.01,0.24l-1.57,1.97c-2.83,-1.35 -5.48,-3.9 -6.89,-6.83l1.95,-1.66c0.27,-0.28 0.35,-0.67 0.24,-1.02 -0.37,-1.11 -0.56,-2.3 -0.56,-3.53 0,-0.54 -0.45,-0.99 -0.99,-0.99L4.19,3C3.65,3 3,3.24 3,3.99 3,13.28 10.73,21 20.01,21c0.71,0 0.99,-0.63 0.99,-1.18v-3.45c0,-0.54 -0.45,-0.99 -0.99,-0.99z"), fill = ink) }
    }.build() }

/** name: صاحب الرقم، cid: سجله في الدليل إن كان الرقم منه */
class Talk(val name: String, val phone: String, val text: String, val cid: String = "")
/** للعميل صاحب الحمولة: رقمه في الدليل، وإلا فالرقم المكتوب في الحمولة نفسها */
fun talkTo(d: Data, name: String, own: String, text: String): Talk? { val c = d.customers.find(name); val p = c?.str("phone").orEmpty()
    return if (p.any(Char::isDigit)) Talk(name, p, text, c!!.str("id")) else if (own.any(Char::isDigit)) Talk(name, own, text) else null }

private fun chat(ctx: Context, full: String, text: String, pkg: String) = try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$full?text=${Uri.encode(text)}")).setPackage(pkg)); true } catch (_: ActivityNotFoundException) { false }

/** يفتح المحادثة. رقم بلا رمز دولة: يُسأل عنه مرة واحدة ثم يُحفظ كاملاً */
@Composable fun ToChat(model: AppModel, d: Data, u: User, x: Talk, done: () -> Unit) {
    val ctx = LocalContext.current; val apps = remember { chatApps(ctx) }; var full by remember(x) { mutableStateOf(fullPhone(x.phone)) }; var ready by remember(x) { mutableStateOf(full != null) }
    // رقم أكمله صاحب هذا الجوال من قبل ولم يُحفظ في سجل العميل
    if (!ready) LaunchedEffect(x) { full = model.kept("phones").str(localPhone(x.phone)).ifEmpty { null }; ready = true }
    if (apps.isEmpty()) { LaunchedEffect(x) { model.say("واتساب غير مثبّت على هذا الجهاز"); done() }; return }
    if (!ready) return
    val n = full; fun go(pkg: String) { if (!chat(ctx, n!!, tr(x.text), pkg)) model.say("تعذر فتح واتساب"); done() }
    if (n == null) DialAsk(model, d, u, x, done) { full = it }
    else if (apps.size == 1) LaunchedEffect(x, n) { go(apps[0].first) }
    else AppPick(apps, done, ::go)
}

@Composable private fun DialAsk(model: AppModel, d: Data, u: User, x: Talk, close: () -> Unit, use: (String) -> Unit) {
    val busy = remember { mutableStateOf(false) }; var code by rememberSaveable { mutableStateOf(guessDial(x.phone, usualDial(d.customers.all.values.map { it.str("phone") }))) }; var other by rememberSaveable { mutableStateOf("") }; var local by rememberSaveable { mutableStateOf(localPhone(x.phone)) }
    val c = if (code == "") other.filter(Char::isDigit).trimStart('0') else code; val full = joinPhone(c, latinDigits(local)); val shared = x.cid.isNotEmpty() && u.can("cust")
    Sheet("رقم واتساب ${own(x.name)}", close, "حفظ وفتح المحادثة", c.length in 1..4 && full.length in 8..15 && !busy.value, { model.act(busy) {
        // الرقم الكامل ينفع كل من يراسل العميل: يُكتب في سجله إن أمكن، وإلا فعلى هذا الجوال وحده
        val saved = shared && try { model.api.setPhone(x.cid, x.phone, "+$full"); true } catch (_: NetworkException) { false }
        if (saved) model.refresh() else model.keep("phones", model.kept("phones").with(localPhone(x.phone) to full)); use(full)
    } }) {
        Muted("الرقم المحفوظ ${ltr(x.phone)} بلا رمز الدولة، وواتساب يطلبه. تختاره مرة واحدة فقط.")
        Pick("الدولة", code, DIALS.map { it.code to "${tr(it.name)} ${ltr("+${it.code}")}" } + ("" to "رمز آخر"), { code = it }, Modifier.fillMaxWidth())
        if (code == "") Field("رمز الدولة", other, { other = it }, phone = true)
        Field("الرقم", local, { local = it }, phone = true)
        Panel(pad = 14) { Muted("يفتح المحادثة مع"); Text(ltr("+$full"), style = MaterialTheme.typography.titleMedium) }
        Muted(if (shared) "يُحفظ الرقم كاملاً في سجل العميل" else "يُحفظ على هذا الجوال فقط")
    }
}
