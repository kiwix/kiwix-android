# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

########################
# Kiwix specific rules #
########################
# Keep the names of our own classes and members, so that the crash reports users send by email
# stay readable. Library names are obfuscated: use the `mapping.txt` of the release to restore them.
-keep,allowshrinking,allowoptimization class org.kiwix.** { *; }
-keep,allowshrinking,allowoptimization class eu.mhutti1.** { *; }

-keepclassmembers class org.kiwix.videowebview.VideoEnabledWebView$JavascriptInterface { public *; }

#keep everything in libkiwix
-keep class org.kiwix.libkiwix.** { *; }

#keep everything in libzim
-keep class org.kiwix.libzim.** { *; }


## keep everything in MetaLinkNetworkEntity.kt

-keep class org.kiwix.kiwixmobile.core.entity.MetaLinkNetworkEntity { *; }
-keep class org.kiwix.kiwixmobile.core.entity.MetaLinkNetworkEntity$* { *; }
-keepnames class org.kiwix.kiwixmobile.core.entity.MetaLinkNetworkEntity$*
-keepclassmembers class org.kiwix.kiwixmobile.core.entity.MetaLinkNetworkEntity$* {
    <init>(...);
}

-keep class javax.xml.stream.** { *; }
-dontwarn javax.xml.stream.Location
-dontwarn javax.xml.stream.XMLEventReader
-dontwarn javax.xml.stream.XMLInputFactory
-dontwarn javax.xml.stream.events.Attribute
-dontwarn javax.xml.stream.events.Characters
-dontwarn javax.xml.stream.events.StartElement
-dontwarn javax.xml.stream.events.XMLEvent

-keep class okhttp3.internal.** { *; }
-dontwarn okhttp3.internal.Version
-dontwarn okhttp3.internal.annotations.EverythingIsNonNull
-dontwarn okhttp3.internal.http.HttpDate
-dontwarn okhttp3.internal.http.UnrepeatableRequestBody

-keep class org.bouncycastle.jsse.** { *; }
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider

-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier

-keep class org.openjsse.javax.net.ssl.** { *; }
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE

# Room database implementation
-keep class org.kiwix.kiwixmobile.core.data.KiwixRoomDatabase_Impl {
    <init>();
}

# Fetch Room database implementation
-keep class com.tonyodev.fetch2.database.DownloadDatabase_Impl {
    <init>();
}
