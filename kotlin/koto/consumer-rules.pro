# libkoto looks this class up by name as it loads, and calls its upcall by name (c/koto/jni/KotoJni.cpp).
-keep class io.github.erkko68.koto.interop.KotoJni { boolean upcall(java.lang.Object, int, long, long); }
# JNI finds the forwarders by their class and method names.
-keepclasseswithmembernames class io.github.erkko68.koto.** { native <methods>; }
