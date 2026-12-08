# تطبيق أندرويد (TWA) — Portist

التطبيق يفتح الموقع الحي `https://portisttrackingsys.vercel.app` بمحرك كروم (Trusted Web Activity) بملء الشاشة، والكاميرا والواتساب والطباعة تعمل كما في المتصفح.
البناء يتم على GitHub Actions (لا يلزم تثبيت Android Studio).

## الإعداد لمرة واحدة
1. ادفع المشروع إلى GitHub (يتضمن `public/.well-known/assetlinks.json` ليُنشر على Vercel).
2. في المستودع: Settings → Secrets and variables → Actions → New repository secret، أضف:
   - `ANDROID_KEYSTORE_B64` — محتوى ملف الأسرار (سطر base64 الطويل)
   - `ANDROID_KEYSTORE_PASSWORD` — كلمة المرور
   - `ANDROID_KEY_ALIAS` — `portist`
   (القيم في ملف `android-signing-SECRET.txt` المرسل لك منفصلاً. لا تضعه في المستودع.)

## بناء الـ APK
Actions → **Build Android APK** → Run workflow → بعد الانتهاء نزّل artifact باسم `portist-apk` (ملف `app-release.apk` داخل zip).

## التثبيت
انقل الملف للجوال وافتحه واسمح بالتثبيت من مصدر غير معروف.

## ملاحظات
- يجب أن تكون بصمة التوقيع مطابقة لما في `assetlinks.json` وإلا يظهر شريط عنوان أعلى التطبيق.
- عند استخدام نطاق مخصص: غيّر `APP_HOST` في `.github/workflows/android.yml`.
- التحديثات: الموقع محدّث تلقائياً، ولا حاجة لـ APK جديد إلا لتغيير الأيقونة/الاسم.
