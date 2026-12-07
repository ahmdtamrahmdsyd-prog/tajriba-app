# الإشعارات والجسر بين الصفحة والكود الأصلي
-keepclassmembers class com.mohmed.chat.WebUiActivity$Bridge {
    public *;
}
-keepattributes JavascriptInterface
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class android.webkit.JavascriptInterface

# أسماء الأيقونات مربوطة بالاسم في الكود، مينفعش تتغير
-keepnames class com.mohmed.chat.Launcher1
-keepnames class com.mohmed.chat.Launcher2
-keepnames class com.mohmed.chat.Launcher3
-keepnames class com.mohmed.chat.Launcher4
-keepnames class com.mohmed.chat.Launcher5
-keepnames class com.mohmed.chat.Launcher6
-keepnames class com.mohmed.chat.Launcher7
-keepnames class com.mohmed.chat.Launcher8
-keepnames class com.mohmed.chat.Launcher9
-keepnames class com.mohmed.chat.AuthActivity
-keepnames class com.mohmed.chat.OpenActivity

# Firestore بيستخدم reflection على الموديلات
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
}

# شيل اللوجز من نسخة المستخدم
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
}
