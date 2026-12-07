# تطبيق تجربة (Tajriba)

تطبيق أندرويد **native** بشاشة واحدة (Kotlin، من غير WebView)، بيقرا كل حاجة من Firebase Realtime Database وقت الفتح:

- `title` — العنوان اللي فوق
- `color` — لون الهيدر والزر (hex)
- `message` — الرسالة
- `showSection` — إظهار/إخفاء القسم الإضافي
- `notifText` — نص الإشعار
- `notifOn` — تشغيل/إيقاف الإشعارات
- `notifEveryMinutes` — كل كام دقيقة يتكرر الإشعار (AlarmManager، أي قيمة من ١ فوق)
- `imageUrl` — صورة تتعرض في التطبيق (لينك http، أو صورة base64 مرفوعة من الجاليري)

لون الكلام فوق الهيدر بيتظبط لوحده: أبيض على الألوان الغامقة، غامق على الفاتحة زي الأصفر.

## الإشعارات المحلية

التطبيق بيقرا إعدادات الإشعارات من نفس العقدة وقت الفتح. لو `notifOn = true`:
إشعار فوري لو النص اتغير، وبعد كده تكرار كل `notifEveryMinutes` دقيقة حتى لو التطبيق مقفول.
على أندرويد 13+ لازم يسمح بصلاحية الإشعارات أول فتحة. لو الشركة المصنعة (شاومي/أوبو/سامسونج)
بتقفل تطبيقات الخلفية، لازم التطبيق يتحدد "بدون قيود" في إعدادات البطارية.

## الإشعارات من السيرفر (FCM)

في إشعار حقيقي من بره: GitHub Actions بيبعت الإشعار لجهاز واحد أو لكل الأجهزة.

الطريقة من الموقع: افتح
<https://github.com/ahmdtamrahmdsyd-prog/tajriba-app/actions/workflows/send-notification.yml>
واضغط **Run workflow**، اكتب نص الإشعار في خانة `message`، وبعدين **Run workflow**.

أو من الـ CLI:

```
gh workflow run send-notification.yml --repo ahmdtamrahmdsyd-prog/tajriba-app -f message="نص الإشعار"
```

الإشعار بيوصل حتى لو التطبيق مقفول، لأن التطبيق بيسجّل التوكن بتاعه في
`/testapp/tokens/<token>`. مفتاح حساب الخدمة محفوظ في GitHub كـ secret اسمه
`FCM_SERVICE_ACCOUNT` ومش موجود في الكود ولا في الملفات.

## الصورة

زر **غيّر الصورة** جوه التطبيق بيفتح جاليري الموبايل، بيصغّر الصورة لأقصى ١٠٢٤ بكسل،
وبيحولها base64 JPEG (عشرات الكيلوبايت) وبيبعتها في نفس العقدة `imageUrl`
(مفيش Firebase Storage في الخطة المجانية بالشكل المطلوب، فاخترنا RTDB).
لو حبيت تحط لينك صورة من النت، اكتبه في خانة الصورة في لوحة التحكم.

العنوان: `https://mohmed-e9bc6-default-rtdb.firebaseio.com/testapp/config.json`

## الملفات

| الملف | إيه ده |
| --- | --- |
| `app/src/main/java/com/mohmed/tajriba/MainActivity.kt` | الشاشة نفسها (native views) |
| `admin.html` | لوحة التحكم اللي بتكتب القيم على السيرفر |
| `.github/workflows/build.yml` | GitHub Actions: بيبني الـ APK وينشره Release |
| `.github/workflows/send-notification.yml` | بيبعت إشعار FCM لكل الأجهزة المسجلة |
| `app/google-services.json` | إعدادات Firebase للتطبيق |
| `send_fcm.py` | السكريبت اللي بيبعت الإشعار (بيستخدمه الـ workflow) |

## التحميل

آخر نسخة: <https://github.com/ahmdtamrahmdsyd-prog/tajriba-app/releases/latest/download/tajriba.apk>

## لوحة التحكم

<https://ahmdtamrahmdsyd-prog.github.io/tajriba-app/admin.html>

> ملاحظة: قواعد Firebase في المشروع ده مفتوحة للقراءة والكتابة، عشان التجربة تشتغل من غير تسجيل دخول.
> التطبيق اتجرب بالبناء الآلي واتأكد من محتواه، بس مش اتجرب على موبايل حقيقي من هنا.
