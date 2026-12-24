package com.portist.app

import androidx.compose.ui.test.*
import androidx.compose.ui.unit.LayoutDirection.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** تبديل اللغة من داخل التطبيق: النصوص والاتجاه ونصوص أندرويد نفسه ولغة المستند الجديد. وتبقى اللغة بعد الخروج */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LanguageTest : RecordsFlow() {
    private fun side(t: String, want: androidx.compose.ui.unit.LayoutDirection) { see(t); assertEquals(want, r.onAllNodesWithText(t)[0].fetchSemanticsNode().layoutInfo.layoutDirection); assertEquals(if (want == Rtl) 1 else 0, r.activity.resources.configuration.layoutDirection) }
    private fun system() = r.activity.getString(androidx.compose.material3.R.string.m3c_bottom_sheet_drag_handle_description)
    @Test fun switchAndStay() {
        org.junit.Assume.assumeTrue(Said.lang.isEmpty())
        side("اسم الدخول", Rtl); val ar = system(); r.onNodeWithText("اسم الدخول").performTextInput("demo"); tap("English"); side("Username", Ltr); val en = system(); assertNotEquals(ar, en)
        // ما كُتب قبل تبديل اللغة يبقى
        see("demo"); shot("210-login-en"); r.onNodeWithText("Password").performTextInput("test1234"); r.onNodeWithText("Sign in").performClick(); see("Shipments pipeline"); shot("211-home-en")
        tap("More"); find("Settings"); see("Interface and report language"); tap("Türkçe"); side("Arayüz ve rapor dili", Ltr); assertFalse(system() in setOf(ar, en)); shot("212-settings-tr"); back()
        // المستند الجديد يبدأ بلغة الواجهة، والمحفوظ يبقى بلغته
        tap("Mali bilgiler"); icon("Yeni fatura"); see("Yazdırma için ek ayrıntılar"); find("Yazdırma için ek ayrıntılar"); see("Yazdırma dili"); r.onNode(hasText("Yazdırma dili") and hasClickAction()).performScrollTo().assert(hasText("Türkçe")); shot("213-invoice-tr"); back()
        tap("Daha fazla"); find("Çıkış yap"); yes("Çıkış yap"); see("Kullanıcı adı"); shot("214-login-tr"); tap("العربية"); side("اسم الدخول", Rtl); assertEquals(ar, system())
    }
}
