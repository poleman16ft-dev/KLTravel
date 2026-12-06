
# ---- KL Planner half (merged 2.1.0) ----
# android-mail / android-activation (IMAP email import) load providers and handlers by name from
# META-INF resources and via reflection, which R8 can't see -- without these the shrunk release build
# would compile fine and then fail the moment someone connects an email account.
# 5.3.1 (Play Console "R8 optimization"): no more keeping the whole mail libraries, only what they load by name.
#  - Mail protocols, from META-INF/javamail.default.providers and services/javax.mail.Provider; javax.mail.Session
#    makes them with Class.forName(...).getConstructor(Session, URLName).
-keep class com.sun.mail.imap.IMAPStore, com.sun.mail.imap.IMAPSSLStore, com.sun.mail.pop3.POP3Store,
            com.sun.mail.pop3.POP3SSLStore, com.sun.mail.smtp.SMTPTransport, com.sun.mail.smtp.SMTPSSLTransport {
    <init>(javax.mail.Session, javax.mail.URLName);
}
-keep class * extends javax.mail.Provider { <init>(); }
#  - Content handlers named in META-INF/mailcap (text/plain, text/html, multipart/*, message/rfc822).
-keep class * implements javax.activation.DataContentHandler { <init>(); }
-dontwarn java.awt.**
-dontwarn javax.security.sasl.**
-dontwarn javax.security.auth.callback.**
-dontwarn org.apache.harmony.**
-dontwarn sun.misc.**
# androidx.security-crypto (EncryptedSharedPreferences) uses Tink + protobuf.
# Tink's shaded protobuf finds each key's fields by name; keep those field names (not the whole of Tink).
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
# The Planner sheet/Drive/Cloud clients read JSON by key name with org.json, so nothing else to keep there.

# Tink's optional KeysDownloader refers to google-http-client / joda-time, which this app does not use.
-dontwarn com.google.api.client.http.**
-dontwarn org.joda.time.**
