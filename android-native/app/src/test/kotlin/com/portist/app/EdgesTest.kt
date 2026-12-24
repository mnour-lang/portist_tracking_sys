package com.portist.app

import androidx.compose.ui.test.*
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** حواف الشاشة: شريط الحالة فوق، وأزرار التنقل ولوحة المفاتيح تحت، ولا يغطي أي منها زراً */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgesTest : Flow() {
    private val top = 72; private val nav = 96; private val height get() = r.activity.resources.displayMetrics.heightPixels
    private fun edges(keys: Int = 0) { r.activityRule.scenario.onActivity { a ->
        ViewCompat.dispatchApplyWindowInsets(a.window.decorView, WindowInsetsCompat.Builder().setInsets(Type.statusBars(), Insets.of(0, top, 0, 0)).setInsets(Type.navigationBars(), Insets.of(0, 0, 0, nav)).setInsets(Type.ime(), Insets.of(0, 0, 0, keys))
            .setVisible(Type.statusBars() or Type.navigationBars(), true).setVisible(Type.ime(), keys > 0).build())
    }; r.waitForIdle() }
    /** يقع العنصر بين شريط الحالة وما يغطي الأسفل */
    private fun clearOf(t: String, below: Int = nav) { val b = r.onAllNodes((hasText(t) or hasContentDescription(t)) and hasClickAction()).onFirst().fetchSemanticsNode().boundsInWindow; assertTrue("$t: $b", b.top >= top && b.bottom <= height - below) }
    @Test fun nothingUnderTheBars() {
        login(); edges(); clearOf("المزيد"); shot("240-home"); tap("المالية"); see("PST-0001"); edges(); clearOf("فاتورة جديدة"); shot("241-money")
        tap("PST-0001", true); see("تسجيل دفعة"); edges(); clearOf("تسجيل دفعة"); shot("242-invoice"); back()
        // لوحة المفاتيح: شريط الأقسام يختفي، وزر الحفظ يبقى فوقها
        tap("الشحنات"); see("SH-0002"); edges(600); r.onAllNodesWithText("المستودع").assertCountEquals(0); shot("243-ships-typing"); edges(); see("المستودع")
        icon("شحنة جديدة"); see("حفظ الشحنة"); edges(600); clearOf("حفظ الشحنة", 600); shot("244-form-typing"); edges(); clearOf("حفظ الشحنة"); shot("245-form"); back()
        tap("المزيد"); see("الدردشة"); edges(); r.onNodeWithText("تسجيل الخروج").performScrollTo(); r.waitForIdle(); clearOf("تسجيل الخروج"); shot("246-more-end")
        icon("الدردشة"); tap("عام", true); await(hasContentDescription("إرسال")); edges(600); clearOf("إرسال", 600); shot("247-chat-typing")
    }
}
