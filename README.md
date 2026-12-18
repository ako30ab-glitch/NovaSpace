# NovaSpace — Virtual Android Space

NovaSpace is an Android virtual-app container built in Kotlin around the open-source BlackBox engine. The project goal is to provide isolated guest app installations and per-package storage without root.

## Current engineering baseline

- Host application ID: `app.novaspace`
- Language: Kotlin
- JDK: 17
- Gradle: 8.13
- Android Gradle Plugin: 8.13.2
- compileSdk: 36
- minSdk: 33 (Android 13)
- targetSdk: 34 (Android 14)
- NDK: 29.0.13846066
- Native ABI packaged by the current build: `arm64-v8a`
- Virtual engine: BlackBox, pinned as a Git submodule at `third_party/blackbox`
- Included engine modules: `:Bcore`, `:black-reflection`, `:compiler`

### Why targetSdk 34 for this integration pass?

The host currently targets API 34 as a conservative compatibility baseline while the BlackBox hooks and Android 13–16 behavior are audited. This is a temporary, explicit engineering choice, not proof of compatibility on every Android release. Raising targetSdk requires regression testing of package visibility, background execution, notifications, SAF and the engine's hidden-API interactions.

## Current implemented foundation

- App list and app-selection screen.
- Installation of selected host apps into BlackBox guest user 0.
- APK import through the Storage Access Framework and installation into the guest.
- Guest launch through BlackBox rather than directly launching the host installation.
- Per-package guest directory provisioning through BlackBox `BEnvironment`.
- Optional user-selected public folder for SAF import/export.
- Persian and English resources with RTL support.
- Local crash and process-exit diagnostics in app-private `space.log`.
- Host manifest permission allowlist; no all-files access permission is requested.

## Guest storage model

The authoritative runtime storage is the BlackBox-managed app-private guest filesystem. `IsolatedStorage` provisions paths through `BEnvironment` for each guest package. The optional SAF public folder managed by `GameStorageManager` is a separate import/export area; it is not a mount of the guest filesystem and does not redirect guest I/O.

The current guest layout includes private data, device-protected data, files, cache, virtual external data/files/cache, OBB, and NovaSpace-managed subfolders such as Download, maps, updates, temp, settings and logs.

**Important limitation:** creating these directories does not, by itself, prove that every guest storage API, native file call, DownloadManager request, OBB lookup or game patcher is redirected. Those paths must be verified against BlackBox hooks and on-device tests. Android does not allow NovaSpace to silently take over another host app's real `Android/data` or `Android/obb` folders.

## Delivery and verification status

| Requirement | Current status |
|---|---|
| BlackBox source integrated as pinned submodule | Implemented |
| arm64-v8a debug APK build workflow | Implemented; latest branch run must be checked |
| APK v1/v2 debug signature and package metadata checks | Workflow configured |
| Signed release APK using a private release keystore | Not implemented; release secrets/keystore are not configured |
| APK import and guest installation | Implemented; device verification pending |
| Guest launch | Implemented; device verification pending |
| Per-package guest directory provisioning | Implemented; path redirection verification pending |
| In-app pause/resume downloader and free-space checks | Not implemented |
| Built-in file manager with copy/move/rename/delete and per-game usage | Not implemented |
| DocumentsProvider exposing container files in Android Files | Not implemented |
| Full split-APK / XAPK import | Not verified |
| 16 KB page-size native-library compatibility | Not verified |
| Android 13, 14, 15 and 16 device/emulator matrix | Not run in this branch |
| PUBG Mobile install, resource download, anti-cheat and gameplay | Not tested; compatibility is not promised |

## Android compatibility matrix

| Android | API | Status |
|---|---:|---|
| Android 13 | 33 | Minimum SDK; install/runtime verification pending |
| Android 14 | 34 | Runtime verification pending |
| Android 15 | 35 | Runtime verification pending on the target device |
| Android 16 | 36 | Runtime verification pending |

A successful compile or APK package check is not a successful guest runtime test. The compatibility table must be updated only with actual test evidence.

## Build

Clone the repository including the pinned engine source:

```bash
git clone --recurse-submodules https://github.com/ako30ab-glitch/NovaSpace.git
cd NovaSpace
```

Build the current debug APK:

```bash
gradle :app:assembleDebug
```

Expected output:

```
app/build/outputs/apk/debug/app-debug.apk
```

The current GitHub Actions workflow builds and uploads a **debug** APK. It is not the signed release deliverable requested by the full project specification. Do not distribute it as a production release.

## Git workflow

Work for the full Virtual Space specification is isolated on:

```
feature/virtual-space-full-permanent
```

The default `main` branch is not modified by this work. The BlackBox foundation branch is retained as the integration base.

## Next implementation phases

1. Audit and test BlackBox guest filesystem hooks for Java, native I/O, OBB and DownloadManager paths.
2. Complete per-guest file manager, storage accounting and safe delete/clear-data flows.
3. Add SAF-based DocumentsProvider and explicit export/open-in-Files behavior, subject to Android/HyperOS restrictions.
4. Add a resumable in-container downloader with progress and free-space checks.
5. Add split APK support and guest update/rollback behavior.
6. Configure a private release keystore in GitHub Secrets and build a separately signed release APK.
7. Run CI emulator checks for API 33–36 and real-device testing on Android 15.

## BlackBox engine source and license

The engine is linked as a Git submodule from
https://github.com/NewBlackboxProjectMametchi/NewBlackbox.git
at a pinned commit. Keep its Apache-2.0 license and upstream notices. Clone with
`--recurse-submodules`; ordinary source ZIP downloads do not expand submodules.

## Safety and compatibility notes

- No root access is assumed.
- PUBG Mobile and other games may reject virtual environments or enforce anti-cheat policies. Account bans are possible; no anti-cheat bypass is implemented or promised.
- DRM, Google Play services, native ABIs, Vulkan/OpenGL behavior, split packages and game-specific services can prevent a guest app from running.
- Do not claim a feature is verified until the corresponding test has actually run.
