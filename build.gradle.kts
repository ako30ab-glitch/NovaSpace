plugins {
    id("com.android.application") version "8.5.2" apply false
    id("com.android.library") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}

// Set the namespace as soon as the Android library plugin is applied,
// before AGP creates the library variants.
project(":virtualapp") {
    plugins.withId("com.android.library") {
        extensions.configure<com.android.build.gradle.LibraryExtension> {
            namespace = "com.lody.virtual"
        }
    }
}

// Apply the documented Nova safety patch to the pinned, readable VirtualApp
// source before either Android module compiles it.
val prepareVirtualAppSource by tasks.registering {
    doLast {
        val patches = mapOf(
            "third_party/VirtualApp/lib/src/main/java/com/lody/virtual/client/VClientImpl.java" to listOf(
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
                if (content.contains(original)) {
                    content = content.replace(original, replacement)
                } else {
                    check(content.contains(replacement)) {
                        "VirtualApp safety patch did not match expected source in $relativePath"
                    }
                }
            }
            source.writeText(content)
        }
        logger.lifecycle("Nova VirtualApp source patch applied: identity overrides disabled; code retained.")
    }
}

subprojects {
    tasks.matching { it.name == "preBuild" }.configureEach {
        dependsOn(prepareVirtualAppSource)
    }
}
