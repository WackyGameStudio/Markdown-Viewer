# The bundled page calls these methods through WebView reflection.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# SMBJ's EL and Kerberos integrations are optional and are not available on Android.
# This app uses SMBJ's NTLM authentication path instead.
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

# Rapid7 DCE/RPC declares Java RMI's UnmarshalException for malformed-packet
# failures. Android does not ship java.rmi; the normal SRVSVC share-enumeration
# path uses IOException and has device coverage.
-dontwarn java.rmi.UnmarshalException

# MBassador discovers SMBJ event handlers through runtime annotations.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler <methods>;
}

# MBassador instantiates the invocation strategy declared by @Handler through
# Class.getConstructor(SubscriptionContext). Keep that reflected constructor.
-keepclassmembers,allowoptimization,allowobfuscation class * extends net.engio.mbassy.dispatch.HandlerInvocation {
    public <init>(net.engio.mbassy.subscription.SubscriptionContext);
}
