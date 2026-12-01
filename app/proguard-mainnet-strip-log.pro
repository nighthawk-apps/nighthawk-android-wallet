# Applied to darkfimainnet and release shrink configs (see app/build.gradle.kts).
# Removes calls into android.util.Log so chat/wallet diagnostics cannot reach logcat from app or deps.
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
    public static *** wtf(...);
    public static *** println(...);
}
