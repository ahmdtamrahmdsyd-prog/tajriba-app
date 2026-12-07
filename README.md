# تطبيق تجربة (Tajriba)

تطبيق أندرويد **native** بشاشة واحدة (Kotlin، من غير WebView)، بيقرا كل حاجة من Firebase Realtime Database وقت الفتح:

- `title` — العنوان اللي فوق
- `color` — لون الهيدر والزر (hex)
- `message` — الرسالة
- `showSection` — إظهار/إخفاء القسم الإضافي
- `notifText` — نص الإشعار
- `notifOn` — تشغيل/إيقاف الإشعارات
- `notifEveryMinutes` — كل كام دقيقة يتكرر الإشعار (AlarmManager، أي قيمة من ١ فوق)

لون الكلام فوق الهيدر بيتظبط لوحده: أبيض على الألوان الغامقة، غامق على الفاتحة زي الأصفر.

## الإشعارات المحلية

التطبيق بيقرا إعدادات الإشعارات من نفس العقدة وقت الفتح. لو `notifOn = true`:
إشعار فوري لو النص اتغير، وبعد كده تكرار كل `notifEveryMinutes` دقيقة حتى لو التطبيق مقفول.
على أندرويد 13+ لازم يسمح بصلاحية الإشعارات أول فتحة. لو الشركة المصنعة (شاومي/أوبو/سامسونج)
بتقفل تطبيقات الخلفية، لازم التطبيق يتحدد "بدون قيود" في إعدادات البطارية.

العنوان: `https://mohmed-e9bc6-default-rtdb.firebaseio.com/testapp/config.json`

## الملفات

| الملف | إيه ده |
| --- | --- |
| `app/src/main/java/com/mohmed/tajriba/MainActivity.kt` | الشاشة نفسها (native views) |
| `admin.html` | لوحة التحكم اللي بتكتب القيم على السيرفر |
| `.github/workflows/build.yml` | GitHub Actions: بيبني الـ APK وينشره Release |

## التحميل

آخر نسخة: <https://github.com/ahmdtamrahmdsyd-prog/tajriba-app/releases/latest/download/tajriba.apk>

## لوحة التحكم

<https://ahmdtamrahmdsyd-prog.github.io/tajriba-app/admin.html>

> ملاحظة: قواعد Firebase في المشروع ده مفتوحة للقراءة والكتابة، عشان التجربة تشتغل من غير تسجيل دخول.
