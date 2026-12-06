-keep class Harness { public static void main(java.lang.String[]); }
# Only what the JVM run needs that Android provides itself.
-dontwarn android.**
-dontwarn dalvik.**
-dontwarn com.google.android.**
-dontwarn org.conscrypt.**
-dontwarn javax.annotation.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**
