package com.portist.app

import androidx.compose.ui.test.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** جوال ضيق وخط النظام مكبّر: كل شاشة رئيسية تُفتح، وآخر فاتورة تُلمس فوق زر الإضافة لا تحته */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-w360dp-h780dp-xhdpi", fontScale = 1.3f)
class LargeTextTest : Flow() {
    @Test fun narrowPhoneLargeText() {
        login(); shot("220-home"); icon("ما يحتاج إجراء"); see("فواتير متأخرة عن الاستحقاق"); shot("221-todo"); back(); icon("إنشاء جديد"); see("استلام حمولة"); shot("222-create"); tap("عميل جديد"); see("حفظ"); back()
        tap("الشحنات"); see("SH-0002"); shot("223-ships"); tap("SH-0002", true); see("نقل إلى"); shot("224-ship"); scrollTo("تواريخ المراحل"); tap("المستندات"); see("تحديد المطلوب"); shot("234-attach"); tap("إضافة مستند"); see("نوع المستند"); shot("235-attach-new"); back(); tap("تحديد المطلوب"); see("ولا يمنع العمل"); shot("236-need"); back(); back()
        tap("المستودع"); see("RY-01-001"); shot("225-warehouse"); tap("المالية"); see("PST-0001"); shot("226-money"); scrollTo("PST-0001"); r.onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeUp() }; r.waitForIdle(); shot("227-money-end"); tap("PST-0001", true); see("تسجيل دفعة"); shot("228-invoice"); back()
        tap("التكاليف"); see("الربح المُحقَّق"); shot("229-costs"); tap("المزيد"); see("الدردشة"); shot("230-more"); tap("العملاء"); see("RY-01"); tap("مؤسسة الريان", true); see("كشف حساب"); shot("231-customer"); back(); back()
        tap("اليوم"); tap("لوحة المؤشرات"); see("إيرادات الفترة"); shot("232-dash"); back(); back(); see("إغلاق التطبيق؟"); shot("233-leave")
    }
}
