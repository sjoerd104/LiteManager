# libsu
-keep class com.topjohnwu.superuser.** { *; }

# Started with root through app_process (root/Accounts.kt), so nothing in the app calls main().
-keep class io.github.sjoerd104.litemanager.root.AccountRestorer {
    public static void main(java.lang.String[]);
}
-keep class io.github.sjoerd104.litemanager.root.ProviderCall {
    public static void main(java.lang.String[]);
}
