# Keep rules for release builds (see optimization.keepRules in build.gradle.kts).

# Kotlin compiles a file-level facade such as kotlin.text.StringsKt into a chain of package-private
# "part" classes (StringsKt__IndentKt, StringsKt__StringNumberConversionsJVMKt, ...) that extend
# each other. R8 (AGP 9.5.3, with optimization.packageScope) moved some parts to another package
# while their package-private parent stayed behind, and the release build crashed at startup with
# "IllegalAccessError: Class kotlin.text.m extended by class i74 is inaccessible". Keeping the
# parts' names keeps them in their package; they can still be removed when unused.
-keep,allowshrinking,allowoptimization class **Kt__**
