package com.portist.app

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import com.portist.core.NetState
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@OptIn(ExperimentalTestApi::class)
abstract class NetFlow : RecordsFlow() {
    protected val net get() = r.activity.getSystemService(ConnectivityManager::class.java)
    /** حال الشبكة كما يراها الهاتف */
    protected fun phone(vararg can: Int, by: Int = NetworkCapabilities.TRANSPORT_WIFI) = ShadowNetworkCapabilities.newInstance().also { c -> shadowOf(c).run { clearCapabilities(); addTransportType(by); can.forEach { addCapability(it) } }; shadowOf(net).setNetworkCapabilities(net.activeNetwork, c) }
    protected fun fine() = phone(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    protected fun report() = sent().getStringExtra(android.content.Intent.EXTRA_TEXT)!!
    protected fun again() { tap("إعادة الفحص"); r.waitForIdle() }
    /** سحب النافذة إلى الأسفل. والرسالة السفلية تُخفى بالفعل نفسه، فتُستثنى */
    protected fun shut() { r.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss) and SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)).performSemanticsAction(SemanticsActions.Dismiss); r.waitUntil(15_000) { r.onAllNodesWithText("إعادة الفحص").fetchSemanticsNodes().isEmpty() } }
    /** يحاول الدخول والطريق إلى الخادم مقطوع */
    protected fun tryLogin(who: String) { fine(); Wire.shut(); r.onNodeWithText("اسم الدخول").performTextInput(who); r.onNodeWithText("كلمة السر").performTextInput("test1234"); r.onNodeWithText("دخول").performClick(); see("فحص الاتصال") }
    @After fun mend() { Wire.mend(); Elsewhere.up = true }
}

/** واي فاي فيه إنترنت ولا يصل إلى الخادم: يقول التطبيق ما المانع، وتُرسل النتيجة إلى من يتابع النظام */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class CheckTest : NetFlow() {
    @Test fun wifiThatDoesNotReachTheServer() {
        // قبل الدخول: لا يظهر الزر إلا بعد أن يتعذر الوصول
        see("اسم الدخول"); absent("فحص الاتصال"); tryLogin("demo"); see("لا يوجد اتصال بالخادم"); shot("200-login-offline"); tap("فحص الاتصال"); see("هذه الشبكة لا تصل إلى خادم النظام"); see("واي فاي"); see("مزوّد الإنترنت"); shot("201-check-blocked")
        tap("مشاركة النتيجة"); report().let { t -> assertTrue(t, t.startsWith("Portist 1.0.") && "\nnetwork: wifi, fine\n" in t && "\nserver: localhost\nrequest: failed after " in t && "\nother site: OK\n" in t && "\n127.0.0.1: connect ConnectException" in t); assertFalse(t, "demo" in t || "test1234" in t || "tok" in t) }
        // عاد الطريق والنافذة مفتوحة
        Wire.mend(); again(); see("الاتصال بالخادم يعمل"); shot("202-check-ok"); shut(); absent("فحص الاتصال"); r.onNodeWithText("دخول").performClick(); see("مسار الشحنات")

        // بعد الدخول: الزر بجانب «دون اتصال»، ونجاح الفحص يحدّث الصفحة فوراً والنافذة ما زالت مفتوحة
        Wire.shut(); r.runOnUiThread { androidx.lifecycle.ViewModelProvider(r.activity)[AppModel::class.java].refreshNow() }; see("دون اتصال"); clear(); shot("203-offline-note"); tap("فحص الاتصال"); see("هذه الشبكة لا تصل إلى خادم النظام")
        Wire.mend(); again(); see("الاتصال بالخادم يعمل"); r.waitUntil(15_000) { r.onAllNodesWithText("دون اتصال").fetchSemanticsNodes().isEmpty() }; see("إعادة الفحص"); shut()
        // والفحص متاح دائماً من «المزيد»
        tap("المزيد"); find("فحص الاتصال"); see("الخادم يردّ من هذه الشبكة."); shot("204-check-more")
    }
}

/** ما يعرفه الهاتف عن شبكته، والعميل في بوابته */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = WireApp::class)
class PhoneNetworkTest : NetFlow() {
    @Test fun whatThePhoneSaysAboutTheNetwork() {
        see("اسم الدخول"); fine(); assertEquals(NetState.FINE to "واي فاي", network(r.activity).let { it.state to it.name })
        phone(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL); assertEquals(NetState.PORTAL, network(r.activity).state)
        phone(NetworkCapabilities.NET_CAPABILITY_INTERNET, by = NetworkCapabilities.TRANSPORT_CELLULAR); assertEquals(NetState.DEAD to "بيانات الهاتف", network(r.activity).let { it.state to it.name })
        val on = net.activeNetworkInfo; shadowOf(net).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.BLOCKED, ConnectivityManager.TYPE_WIFI, 0, true, NetworkInfo.State.DISCONNECTED)); assertEquals(NetState.BLOCKED, network(r.activity).state)
        shadowOf(net).setActiveNetworkInfo(null); network(r.activity).let { assertEquals(NetState.NONE to "لا شبكة", it.state to it.name); assertTrue(it.about.toString(), "network: none, none" in it.about) }; shadowOf(net).setActiveNetworkInfo(on)
        // لا إنترنت لأي موقع، ثم العميل في بوابته
        Elsewhere.up = false; tryLogin("rayan"); tap("فحص الاتصال"); see("التطبيق لا يصل إلى أي موقع من هذه الشبكة"); shot("205-check-phone")
        Wire.mend(); Elsewhere.up = true; again(); see("الاتصال بالخادم يعمل"); shut(); r.onNodeWithText("دخول").performClick(); see("شحناتي"); tap("حسابي"); tap("فحص الاتصال"); see("الخادم يردّ من هذه الشبكة."); shot("206-check-customer")
    }
}
