package com.portist.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.portist.core.*
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/** الشبكة التي يستخدمها الهاتف الآن. about: سطور لمن يتابع النظام، ليس فيها اسم الشبكة ولا عنوان الهاتف */
class Net(val state: NetState, val name: String, val about: List<String>)

@Suppress("DEPRECATION")   // activeNetworkInfo وحده يقول إن الهاتف يمنع هذا التطبيق من الشبكة
fun network(ctx: Context): Net {
    val m = ctx.getSystemService(ConnectivityManager::class.java); val n = m.activeNetwork; val c = n?.let(m::getNetworkCapabilities); val l = n?.let(m::getLinkProperties)
    val kinds = listOf("wifi" to NetworkCapabilities.TRANSPORT_WIFI, "mobile" to NetworkCapabilities.TRANSPORT_CELLULAR, "cable" to NetworkCapabilities.TRANSPORT_ETHERNET, "vpn" to NetworkCapabilities.TRANSPORT_VPN).filter { c?.hasTransport(it.second) == true }.map { it.first }
    val state = when {
        m.activeNetworkInfo?.detailedState == NetworkInfo.DetailedState.BLOCKED -> NetState.BLOCKED
        c == null -> NetState.NONE
        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> NetState.PORTAL
        c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> NetState.FINE
        else -> NetState.DEAD
    }
    val hidden = if (Build.VERSION.SDK_INT < 28 || l == null) "" else ", private dns: ${if (l.isPrivateDnsActive) l.privateDnsServerName ?: "auto" else "off"}"
    return Net(state, if ("wifi" in kinds) "واي فاي" else if ("mobile" in kinds) "بيانات الهاتف" else if (c == null) "لا شبكة" else "شبكة أخرى", listOf(
        "Portist ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}", OffsetDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString(),
        "network: ${kinds.joinToString("+").ifEmpty { "none" }}, ${state.name.lowercase()}", "dns servers: ${l?.dnsServers.orEmpty().joinToString(", ") { it.hostAddress.orEmpty() }.ifEmpty { "none" }}$hidden",
        "proxy: ${if (l?.httpProxy != null) "yes" else "no"}, ipv6: ${if (l?.linkAddresses.orEmpty().any { it.address is java.net.Inet6Address && !it.address.isLinkLocalAddress }) "yes" else "no"}"))
}

/** هل يصل التطبيق إلى الخادم من هذه الشبكة، وما المانع إن لم يصل. نتيجته تُرسل إلى من يتابع النظام */
@Composable fun CheckDrawer(model: AppModel, close: () -> Unit) {
    val ctx = LocalContext.current; var n by remember { mutableIntStateOf(0) }; var x by remember { mutableStateOf<Pair<Net, Checkup>?>(null) }
    LaunchedEffect(n) { x = null; x = model.checkup() }
    Drawer("فحص الاتصال", close) {
        val r = x; if (r == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Muted("يسأل التطبيق الخادم من هذه الشبكة. قد يستغرق ذلك نصف دقيقة"); return@Drawer }
        val (net, c) = r; val (title, hint) = c.verdict(net.state); Notice(title, listOf(hint), good = c.ok); Line("الشبكة", net.name)
        val share = { if (!send(ctx, emptyList(), "", c.report(net.about), "")) model.say("تعذر فتح تطبيق للمشاركة") }; val wide = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        if (c.ok) OutlinedButton(share, wide, shape = MaterialTheme.shapes.medium) { Text("مشاركة النتيجة") } else Button(share, wide, shape = MaterialTheme.shapes.medium) { Text("مشاركة النتيجة") }
        OutlinedButton({ n++ }, wide, shape = MaterialTheme.shapes.medium) { Text("إعادة الفحص") }
    }
}
