# Add project specific ProGuard rules here.
-keep class com.tdtu.bankingapp.data.model.** { *; }
-keep class com.google.firebase.** { *; }
-keep class org.tensorflow.lite.** { *; }
-dontwarn com.google.firebase.**
-dontwarn org.tensorflow.lite.**
