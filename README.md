# تطبيق أندرويد مخصص لنظام ERPNext 15

## المميزات المدمجة
- متصفح ويب خفيف وسريع (`WebView`) متوافق مع أجهزة أندرويد القديمة والمتوسطة (بدءاً من Android 6.0 / API 23).
- شاشة تسجيل دخول عربية (RTL) تحتوي على شعار المؤسسة واسمها.
- تخزين مشفّر وآمن للرابط واسم المستخدم وكلمة المرور باستخدام `EncryptedSharedPreferences` و`Android Keystore` بعد موافقة المستخدم الصريحة.
- زر لمسح البيانات المحفوظة والجلسات بالكامل في أي وقت.

## تخصيص الشعار واسم المؤسسة
1. استبدل ملف `app/src/main/res/drawable/ic_company_logo.xml` بصورة شعار مؤسستك (`logo.png`).
2. عدّل اسم المؤسسة داخل `app/src/main/res/values/strings.xml` في العنصر `company_name`.

## خطوات بناء ملف APK
### عبر Android Studio (الأسرع والأضمن):
1. افتح مجلد المشروع في Android Studio.
2. انتظر اكتمال مزامنة Gradle.
3. من القائمة العلوية اختر: `Build > Build Bundle(s) / APK(s) > Build APK(s)`.
4. ستجد الملف الجاهز للتثبيت في المسار: `app/build/outputs/apk/debug/app-debug.apk`.

### عبر Replit أو سطر الأوامر:
1. ارفع محتويات المشروع إلى Replit.
2. ثبّت حزمة Android SDK Command-Line Tools واضبط `ANDROID_HOME`.
3. نفّذ الأمر: `bash build_apk.sh` أو `gradle assembleDebug`.
