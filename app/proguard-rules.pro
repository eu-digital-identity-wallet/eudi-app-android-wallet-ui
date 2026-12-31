# Couroutines
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Wallet Core
-keep interface eu.europa.ec.corelogic.config.WalletCoreConfig
-keepclassmembers class * implements eu.europa.ec.corelogic.config.WalletCoreConfig { *; }
-keep class eu.europa.ec.eudi.wallet.transactionLogging.** { *; }

# Enum
-keep enum * { *; }

# Bouncycastle
-keep class org.bouncycastle.** { *; }
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }

# Core Libs
-keep class com.nimbusds.jwt.**{ *; }
-keep class com.nimbusds.jose.**{ *; }

# R8 fullMode-specific rules (AGP 9+)
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization
-keepclassmembers @kotlinx.serialization.Serializable class * {
    static **$Companion Companion;
    static **$* *;
}
-keep,includedescriptorclasses class **$$serializer { *; }