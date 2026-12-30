# R.Hit · استوديو تسجيل وموسيقى لأندرويد

[تحميل APK التجريبي](https://github.com/salbatro-p/R.Hit/raw/preview-0.12.1/dist/R.Hit.apk) · [بصمة SHA-256](dist/SHA256SUMS) · [حالة ميزات الجدول](docs/FEATURES.md) · [نتائج الاختبارات](docs/ENGINE.md#evidence) · [المصادر والرخص](app/src/main/assets/licenses/CREDITS.txt)

**0.12.1** تجربة محلية بالعربية والإنجليزية تبدأ بمؤقت كبير وزر تسجيل واحد. انتقل من المسار إلى الآلة أو الموجة، ثم اضبط المزج وصدّر العمل. لا يحتاج التطبيق إلى حساب أو إذن إنترنت.

<p align="center">
<img width="24%" alt="شاشة التسجيل" src="docs/images/ar-0.png">
<img width="24%" alt="التأليف" src="docs/images/ar-1.png">
<img width="24%" alt="المزج" src="docs/images/ar-2.png">
<img width="24%" alt="التصدير" src="docs/images/ar-3.png">
</p>

## إصلاحات 0.12.1

يتحقّق التطبيق من WebView قبل فتح المشروع. إذا كان غير متاح أو سبق أن تعطّل الإصدار المثبّت، يبقى المشروع مفتوحاً في محرّر أندرويد. بعد تحديث WebView، اختر **المزيد ← محرر WebView** لإعادة المحاولة.

عند التسجيل مع المرافقة، يأخذ التطبيق قياسات أسرع في الثانية الأولى. إذا كانت القراءات غير كافية، تظهر ملاحظة في محرّر المقطع. استمع إلى المقطع مع المرافقة قبل تغيير موضعه.

**Preview 0.12.1** checks WebView compatibility before switching editors. After a provider crash, the Android editor remains available offline. Update the provider and select **More → WebView editor** to try again. Short takes now get earlier timing checks and a separate warning when there is insufficient data. Adaptive playback prepares demanding short passages sooner. [Verification and limits](docs/ENGINE.md#evidence)

## مستوى الصوت والطيف في 0.12.0

شغّل المزيج وافتح **تصدير** في أيّ من المحرّرين. يعرض الرسم 24 نطاقاً من الترددات. يمثّل ارتفاع كل عمود القناة الأعلى في ذلك النطاق. يبقى الصوت المنقول بالكامل إلى اليمين ظاهراً، ويعود الرسم إلى الصفر عند الإيقاف. يعمل التحليل على الهاتف بلا إنترنت.

[لقطة من المحرّر أثناء التشغيل · Android playback screenshot](docs/images/device-spectrum.png) · [سجلّ الاختبار دون إنترنت · Offline run](docs/verification/0.12.0/android-8-spectrum.txt)

**Stereo metering in Preview 0.12.0** fixes an output meter that could miss audio panned fully right. Play the project and open **Export** in either editor. Each of the 24 bars follows the louder channel in its frequency range. For integrated loudness and estimated true peak, choose **Measure loudness**. [How the meter works](docs/ENGINE.md#stereo-meters) · [Verification and limits](docs/ENGINE.md#evidence).

**ملاحظة لأندرويد 15** تعطّل WebView على المحاكي أثناء فتح المشروع. استعاد محرّر أندرويد التسجيل كاملاً مع الكلمات وسجلّ التراجع. إذا واجهت المشكلة فتابع العمل في محرّر أندرويد. [نتائج الاختبار](docs/ENGINE.md#android-15-webview-and-recovery).

**Android 15** · On the tested emulator, switching to WebView crashed the system renderer. The native editor recovered the full take and the revision history. [Recovery report](docs/ENGINE.md#android-15-webview-and-recovery).

تستعمل المعاينة **0.12.1** حزمة المعاينة السابقة 0.12.0 ومفتاحها التجريبي نفسه. يمكن تثبيتها فوق 0.12.0. إذا كنت تستخدم [R.Hit 0.10.0](https://github.com/salbatro-p/R.Hit/raw/617c1c8b67807af1ea656d7d4f6525945f533cc5/dist/R.Hit.apk)، فاتركه مثبّتاً. يعمل **R.Hit Preview** بجانبه بمفتاح وحزمة مختلفين. صدّر أرشيف المشروع من 0.10.0 واستعده في المعاينة لنسخ آخر نسخة من المشروع وتسجيلاتها. يبقى سجلّ التراجع في التطبيق الأصلي.

منذ الإصدار 0.11.1 انخفض وقت توليد أصوات المفاتيح والباس والطبول. إذا استغرق حساب أوّل كتلتين من الصوت وقتاً طويلاً، يجهّز التطبيق ما يصل إلى ست كتل قبل بدء الاستماع المحلي. قد تتأخر بداية الصوت وسماع التعديلات قليلاً. لم يتغيّر توقيت بدء المرافقة أثناء التسجيل. [نتائج الاختبارات وحدودها](docs/ENGINE.md#evidence).

**Preview 0.12.1** uses the same package and test certificate as Preview 0.12.0. Install it over that version. The older 0.10.0 package has a separate library. Its previous test signing key is unavailable. Keep 0.10.0 installed and transfer projects using their editable archives. An archive carries the current revision and recordings. Undo history stays in 0.10.0.

Since 0.11.1 the live mixer computes sustained keyboard and bass notes in shorter steps and groups overlapping drum hits between note changes. It can queue up to six blocks before starting local playback if both initial blocks are slow. Extra audio in the queue can delay the start and when you hear an edit. Recording accompaniment and desktop routing keep their original startup targets. [Benchmark and device results](docs/ENGINE.md#evidence) · [Package checks](docs/verification/0.11.1/package.txt).

## العمل بلا إنترنت

بعد تثبيت ملف APK يمكنك تشغيل الاستوديو من أول مرة في وضع الطيران. لا حاجة إلى تسجيل الدخول أو تنزيل حزمة أصوات أو نموذج ذكاء اصطناعي. يعمل التسجيل والتحرير والمزج والمؤثرات وتحويل الصوت إلى نوتات وتصحيح النغمة والتصدير على جهازك. التطبيق لا يطلب إذن الإنترنت. يطلب منتقي أندرويد عرض الملفات المحلية، لذا انسخ أي ملف سحابي إلى الهاتف قبل استيراده. اختر مجلد **التنزيلات** لحفظ نسخة خارج التطبيق.

## تسجيل صوت الحاسوب في 0.10.0

يعمل التسجيل من الحاسوب عبر USB في محرّر أندرويد ومحرّر WebView، حتى في وضع الطيران. [شاشة الاتصال](docs/images/native-usb.png) · [عندما يتعذر الاتصال](docs/images/native-usb-unavailable.png)

1. شغّل [أداة لينكس](bridge/README.md) على حاسوب موثوق. في محرّر أندرويد افتح **المزيد ← USB · JACK / PipeWire** أو اضغط زر USB أسفل المسارات. في محرّر WebView افتح **JACK / PipeWire** من القائمة.
2. راجع تنبيه مشاركة المزيج ثم اضغط **اتصال**. يُرسل التطبيق المزيج الستيريو أثناء التشغيل. يظل الميكروفون على الهاتف.
3. في محرّر أندرويد اختر **الحاسوب** في بطاقة مصدر التسجيل. وصّل الصوت المطلوب بمنفذ `RHit:record` الأحادي ثم اضغط **تسجيل USB**. إن انقطع الاتصال، أعد التوصيل أو اختر **استعمل الميكروفون** قبل تسجيل مقطع جديد.

عند الإيقاف يحفظ التطبيق كل كتل الصوت الكاملة التي استلمها حتى تلك اللحظة. إذا امتلأت ذاكرة الإدخال، يضع التطبيق صمتاً بطول الصوت المفقود ليبقى التوقيت صحيحاً. افتح المقطع لمراجعة موضع أول فجوة في التسجيل الأصلي والمدة الإجمالية للصمت المُضاف. إذا انقطع الاتصال أثناء التسجيل، ابحث في المشاريع عن **تسجيل مستعاد**.

## المزج الحي في 0.12.0

يخفّف هذا الإصدار العبء على المعالج عند تشغيل نوتات متزامنة. يجمع المحرّك حسابات النوتات بين تغيّرات العزف، ويُسرّع توليد صوت آلة Pad، ويعيد استخدام الجزء الثابت من بداية أصوات الطبول. راجع [مقارنة زمن المزج ودقّة الصوت](docs/ENGINE.md#evidence). تظلّ التسجيلات والمؤثرات والإضافات ضمن مسار الصوت. أثناء الاستماع في محرّر WebView يمكن تغيير مستوى مسار أو كتمه. تعرض **إعدادات الصوت** متوسط مدة حساب الكتلة وعدد الكتل المتأخرة وعدد التعديلات المطبّقة. يشير «انقطاعات الإخراج» إلى مرات نفاد الصوت من مخزن أندرويد، وقد تتأخر كتلة من دون نفاد المخزن.

إذا تكرر التقطّع، افتح **التصدير** واضغط **تجهيز المزيج والاستماع** أو **تجهيز الحلقة والاستماع**. يسبق التشغيلَ انتظارٌ قصير لحساب الصوت. للاستماع التلقائي، أوقف «المزج الحي دائماً» في محرّر WebView. إذا تبقّت 30 ثانية أو أقل وكان المزج بطيئاً، يمكن للتطبيق تجهيز المقطع من موضع المؤشّر قبل بدء التشغيل. يتطلّب ذلك مساحة تخزين كافية، وإيقاف التكرار والتسجيل والربط بالحاسوب. قد يتقطّع الصوت عند فرض المزج الحي. [نتائج الاختبار وحدوده](docs/ENGINE.md#offline-android-tests-for-0112).

إذا تعذّر تشغيل WebView، يفتح التطبيق محرّر أندرويد. يحتوي المحرّران على المشاريع المحفوظة نفسها داخل النسخة الواحدة. [نتائج استعادة المشاريع](docs/ENGINE.md#offline-android-tests-for-0112).

## ضبط توقيت التسجيل

1. شغّل المرافقة وافتح **توقيت المرافقة**. اخفض صوت الوسائط وانزع السماعات من أذنيك. قرّب إحدى السماعتين من الميكروفون النشط في مكان هادئ.
2. اضغط **قياس التأخير**. بعد منح الإذن اضغطه مجدداً. سيشغّل الهاتف أربع إشارات قصيرة ويبحث عنها في صوت الميكروفون. لا يحفظ التطبيق صوت الاختبار في ملفات المشروع.
3. عند تطابق الإشارات يظهر تقدير التأخير. اضغط **تطبيق** لاعتماده للتسجيلات التالية مع المرافقة أو ألغِ التغيير. يمكنك أيضاً اختيار قيمة بين 0 و500 ملّي ثانية يدوياً. يتشارك المحرران هذا الإعداد. يبقى الصوت الأصلي كاملاً على الجهاز.
4. أعد القياس عند تغيير السماعة أو الميكروفون. إذا ظهرت رسالة تطلب مراجعة التوقيت، استمع للتسجيل من بدايته ونهايته قبل المزج. يمكن تعويض تأخير ثابت بقص البداية، أما التقطّع أو تغيّر السرعة فيحتاج إلى مراجعة التسجيل.

## التسجيل مع المرافقة في 0.6.0

1. استعمل السماعات حتى لا يلتقط الميكروفون المرافقة. حدّد موضع البداية وشغّل النقر إذا احتجته.
2. فعّل **تشغيل المسارات أثناء التسجيل** واترك **تجهيز المرافقة أولاً** مفعّلاً. في محرر أندرويد يظهر الخيار تحت المسارات باسم **تشغيل المرافقة عند التسجيل**.
3. عند الضغط على التسجيل يجهز التطبيق المزيج المحلي أولاً. انتظر ظهور مقياس الإدخال قبل العزف. يمكنك الإلغاء أثناء التجهيز. تستمر المرافقة حتى نهاية المشروع مرة واحدة حتى عند اختيار حلقة. يستمر الميكروفون بعدها إلى أن توقف التسجيل.
4. عند الحفظ يظهر صوت الميكروفون في مسار مستقل. يبقى النقر ضمن ما تسمعه أثناء المرافقة فقط. يؤثر تعويض التأخير في موضع بداية الاستماع فقط.

يحتاج التجهيز إلى مساحة مؤقتة تقارب 11 ميبيبايت لكل دقيقة إضافة إلى مساحة التسجيل. إذا أردت البدء فوراً، أوقف **تجهيز المرافقة أولاً**. عند ربط الصوت بحاسوب عبر USB يبقى المزج مباشراً. يختلف تأخير السماعات والميكروفون باختلاف الهاتف. أدخل المحاكي فترات صمت في صوت الميكروفون أثناء الاختبار، لذا لم يتأكد تزامن التسجيل مع المرافقة على هاتف فعلي. [نتائج اختبارات المرافقة](docs/ENGINE.md#prepared-backing).

## حماية التسجيل في 0.5.0

يحفظ التطبيق صوت الميكروفون على الهاتف أثناء التسجيل. إذا أوقف أندرويد التطبيق فجأة، افتحه من جديد وانتظر إتمام الاستعادة. ابحث في قائمة المشاريع عن **تسجيل مستعاد**. يحفظ التطبيق ما وصله من صوت في مشروع منفصل، مع موضع التسجيل والمرافقة المحفوظة إن أمكن. تبقى الجلسة الأصلية وسجل التراجع كما كانا. إذا كانت المساحة غير كافية، حرّر مساحة وأعد فتح التطبيق. لا تمسح بياناته.

أثناء التسجيل يعرض المحرران آخر 2.73 ثانية تقريباً من ذروات الصوت الفعلية. إذا ظهر **بلغ الحد الأقصى** راجع التسجيل وخفّض مستوى الإدخال أو أبعد الميكروفون قليلاً. في محرر المقطع تعرض **ذروة المصدر** أعلى عينة في الملف قبل القص والمؤثرات. قد يبلغ الصوت الحد الرقمي دون أن يكون التشويه مسموعاً.

يضبط التطبيق حدّاً احتياطياً قدره 16 ميبيبايت ويحاول حفظ ما تم تسجيله عند انخفاض المساحة. لا يمكن استعادة ما لم يكتبه الجهاز بعد، أو ما فُقد عند تعطل التخزين أو مسح بيانات التطبيق. الاستعادة تخص التسجيلات التي بدأت بهذا الإصدار أو أحدث. [طريقة الاختبار والحدود](docs/ENGINE.md#recording-recovery).

## محرر أندرويد والاستماع المسبق

من القائمة اختر **محرر أندرويد** للعمل دون WebView. تستطيع تسجيل الصوت و[قصّ المقاطع](docs/images/native-clip.png) وتحرير النوتات وضبط المزيج وتصدير المشروع. يفتح المحرر آخر نسخة محفوظة ويستعمل التسجيلات وسجل التراجع نفسه. إذا تعطل محرّك العرض ينتقل التطبيق إليه تلقائياً. للعودة اختر **المزيد ← محرر WebView**. يظل **التسجيل السريع** متاحاً إذا أردت حفظ فكرة في مشروع مستقل.

<p align="center">
<img width="24%" alt="مسارات محرر أندرويد" src="docs/images/native-android15.png">
<img width="24%" alt="شبكة النوتات" src="docs/images/native-notes.png">
<img width="24%" alt="مستوى المسار وإرسالاته" src="docs/images/native-mix.png">
<img width="24%" alt="التحكم في المزيج النهائي" src="docs/images/native-export.png">
</p>

في المحرّرين، إذا كان المزج أبطأ من المطلوب قبل بدء التشغيل، يمكن للتطبيق تجهيز الصوت أولاً. يعمل التجهيز التلقائي عندما يتبقى حتى 30 ثانية من موضع التشغيل إلى النهاية، مع إيقاف الحلقة والمرافقة والاتصال بالحاسوب. يحتفظ التطبيق بالنقر إن كان مفعّلاً. قد تنتظر قليلاً قبل سماع الصوت. أوقف الاستماع لتعديل المزيج. لا يزيل هذا الخيار تأخير التسجيل الحي. راجع [القياسات وحدود الاختبار](docs/ENGINE.md#evidence).

يتيح محرر WebView أيضاً عرض المدرّج الموسيقي وترتيب الشرائح يدوياً وخيار **المزج الحي دائماً**. في اختبار أندرويد 15 تعطل WebView عند فتحه مجدداً، وعمل محرر أندرويد دون اتصال.

## تصحيح النغمات في 0.3.1

في الإصدار 0.3.0 كشف قياس تردد الصوت بعد المعالجة أن نغمة بتردد 446 هرتز انخفضت إلى نحو 433 بدلاً من الاقتراب من 440. صُحّحت طريقة تقدير التردد في المعالجة المتعددة وضُبطت المراقبة الأحادية للحفاظ على المستوى عند تداخل النسختين. إذا استعملت التصحيح في 0.3.0، أعد العملية من التسجيل الأصلي المكتوم. لا يعيد التحديث كتابة ملفاتك.

أعطى اختبار مرجعي لصوتين متزامنين 440.02 و659.25 هرتز. تختلف النتيجة مع الأصوات البشرية والضجيج. [نتائج القياس](docs/ENGINE.md#pitch-correction).

## اختيار ملف للمشاركة

إذا أردت إرسال ما تسمعه فقط، صدّر المزيج الستيريو أو الحلقة. **ملف المسارات ZIP وملف WAV متعدد القنوات يشملان المسارات المكتومة أيضاً** حتى لو فعّلت الاستماع المنفرد لمسار واحد. ويضم أرشيف المشروع التسجيلات الأصلية كاملة، بما فيها الأجزاء المقصوصة. استمع إلى الملف قبل مشاركته.

## ميزات الاستوديو

- **حفظ مشروع قابل للتعديل** متاح من قائمة المشاريع وشاشة التصدير. يحفظ ملف ZIP التوزيع الحالي والنوتات والكلمات والمكساج والأتمتة والتسجيلات التي تستعملها المسارات. في قائمة المشاريع افتح **استعادة مشروع** لإنشاء نسخة مستقلة. يحتفظ التطبيق بالملفات الصوتية الأصلية كاملة بما فيها الأجزاء المقصوصة والمسارات المكتومة. لا تشارك الملف إذا كان يتضمن تسجيلاً خاصاً.
- **الاستماع المسبق** من شاشة التصدير يجهّز الصوت قبل تشغيله. يفيد عند انقطاع التشغيل الحي مع كثرة المؤثرات. عند تفعيل الحلقة تسمع الجزء المحدد بشكل متكرر. يعتمد على تخزين مؤقت يقارب 11 ميبيبايت في الدقيقة ويُفرغ عند الإيقاف. أوقفه قبل تعديل المشروع. الاستماع محلي على أندرويد، ولا يرسل الصوت إلى JACK.
- **إعدادات الصوت** تعرض عدد انقطاعات الإخراج ومدة أبطأ كتلة في آخر تشغيل. إذا وجدت أن تسجيلك مع المرافقة متأخر مثلاً بمقدار 45 ملّي ثانية، فاختر 45 لضبط التسجيلات التالية. يمكن استعادة البداية من شريط القصّ.
- **قياس شدة الصوت** يحلّل المزيج بالكامل ويعرض LUFS-I وتقدير الذروة بين العينات. اختر الهدف ‎−14 أو ‎−16 أو ‎−23 واضغط تطبيق الكسب. يُراعى هامش ذروة تقديرية قدره ‎−1 dBTP. أعد القياس بعد التطبيق، خصوصاً عند تشغيل المحدّد.
- اضغط على نوتة في المدوّنة لتعديل الدرجة والمازورة والتوقيت والمدة والشدة. يقسم المحرّر ربع النوتة إلى 480 نبضة. لتقسيم تسجيل اختر **فصل إلى مسارين** وحدّد الموضع. أضيف منحنى مستقل لإرسال الغرفة.

## التسجيل والمؤثرات

- افتح **المزج ← الإضافات** لضبط 3BandEQ عبر LV2 وSoulForce عبر CLAP وMVerb عبر VST3. الإضافات مدمجة في الحزمة لأندرويد. لكل مسار إعداداته، وتعمل المؤثرات عند الاستماع والتصدير.
- من عقدة تصحيح النغمة اضبط سرعة التصحيح والهامش وطبيعية النغمات الممتدة. تستفيد المعالجة من Tonus وx42، ويستخدم التحليل المتعدد مرشحاً من PitchNet ونموذج Spotify Basic Pitch محلياً.
- في **مسار الإشارة** اختر عقدة وحدّد مدخلها من المصدر أو إحدى العقد السابقة. شريط نسبة المزج يتيح جمع الفرع الجديد مع الناتج السابق.
- من شاشة التسجيل الصوتي اختر **ترتيب الشرائح**، ثم وزّع 4 أو 8 أو 16 شريحة في نسخة جديدة عبر ARA2. يدعم الأمر تحديداً مدته من 0.1 إلى 30 ثانية.
- لتقليل الضجيج الثابت اختر **إزالة الضوضاء الطيفية**. ابدأ التحديد بربع ثانية فيها ضوضاء المكان وحدها. تُحفظ نسخة منقاة ويُكتم الأصل.
- للربط بحاسوب لينكس عبر USB راجع [دليل JACK وPipeWire](bridge/README.md). هذا اختياري، ولا يتطلب العمل المحلي حاسوباً.

## البداية

1. نزّل [R.Hit.apk](https://github.com/salbatro-p/R.Hit/raw/preview-0.12.1/dist/R.Hit.apk) على أندرويد 8 أو أحدث. للحصول على أدوات WebView الإضافية استعمل إصداراً محدّثاً منه. النسخة موقّعة بمفتاح اختبار محلي. لا تستخدمها كنسخة إنتاج. تغيير مفتاح التوقيع يتطلب عادة إزالة النسخة السابقة، وهو ما يمحو المشاريع المحلية.
2. اضغط تشغيل لسماع مقطوعة تجريبية من أربعة مسارات. افتح اسم الجلسة ثم اختر **مشروع جديد** للبدء من الصفر. لتغيير اللغة افتح القائمة أعلى الشاشة.
3. اضغط الزر الأحمر، واسمح بالميكروفون، ثم اضغطه مرة أخرى للحفظ. ينتهي التسجيل عند مغادرة التطبيق. إذا فعّلت المرافقة فاستعمل سماعات. المراقبة الفورية تحتاج سماعات سلكية أو USB. ابدأ بصوت منخفض.
4. اضغط على التسجيل للقصّ وتغيير موضعه وتدرّج حوافه. **تصحيح متعدد الأصوات** ينتج نسخة جديدة ويكتم الأصل. **تحويل إلى نوتات** ينشئ مسار مفاتيح يمكن تحريره. جرّب مقطعاً قصيراً أولاً.
5. أضف آلة وانقر خلايا الشبكة لإدخال النوتات أو إزالتها. انسخ المازورة والصقها في موضع آخر. **توليد لحن** يستبدل المازورة المحددة ويمكن التراجع عنه. انقر BPM لضبط السرعة وعدد الموازير وحدود الحلقة.
6. في المزج، مرّر صف العقد أفقياً واضغط عقدة لتغييرها أو نقلها. منحنى الأتمتة يتجاوز شريط القيمة إلى أن تحذفه. في التصدير أوقف التشغيل، ثم اختر الصيغة ووجهة الملف من منتقي أندرويد.

المشاريع والتسجيلات وسجل التراجع محلية. كل تعديل ينشئ نسخة من بيانات المشروع مع إعادة استعمال ملفات الصوت. حذف مسار يبقي ملفه لتعمل خاصية التراجع. راقب مساحة التخزين وصدّر الأعمال المهمة قبل إزالة التطبيق أو مسح بياناته. احتفظ بملف المشروع خارج مساحة التطبيق قبل حذفه. لا يشمل الأرشيف سجل التراجع أو المسارات المحذوفة. لا مزامنة سحابية.

## Build and test

The **installed APK works offline**. It includes the instruments, native effects, Basic Pitch model, LiteRT runtime, fonts and licenses. Recording, SQLite history, editing, inference and export use local storage. No account, activation or model download is required. The native Android editor works independently of WebView, including its USB controls. Both editors share saved projects, history, the audio engine, live spectrum and all seven exports. Use WebView for the interactive staff, custom slice order and forced live mode.

**Desktop input in 0.10.0** works in both editors. [View the Android connection panel](docs/images/native-usb.png) or [the message when the bridge is unavailable](docs/images/native-usb-unavailable.png). In the native editor open **More → USB · JACK / PipeWire**, review what the connection shares and choose **Connect**. The microphone remains selected. Patch a mono source into `RHit:record` on Linux, select **Desktop**, then tap **Record USB**. During an interrupted desktop session the native editor blocks recording until you reconnect or explicitly choose **Use microphone**. You can also start routing from the WebView menu.

The input uses a bounded queue for complete USB packets. Stop drains received packets to the file. If the queue overflows, the clip shows the first gap in the source recording and the total duration replaced by silence. A disconnected capture with saved audio appears as a separate recovery project. The [USB guide](bridge/README.md) covers setup and what the counters measure. Recording on the phone works without the companion.

**Live playback in 0.12.0** uses a native double-precision mixer. WebView audio settings show the mean block time, late blocks, applied edits and output underruns. If you hear gaps, choose **Prepare & listen to mix** or **Prepare & listen to loop** in Export. This adds a wait before playback while the app renders the audio.

For automatic preparation, leave **Always mix live** off in WebView. When mixing runs slowly and at most 30 seconds remain, either editor can prepare audio from the cursor, including the metronome. This needs free cache space and local playback with looping, recording and desktop routing off. Forced live playback can still underrun. [Device measurements and editor recovery](docs/ENGINE.md#offline-android-tests-for-0112).

**Overdubbing offline** now defaults to preparing the backing mix before starting the microphone. Select **Play tracks while recording** and leave **Prepare backing first** enabled. Wait for the input meter. Use headphones to prevent acoustic bleed. Capture continues after the backing ends. Disable preparation for immediate live mixing. Connected desktop audio continues to use the live path.

**Measure a fixed recording delay** in either editor. Enable backing and open **Overdub timing**. Turn media volume down, remove the headphones from your ears and hold one earpiece near the active microphone. Tap **Measure delay**, then tap again after granting microphone permission. Four short noise bursts play. The app discards the test audio. It offers an estimate only for a consistent return. Tap **Apply** to advance future local overdubs by that many milliseconds, or set a manual value from 0 to 500 ms. Both editors share the setting. Repeat after a route change. The recording stays intact.

**Check take alignment before relying on overdubs.** The emulators inserted silence on input and showed large differences between the output and input frame counts. Physical microphone timing remains unverified.

**Recording recovery** works on the device. If a capture is interrupted, reopen R.Hit and look for **Recovered** in Projects. Recovery uses a separate project. Leave the app data intact. If space runs low, free storage and reopen. The input peak is measured from captured PCM. A full-scale sample indicates that the signal touched the digital limit. It does not establish audible distortion.

**Before sharing audio**, use stereo or loop WAV for the audible mix. The stems ZIP and multichannel WAV include muted tracks. The project ZIP also includes the original recordings outside the trim points.

The WebView editor is packaged HTML, CSS and JS served only from the APK by a local WebView request handler. Java handles Android audio, storage, inference, file dialogs and export. No server is needed. [English screenshot](docs/images/en.png) · [Engineering notes and tests](docs/ENGINE.md).

Use Bash on Linux with JDK 21, Node, Python 3, unzip, zip, curl, sha256sum, Android platform 35 build-tools 35.0.0 and Android NDK r28c (28.2.13676358). Set `ANDROID_HOME` to the SDK. On the supplied Debian 13 x86_64 cloud machine with the existing Java 21 runtime, run `source tools/cloud.sh` to prepare the tools. The first build downloads checksum-pinned Google LiteRT 1.4.1 AARs, Spotify Basic Pitch, DISTRHO plug-ins, CLAP headers and the Celemony ARA SDK components.

```bash
RHIT_OUT=build/validation ./build.sh
tests/package.sh  # checks the committed dist APK against the current assets
tests/load.sh     # includes tests/engine.sh and a 64-track load test
tests/live-stress.sh  # JNI checks and native undefined-behavior sanitizer
tests/native.sh  # also needs g++ with C++20 support and JDK headers
adb install -r build/validation/R.Hit.apk
adb shell am start -n p.rhit.preview/p.rhit.Studio
```

Use `./build.sh` to intentionally refresh **dist/R.Hit.apk** and **dist/SHA256SUMS**. The default signing key is generated in the local Android home, outside Git. For a private distribution build, provide a single-key keystore through `RHIT_KEYSTORE` and set `RHIT_PASSWORD` securely in the build environment. Never commit key material. The APK in this tree uses the test key. Verify it from the repository root with `sha256sum -c dist/SHA256SUMS` and Android's `apksigner verify --verbose dist/R.Hit.apk`.

Use `python3 tests/evidence.py` to check the distribution digest against the archived Android logs and review the input and output counters. Run `python3 tests/evidence_negative.py` to check that the validator rejects altered reports, including a wrong APK digest, missing samples and an unexpected microphone switch. Both commands use existing reports. To generate fresh results, use the suites below.

After the host suite, run `tests/live-benchmark.sh` in a clone with the 0.11.0 Git history. Use the following commands on a disposable offline emulator selected by `ANDROID_SERIAL`. Start with Preview 0.12.0 installed or no Preview installation. The in-place upgrade test creates a project in 0.11.2, replaces that package with 0.12.0, and checks both saved revisions and the recording. The other two commands run the published APK code in separate Android processes. They compare render time against 0.11.0 and check archive transfer from the original 0.10.0 package.

```bash
git show ff62da6d08ec2b1dcd822a077a2ac0f33973ee28:dist/R.Hit.apk > build/preview-0.11.0.apk
git show 617c1c8b67807af1ea656d7d4f6525945f533cc5:dist/R.Hit.apk > build/original-0.10.0.apk
git show 5308ac999b22c777e847c9cac9d3ebb6347df985:dist/R.Hit.apk > build/preview-0.12.0.apk
RHIT_UPGRADE_APK=build/preview-0.12.0.apk tests/offline.sh
RHIT_BASELINE_APK=build/preview-0.11.0.apk tests/mixer-compare.sh
RHIT_BASELINE_APK=build/original-0.10.0.apk tests/mixer-compare.sh --transfer
```

The published test-signed packages require matching instrumentation signatures for the in-place test. A locally generated key cannot update an installed build signed with a different key. The archive comparison bypasses the system file picker and checks both the shared recording and the full exported WAV byte for byte.

On a disposable offline emulator with the matching test-signed APK installed, run `tests/transport-device.sh --native-meter`. It opens the bundled Arabic project as a new copy, starts prepared playback in the Android editor and captures the spectrum while the playback position advances. A successful run writes `build/device-spectrum.png` and prints its SHA-256. No WebView is required.

On a disposable offline Android 11 emulator with a working WebView, set `ANDROID_SERIAL` and install your locally test-signed `dist/R.Hit.apk` with its matching test key available. Run `tests/transport-device.sh` to exercise the installed landscape controls. It grants microphone access, creates a demo project and a recording, and writes [English](docs/images/device-en.png) and [Arabic](docs/images/device-ar.png) screenshots to `build/device-{en,ar}.png`. The script checks that the installed app matches the local APK before running. Use `--compile-only` to check the instrumentation package without touching a device.

To compare the signing certificate with a previous build of the same application ID, run `RHIT_COMPARE_APK=/path/to/previous.apk tests/package.sh`. For a single host validation run, use `tests/verify.sh`. It checks all package entries against a rebuild, runs DSP and plug-in tests, compares the mastering readings with FFmpeg and exercises the packaged UI using Python Playwright and Chromium. This needs FFmpeg, a C++20 compiler, JDK headers, Playwright and Chromium in addition to the build tools. The script writes logs in `build/` and leaves the checked-in APK unchanged. Run `tests/probe.sh` to test delay estimation against 184 simulated microphone responses. Run `tests/poly.sh` afterwards to verify spectral peaks with the actual model in the APK. The host test uses Python with `ai-edge-litert` and NumPy. Android uses the bundled runtime. Run the Android integration suite only on a disposable emulator. Build the test-signed dist APK first. The Android suite adds demo and restored projects and tests microphone capture when permission is granted on the emulator. When more than one test device is connected, set ANDROID_SERIAL explicitly. The complete tests run real native effects and write scoped-storage documents. See [the test matrix](docs/ENGINE.md#evidence) for exclusions.

```bash
./build.sh
adb install -r dist/R.Hit.apk
adb shell pm grant p.rhit.preview android.permission.RECORD_AUDIO
tests/android.sh
python tests/ui.py
```

For [offline verification](docs/ENGINE.md#offline-operation), set `ANDROID_SERIAL` to a disposable emulator, enable airplane mode, turn off Wi-Fi and mobile data, and remove any test bridge. Run `tests/offline.sh`. It checks connectivity before and after the suite, installs both APKs, grants the microphone permission for synthetic capture and creates test projects. The developer build downloads dependencies on first use. Installing and using the existing APK needs no build tools.

To select one test path per run on the same offline emulator, use the following commands. For repeat runs, set `RHIT_REUSE=yes` to skip reinstalling. This checks the entire installed application against the signed APK and compares the installed test manifest and DEX to a fresh test build. A mismatch stops the test. Omit the flag to install again. Use `RHIT_PUSH_INSTALL=yes` to copy the APK to the emulator before invoking the package installer. The recovery test uses ordinary launch after a recorded renderer failure. The switch test requires a working WebView.

```bash
RHIT_LIVE=yes tests/offline.sh  # reference samples, live mix edit and adaptive playback
RHIT_NATIVE=yes tests/offline.sh
RHIT_OVERDUB=yes tests/offline.sh
RHIT_RECOVERY=yes tests/offline.sh
RHIT_SWITCH=yes tests/offline.sh
RHIT_REOPEN=yes tests/offline.sh  # saved recording through editor change or fallback
RHIT_LOSS=yes tests/offline.sh    # terminate this test app's renderer on an Android 10+ emulator
RHIT_INTERRUPTION=yes tests/offline.sh  # force-stops the test app during capture and reopens twice
tests/runtime.sh  # separate ART test without launching the Activity
```

Run `tests/provider.sh` on a disposable offline emulator to check the system WebView independently. It installs and removes a separate test APK that has no permissions and displays one static page. The test fails if the page cannot render. [Provider comparison and project recovery](docs/ENGINE.md#webview-and-project-recovery).

Run `python3 tests/usb_packets.py` on an isolated offline emulator to verify the saved samples after a partial USB packet and connection loss. Use [the Home-button test](bridge/README.md#check-what-happens-when-the-app-leaves-the-foreground) to check disconnection on leaving the app. For a recording through the Linux audio graph, see [the Android JACK and PipeWire test](bridge/README.md#verify-an-android-recording-through-the-desktop-graph). This test uses a temporary local adb connection to the companion.

## Source and licenses

R.Hit code is distributed under [GPL-3.0-or-later](LICENSE) with separately licensed portions identified in [CREDITS](app/src/main/assets/licenses/CREDITS.txt). This includes the MPL-2.0 gate and Tonus module, the LGPL equalizer, the AGPL automation and resampling modules combined under GPLv3 §13, Apache-2.0 model and runtime, and OFL fonts. See [all notices](app/src/main/assets/licenses). The project contains selected ports and new Android implementations. It does not incorporate entire desktop DAWs. No endorsement is implied.
