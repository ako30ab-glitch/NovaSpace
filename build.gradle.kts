plugins {
    id("com.android.application") version "8.5.2" apply false
    id("com.android.library") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}

// Apply the documented Nova safety patch to the pinned, readable VirtualApp
// source before either Android module compiles it.
val prepareVirtualAppSource by tasks.registering {
    doLast {
        val patches = mapOf(
            "third_party/VirtualApp/lib/build.gradle" to listOf(
                "android {\n" to "android {\n    namespace 'com.lody.virtual'\n",
                """    api("me.weishu.exposed:exposed-core:0.8.1") {
        exclude group: 'me.weishu', module: 'free_reflection'
        exclude group: 'me.weishu', module: 'epic'
        exclude group: 'me.weishu.exposed', module: 'exposed-xposedapi'
    }
""" to "",
                """    implementation "me.weishu.exposed:exposed-xposedapi:0.4.6"
""" to ""
            ),
            "third_party/VirtualApp/lib/src/main/java/com/lody/virtual/client/VClientImpl.java" to listOf(
                "import me.weishu.exposed.ExposedBridge;\n" to "",
                """        boolean enableXposed = VirtualCore.get().isXposedEnabled();
        // On Android 14+ (API 34+), Epic/SandHook may crash due to ART changes.
        // Xposed is disabled by default on API 34+ via auto-created .disable_xposed file.
        // Users can re-enable from Settings at their own risk.
        if (enableXposed) {
            VLog.i(TAG, "Xposed is enabled (API " + Build.VERSION.SDK_INT + ").");
            try {
                ClassLoader originClassLoader = context.getClassLoader();
                ExposedBridge.initOnce(context, data.appInfo, originClassLoader);
                List<InstalledAppInfo> modules = VirtualCore.get().getInstalledApps(0);
                for (InstalledAppInfo module : modules) {
                    ExposedBridge.loadModule(module.apkPath, module.getOdexFile().getParent(), module.libPath,
                            data.appInfo, originClassLoader);
                }
            } catch (Throwable e) {
                VLog.e(TAG, "Xposed initialization failed (non-fatal)", e);
            }
        } else {
            VLog.w(TAG, "Xposed is disable..");
        }

""" to """        // NOVA: Xposed module loading removed from the guest process.
"""
            ),
            "third_party/VirtualApp/lib/src/main/java/com/lody/virtual/client/VClientImpl.java" to listOf(
                "import me.weishu.exposed.ExposedBridge;\n" to "",
                """        boolean enableXposed = VirtualCore.get().isXposedEnabled();
        // On Android 14+ (API 34+), Epic/SandHook may crash due to ART changes.
        // Xposed is disabled by default on API 34+ via auto-created .disable_xposed file.
        // Users can re-enable from Settings at their own risk.
        if (enableXposed) {
            VLog.i(TAG, "Xposed is enabled (API " + Build.VERSION.SDK_INT + ").");
            try {
                ClassLoader originClassLoader = context.getClassLoader();
                ExposedBridge.initOnce(context, data.appInfo, originClassLoader);
                List<InstalledAppInfo> modules = VirtualCore.get().getInstalledApps(0);
                for (InstalledAppInfo module : modules) {
                    ExposedBridge.loadModule(module.apkPath, module.getOdexFile().getParent(), module.libPath,
                            data.appInfo, originClassLoader);
                }
            } catch (Throwable e) {
                VLog.e(TAG, "Xposed initialization failed (non-fatal)", e);
            }
        } else {
            VLog.w(TAG, "Xposed is disable..");
        }

""" to """        // NOVA: Xposed module loading removed from the guest process.
""",
                "mirror.android.os.Build.SERIAL.set(deviceInfo.serial);" to "// NOVA: device identity override disabled."
            ),
            "third_party/VirtualApp/lib/src/main/java/com/lody/virtual/client/hook/providers/SettingsProviderHook.java" to listOf(
                """            if ("android_id".equals(arg)) {
                return wrapBundle("android_id", VClientImpl.get().getDeviceInfo().androidId);
            }""" to """            // NOVA: preserve the host-provided Android ID; identity spoofing is disabled."""
            ),
            "third_party/VirtualApp/lib/src/main/java/com/lody/virtual/client/core/InvocationStubManager.java" to listOf(
                "addInjector(new TelephonyStub());" to "// NOVA: device identity hooks disabled.",
                "addInjector(new PhoneSubInfoStub());" to "// NOVA: device identity hooks disabled.",
                "addInjector(new WifiManagerStub());" to "// NOVA: device identity hooks disabled.",
                "addInjector(new BluetoothStub());" to "// NOVA: device identity hooks disabled.",
                "addInjector(new DeviceIdentifiersPolicyServiceStub());" to "// NOVA: device identity hooks disabled."
            )
        )
        patches.forEach { (relativePath, replacements) ->
            val source = rootProject.file(relativePath)
            check(source.isFile) { "Required VirtualApp source missing: $relativePath" }
            var content = source.readText()
            replacements.forEach { (original, replacement) ->
                if (original.isNotEmpty() && content.contains(original)) {
                    content = content.replace(original, replacement)
                } else {
                    check(content.contains(replacement)) {
                        "VirtualApp safety patch did not match expected source in $relativePath"
                    }
                }
            }
            source.writeText(content)
        }
        logger.lifecycle("Nova VirtualApp source patch applied: Xposed loading and identity overrides disabled.")
    }
}

subprojects {
    tasks.matching { it.name == "preBuild" }.configureEach {
        dependsOn(prepareVirtualAppSource)
    }
}
