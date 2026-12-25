package com.portist.app

import android.Manifest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.portist.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** صور البضاعة دفعة واحدة، وتصفّحها بالسحب */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CameraTest : FasterFlow() {
    private fun shoot(n: Int) = repeat(n) { icon("التقاط صورة") }
    @Test fun manyPhotosInOneGo() {
        login(); tap("الشحنات"); open("SH-0003"); clear(); r.onAllNodesWithText("الصور").onFirst().performScrollTo().performClick(); see("لا صور لهذه الحمولة"); tap("التقاط صور"); see("التقط كل الصور ثم اضغط «تم»"); shot("290-camera"); back(); see("لا صور لهذه الحمولة")
        tap("التقاط صور"); shoot(4); see("تم (4)"); await(hasContentDescription("الصورة 4")); Thread.sleep(500); shot("291-four"); icon("الصورة 2"); see("حذف الصورة؟"); yes("حذف"); see("تم (3)")
        // إغلاقها قبل «تم» يُسأل عنه كأي نموذج
        back(); see("3 صور لم تُحفظ بعد"); shot("292-leave-camera"); yes("متابعة التصوير"); FakeLens.broken = true; shoot(1); see("تعذر التقاط الصورة"); FakeLens.broken = false; shoot(1); tap("تم (4)"); absent("لا صور لهذه الحمولة")
        try { r.waitUntil(40_000) { r.onAllNodesWithContentDescription("صورة من سامر").fetchSemanticsNodes().size == 4 } } catch (e: androidx.compose.ui.test.ComposeTimeoutException) { shot("fail-camera"); throw AssertionError("وصل إلى الخادم ${ask { photos("SH-0003") }.size} من 4، وبقي في القائمة ${app.outbox.ready().size}", e) }
        assertEquals(4, ask { photos("SH-0003") }.size); Thread.sleep(500); shot("293-saved"); assertEquals(1280 to 960, ask { photo(photos("SH-0003")[0].id, false) }.let { val b = android.util.Base64.decode(it, 0); android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size) }.let { it.width to it.height })
        r.onAllNodesWithContentDescription("صورة من سامر").onFirst().performClick(); see("1 من 4"); Thread.sleep(500); shot("294-album"); val page = r.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy) and hasAnyDescendant(hasContentDescription("الصورة 1 من 4")))
        page.performTouchInput { if (Said.lang.isEmpty()) swipeRight() else swipeLeft() }; see("2 من 4"); await(hasContentDescription("الصورة 2 من 4")); shot("295-next"); val first = ask { photos("SH-0003") }.map { it.id }.toSet(); icon("حذف الصورة"); see("تُحذف نهائياً من الخادم"); yes("حذف"); see("حُذفت الصورة"); r.waitUntil(25_000) { r.onAllNodesWithContentDescription("صورة من سامر").fetchSemanticsNodes().size == 3 }; assertEquals(3, (first intersect ask { photos("SH-0003") }.map { it.id }.toSet()).size)
        // تجاهل ما التُقط لا يرسل شيئاً
        gone("حُذفت الصورة"); r.onAllNodesWithContentDescription("صورة من سامر").onFirst().performClick(); see("1 من 3"); back(); see("التقاط صور"); absent("1 من 3"); tap("التقاط صور"); shoot(2); back(); see("صورتان لم تُحفظا بعد"); yes("تجاهل الصور"); see("التقاط صور"); assertEquals(3, ask { photos("SH-0003") }.size)
        // صورة أُضيفت وأُرسلت بين رسمتين، فلم يتغير عدد المنتظر: تظهر دون فتح الصفحة من جديد
        val x = ask { photos("SH-0003") }[0]; val pic = ask { photo(x.id, false) to photo(x.id, true) }; val op = FieldOp.photo(app.sessions.current!!.user!!, "SH-0003", x.cid, "معرض السلام")
        runBlocking { val sent = async(start = CoroutineStart.UNDISPATCHED) { app.outbox.sent.first { it.id == op.id } }; app.outbox.add(op, pic); withTimeout(20_000) { sent.await() } }
        r.waitUntil(25_000) { r.onAllNodesWithContentDescription("صورة من سامر").fetchSemanticsNodes().size == 4 }
        // حذف زميل صورتين أثناء الرفع: لا يبقى مكان ينتظر ما لن يأتي
        ask { photos("SH-0003").take(2).forEach { deletePhoto(it.id) } }; tap("التقاط صور"); shoot(1); tap("تم (1)"); r.waitUntil(25_000) { r.onAllNodesWithContentDescription("صورة من سامر").fetchSemanticsNodes().size == 3 }
        r.waitUntil(10_000) { r.onAllNodesWithContentDescription("جارٍ التجهيز…").fetchSemanticsNodes().isEmpty() }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CameraAskTest : FasterFlow() {
    @Test fun permissionAndCode() {
        val a = shadowOf(r.activity.application); a.grantPermissions(Manifest.permission.POST_NOTIFICATIONS); a.denyPermissions(Manifest.permission.CAMERA); login(); tap("المزيد"); find("التحقق من فاتورة مطبوعة"); see("صوّر رمز QR"); tap("تصوير الرمز"); r.waitForIdle()
        var x = shadowOf(r.activity).nextStartedActivityForResult; while (x != null && x.intent.getStringArrayExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES")?.contains(Manifest.permission.CAMERA) != true) x = shadowOf(r.activity).nextStartedActivityForResult
        assertNotNull("لم يُطلب إذن الكاميرا. الظاهر: ${r.onAllNodes(SemanticsMatcher("الكل") { true }).fetchSemanticsNodes().flatMap { it.texts() }}", x); r.runOnUiThread { r.activity.onRequestPermissionsResult(x!!.requestCode, arrayOf(Manifest.permission.CAMERA), intArrayOf(-1)) }; see("الكاميرا غير مسموحة للتطبيق"); shot("296-denied"); yes("فتح الإعدادات"); assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, sent().action)
        a.grantPermissions(Manifest.permission.CAMERA); val d = ask { invoice("PST-0001") }; FakeLens.next = PaperDraw(r.activity, invoicePaper(d, 0.0, Lang("ar")), Look("")).bitmap(0, 2400); tap("تصوير الرمز"); see("اجعل الرمز واضحاً"); shot("297-code"); icon("التقاط صورة"); see("الفاتورة مطابقة"); shot("298-same")
    }
}
