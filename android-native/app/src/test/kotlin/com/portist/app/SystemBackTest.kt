package com.portist.app

import android.window.OnBackInvokedCallback
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** أندرويد الحديث لا يرسل زر الرجوع إلى الصفحة: يستدعي آخر مستمع سجّلته النافذة، ومستمعه الافتراضي يغلق التطبيق فوراً */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SystemBackTest : Flow() {
    // أندرويد 16 وما بعده يفرض هذه الطريقة على تطبيق يستهدفه
    @get:Rule(order = -2) val modern = object : ExternalResource() { val old = HashMap<String, Boolean>()
        private fun flag(n: String) = Class.forName("android.window.WindowOnBackInvokedDispatcher").getDeclaredField(n).apply { isAccessible = true }
        override fun before() { for (n in listOf("ENABLE_PREDICTIVE_BACK", "ALWAYS_ENFORCE_PREDICTIVE_BACK")) flag(n).run { old[n] = getBoolean(null); setBoolean(null, true) } }
        override fun after() { old.forEach { (n, v) -> flag(n).setBoolean(null, v) } }
    }

    private fun listener(): OnBackInvokedCallback? {
        val g = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null); val roots = g.javaClass.getDeclaredField("mRoots").apply { isAccessible = true }.get(g) as List<*>
        val d = roots.last()!!.let { it.javaClass.getMethod("getOnBackInvokedDispatcher").invoke(it) }; return d.javaClass.getMethod("getTopCallback").invoke(d) as OnBackInvokedCallback?
    }
    /** إيماءة الرجوع كما تصل من النظام إلى النافذة العليا */
    private fun gesture() { r.runOnUiThread { val l = listener(); assertNotNull("لا مستمع لإيماءة الرجوع", l); l!!.onBackInvoked() }; r.waitForIdle() }
    private fun noQuestion() = r.onAllNodesWithText("إغلاق التطبيق؟").assertCountEquals(0)

    @Test fun gestureAsksFirst() {
        see("ادخل بحسابك"); gesture(); see("لم تسجّل دخولك بعد"); gesture(); noQuestion(); assertFalse(r.activity.isFinishing)
        login(); icon("إنشاء جديد"); see("استلام حمولة"); gesture(); r.waitUntil(15_000) { r.onAllNodesWithText("استلام حمولة").fetchSemanticsNodes().isEmpty() }; noQuestion()
        tap("الشحنات"); see("SH-0002"); gesture(); see("مسار الشحنات"); noQuestion()
        gesture(); see("إغلاق التطبيق؟"); assertFalse(r.activity.isFinishing); gesture(); noQuestion(); assertFalse(r.activity.isFinishing)
        gesture(); yes("إغلاق"); r.waitUntil(15_000) { r.activity.isFinishing }
    }
}
