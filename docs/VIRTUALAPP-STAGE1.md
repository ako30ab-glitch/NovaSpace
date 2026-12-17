# VirtualApp integration — Stage 1

Status: source pinned for review; not yet linked into the Android app.

## Upstream source
- Repository: https://github.com/ISEKHON/VirtualApp
- Pinned commit: b3c634ad7941765df3da84a207aca94b7861afae
- License: Apache-2.0 (retain upstream LICENSE and notices).
- Upstream states arm64-v8a support and describes Android 11–16 compatibility fixes. The upstream README's tested-device claims are narrower than the compatibility-fix list; Android 16 on Nova Space's Dimensity 8400-Ultra remains unverified.

## Why this commit does not compile VirtualApp yet
The upstream `lib` module uses AGP 7.4.2, compileSdk 30, legacy NDK/Gradle configuration, AndroidX disabled, and dependencies including Exposed/Xposed compatibility and hidden-API bypass. Nova Space currently uses AGP 8.5.2, Gradle 8.7, compileSdk 34, AndroidX, and a minimal app manifest.

The upstream library manifest also declares a broad set of permissions unrelated to a calculator/notes smoke test. Blindly merging it would violate Nova Space's least-permission design. Its Xposed-related code and any identity/signature spoofing or concealment features are explicitly out of scope.

## Safe integration sequence
1. Keep this upstream source pinned as a Git submodule, not a runtime download or prebuilt binary.
2. Audit the library source, manifest, native build, and startup/process model.
3. Port only the minimum required virtualization components and native source for arm64; exclude Xposed modules, spoofing, anti-detection, and unrelated permissions.
4. Implement RealEngine only after the actual startup/initializer contract and install/launch path are wired and compile-tested.
5. Keep StubEngine as fallback. Add NOVA logs around every install/launch stage.
6. Build a debug APK in GitHub Actions and test only a simple calculator/notes app on the target Android 16 phone.

## Current truth
The submodule pointer and build workflow are groundwork only. They do not make Nova Space a working virtual machine and do not install or launch apps virtually yet.
