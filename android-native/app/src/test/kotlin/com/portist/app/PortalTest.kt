package com.portist.app

import androidx.compose.ui.test.*
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.portist.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** حساب العميل: يرى ما يخصه وحده، ولا تظهر له شاشات الموظفين */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortalTest : RecordsFlow() {
    @Test fun customerSeesOnlyTheirs() {
        login("rayan", "شحنات جارية"); see("SH-0001"); see("في المستودع بانتظار التحميل"); see("RY-01-001"); see("المستحق عليك"); absent("SH-0002"); absent("المستودع 1"); r.onAllNodesWithText("المالية").assertCountEquals(0); shot("180-my-shipments")
        scrollTo("استلمتها"); scrollTo("SH-0004"); shot("181-my-received"); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(0); open("SH-0001"); see("بضاعتك"); see("أقمشة ومفروشات"); see("40 طرداً"); see("أجرة الشحن"); absent("شركة البيان"); shot("182-my-shipment")
        find("صور البضاعة"); see("لا صور بعد"); absent("التقاط صور"); back(); back()
        tap("الفواتير"); see("المتبقي عليك"); see("1,850.00"); see("PST-0004"); absent("PST-0002"); shot("183-my-bills"); open("PST-0001"); see("البنود"); see("أجور شحن بحري"); see("الاستحقاق"); shot("184-my-invoice"); back()
        tap("حسابي"); see("أبو خالد"); see("مؤسسة الريان للتجارة"); shot("185-my-account"); tap("تغيير كلمة السر", true); type("كلمة السر الحالية", "wrong99"); type("كلمة السر الجديدة", "newpass1"); type("تكرار الجديدة", "newpass1"); yes("تغيير"); see("الحالية غير صحيحة"); type("كلمة السر الحالية", "test1234"); yes("تغيير"); see("تغيّرت كلمة السر"); see("أبو خالد")
        // الإشعار: أول فحص بعد فتح التطبيق لا يُشعر، ثم يصل إشعار عند تغيّر المرحلة من الموقع
        val app = r.activity.application as PortistApp; val nm = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)); fun check() = runBlocking { TestListenableWorkerBuilder<InboxWorker>(app).build().doWork() }
        MainActivity.visible = false; assertEquals(ListenableWorker.Result.success(), check()); assertEquals(0, nm.size())
        val mine = app.sessions.current!!; val boss = runBlocking { app.portist.login("demo", "test1234") }; app.sessions.save(boss); runBlocking { val sh = app.portist.moveStage(app.portist.shipments().getValue("SH-0001"), Stage.ARRIVED, today()); app.portist.saveCargo(sh, cargoOf(sh).first { it.str("cust") == "مؤسسة الريان للتجارة" }.with("inv" to "PST-0001، PST-0004")); app.portist.issueNote("PST-0001", true, 350.0, "تلف جزئي", today()) }; app.sessions.save(mine)
        check(); assertEquals(1, nm.size()); assertTrue(nm.allNotifications[0].extras.getString("android.text")!!.let { "SH-0001" in it && tr("وصلت") in it }); nm.setNotificationsEnabled(true); check(); assertEquals(1, nm.size())
        // كلمة السر الجديدة تعمل بعد الخروج
        tap("تسجيل الخروج", true); yes("خروج"); see("اسم الدخول"); r.onNodeWithText("اسم الدخول").performTextInput("rayan"); r.onNodeWithText("كلمة السر").performTextInput("newpass1"); yes("دخول"); see("شحنات جارية"); see("وصلت")
        // حمولة صدرت لها فاتورتان: رابط لكل فاتورة
        open("SH-0001"); see("PST-0001"); see("PST-0004"); see("صور البضاعة"); shot("186-two-invoices"); tap("PST-0004", true); see("البنود"); absent("إشعارات دائنة"); back(); back()
        // الإشعار الدائن يُطرح من المتبقي في القائمة وفي صفحة الفاتورة
        tap("الفواتير"); see("المتبقي ${money(1500.0, "$")}"); see("إشعار دائن"); shot("187-credit-note"); open("PST-0001"); see("إشعارات دائنة"); see(money(1500.0, "$")); shot("188-invoice-after-credit")
    }
}
