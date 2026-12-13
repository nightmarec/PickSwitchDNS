# Gson reads field names, annotations and generic list types reflectively.
# The same names must survive upgrades for existing DataStore JSON.
-keepattributes Signature,*Annotation*
-keep class com.example.switchdns.data.model.** { *; }
-keep class com.example.switchdns.data.source.RemoteDnsSource$* { *; }
-keep class com.example.switchdns.data.local.SpeedTestHistoryManager$SerializableResult { *; }

# dnsjava's Windows and JNDI resolver configuration providers are JVM-only.
-dontwarn com.sun.jna.Library
-dontwarn com.sun.jna.Memory
-dontwarn com.sun.jna.Native
-dontwarn com.sun.jna.Pointer
-dontwarn com.sun.jna.Structure
-dontwarn com.sun.jna.Structure$ByReference
-dontwarn com.sun.jna.Structure$FieldOrder
-dontwarn com.sun.jna.WString
-dontwarn com.sun.jna.platform.win32.Win32Exception
-dontwarn com.sun.jna.ptr.IntByReference
-dontwarn com.sun.jna.win32.W32APIOptions
-dontwarn javax.naming.NamingException
-dontwarn javax.naming.directory.DirContext
-dontwarn javax.naming.directory.InitialDirContext

# dnsjava's build-time annotation.
-dontwarn lombok.Generated
