# Add project specific ProGuard rules here.
-keep class com.tdtu.bankingapp.data.model.** { *; }
-keep class com.google.firebase.** { *; }
-keep class ai.onnxruntime.** { *; }
-dontwarn com.google.firebase.**
-dontwarn ai.onnxruntime.**
