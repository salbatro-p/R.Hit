# R.Hit · استوديو تسجيل وموسيقى لأندرويد

[تحميل APK التجريبي](../../raw/main/dist/R.Hit.apk) · [بصمة SHA-256](dist/SHA256SUMS) · [حالة ميزات الجدول](docs/FEATURES.md) · [المصادر والرخص](app/src/main/assets/licenses/CREDITS.txt)

**0.1.0** تجربة محلية بالعربية والإنجليزية تبدأ بمؤقت كبير وزر تسجيل واحد. انتقل من المسار إلى الآلة أو الموجة، ثم اضبط المزج وصدّر العمل. لا يحتاج التطبيق إلى حساب أو إذن إنترنت.

<p align="center">
<img width="24%" alt="شاشة التسجيل" src="docs/images/ar-0.png">
<img width="24%" alt="التأليف" src="docs/images/ar-1.png">
<img width="24%" alt="المزج" src="docs/images/ar-2.png">
<img width="24%" alt="التصدير" src="docs/images/ar-3.png">
</p>

## البداية

1. نزّل [R.Hit.apk](dist/R.Hit.apk) على أندرويد 8 أو أحدث مع Android System WebView مُحدّث. النسخة موقّعة بمفتاح اختبار محلي. لا تستخدمها كنسخة إنتاج. تغيير مفتاح التوقيع يتطلب عادة إزالة النسخة السابقة، وهو ما يمحو المشاريع المحلية.
2. اضغط تشغيل لسماع مقطوعة تجريبية من أربعة مسارات. افتح اسم الجلسة ثم اختر **مشروع جديد** للبدء من الصفر. لتغيير اللغة افتح القائمة أعلى الشاشة.
3. اضغط الزر الأحمر، واسمح بالميكروفون، ثم اضغطه مرة أخرى للحفظ. ينتهي التسجيل عند مغادرة التطبيق. إذا فعّلت المرافقة فاستعمل سماعات. المراقبة الفورية تحتاج سماعات سلكية أو USB. ابدأ بصوت منخفض.
4. اضغط على التسجيل للقصّ وتغيير موضعه وتدرّج حوافه. **تصحيح متعدد الأصوات** ينتج نسخة جديدة ويكتم الأصل. **تحويل إلى نوتات** ينشئ مسار مفاتيح يمكن تحريره. جرّب مقطعاً قصيراً أولاً.
5. أضف آلة وانقر خلايا الشبكة لإدخال النوتات أو إزالتها. انسخ المازورة والصقها في موضع آخر. **توليد لحن** يستبدل المازورة المحددة ويمكن التراجع عنه. انقر BPM لضبط السرعة وعدد الموازير وحدود الحلقة.
6. في المزج، مرّر صف العقد أفقياً واضغط عقدة لتغييرها أو نقلها. منحنى الأتمتة يتجاوز شريط القيمة إلى أن تحذفه. في التصدير أوقف التشغيل، ثم اختر الصيغة ووجهة الملف من منتقي أندرويد.

المشاريع والتسجيلات وسجل التراجع محلية. كل تعديل ينشئ نسخة من بيانات المشروع مع إعادة استعمال ملفات الصوت. حذف مسار يبقي ملفه لتعمل خاصية التراجع. راقب مساحة التخزين وصدّر الأعمال المهمة قبل إزالة التطبيق أو مسح بياناته. لا توجد مزامنة سحابية أو استعادة مشروع كامل من ملفات التصدير.

## Build and test

The UI is packaged HTML, CSS and JS served only from the APK by a local WebView request handler. Java handles Android audio, storage, inference, file dialogs and export. No server is needed. [English screenshot](docs/images/en.png) · [Engineering notes and tests](docs/ENGINE.md).

Use Bash on Linux with JDK 21, Node, unzip, zip, curl, sha256sum, Android platform 35 and build-tools 35.0.0. Set `ANDROID_HOME` to the SDK. On the supplied Debian 13 x86_64 cloud machine with the existing Java 21 runtime, run `source tools/cloud.sh` to prepare the tools. The first build downloads checksum-pinned TensorFlow Lite AARs and Spotify Basic Pitch.

```bash
RHIT_OUT=build/validation ./build.sh
tests/engine.sh
adb install -r build/validation/R.Hit.apk
adb shell am start -n p.rhit/.Studio
```

Use `./build.sh` to intentionally refresh **dist/R.Hit.apk** and **dist/SHA256SUMS**. The default signing key is generated in the local Android home, outside Git. For a private distribution build, provide a single-key keystore through `RHIT_KEYSTORE` and set `RHIT_PASSWORD` securely in the build environment. Never commit key material. The APK in this tree uses the test key. Verify it from the repository root with `sha256sum -c dist/SHA256SUMS` and Android's `apksigner verify --verbose dist/R.Hit.apk`.

Optional integration suites use a disposable emulator and Python Playwright with Chromium. Build the test-signed dist APK first. The Android suite adds a demo project and only tests microphone capture if permission was granted on the emulator.

```bash
./build.sh
adb install -r dist/R.Hit.apk
adb shell pm grant p.rhit android.permission.RECORD_AUDIO
tests/android.sh
python tests/ui.py
```

## Source and licenses

R.Hit code is distributed under [GPL-3.0-or-later](LICENSE) with separately licensed portions identified in [CREDITS](app/src/main/assets/licenses/CREDITS.txt). This includes the MPL-2.0 gate, the AGPL automation module combined under GPLv3 §13, Apache-2.0 model and runtime, and OFL fonts. See [all notices](app/src/main/assets/licenses). The project contains selected ports and new Android implementations. It does not incorporate entire desktop DAWs. No endorsement is implied.
