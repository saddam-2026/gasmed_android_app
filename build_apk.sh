#!/usr/bin/env bash
set -e

echo "=== بناء ملف APK لتطبيق ERPNext 15 ==="
if [ -z "$ANDROID_HOME" ]; then
  echo "تحذير: متغير ANDROID_HOME غير مضبوط. تأكد من تثبيت Android SDK في بيئة Replit أو Android Studio."
fi

gradle assembleDebug
echo "تم إنشاء ملف APK بنجاح في: app/build/outputs/apk/debug/app-debug.apk"
