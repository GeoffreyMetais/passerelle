# Android Baseline Profiles

Passerelle uses a **two-layer Baseline Profile setup** so that CI and normal developer builds stay **100% emulator-free** while still allowing developers to generate automated, runtime-verified ART Baseline Profiles and Startup Profiles locally.

---

## 1. Overview

1. **Curated static profile (`client/composeApp/src/androidMain/baseline-prof.txt`)**:
   - Checked directly into source control and merged into every Android release build automatically.
   - Covers core startup classes (`PasserelleApp`, `MainActivity`, Koin DI, root navigation), the design system, domain/data layers, and primary feature screens.
   - Requires no emulator or device during CI or local builds.

2. **Automated Macrobenchmark generator (`:baselineprofile` module)**:
   - Located in [`client/baselineprofile/`](../client/baselineprofile/) using `com.android.test` and `androidx.baselineprofile`.
   - Runs [`BaselineProfileGenerator`](../client/baselineprofile/src/main/kotlin/fr/passerelle/client/baselineprofile/BaselineProfileGenerator.kt) on a real device or emulator to trace cold startup and initial login screen rendering (no live backend server required).
   - Configured in `client/composeApp/build.gradle.kts` with:
     - `automaticGenerationDuringBuild = false` (release builds never require an emulator)
     - `saveInSrc = true` (copies generated profiles into `src/release/generated/baselineProfiles/`)
     - `dexLayoutOptimization = true` (packs startup methods/classes into primary DEX pages using `startup-prof.txt`)
   - Paired with `androidx.profileinstaller` in `androidMain` for ART profile installation on Android 9+ (API 28+).

---

## 2. Prerequisites

To generate a fresh runtime Baseline Profile locally, you need:

- **Android SDK** with Platform Tools (`adb`) and Android API 34 system images installed.
- **Hardware virtualization (KVM on Linux, Hypervisor.framework on macOS)** enabled for running Android emulators or Gradle Managed Devices.
- **One of the following target environments (API 28+)**:
  - The pre-configured **Gradle Managed Device** `pixel6Api34` (Pixel 6, API 34, `aosp-atd` system image), **or**
  - A **rooted / `userdebug` / AOSP emulator or rooted physical device** connected over `adb` (Android 9 / API 28 or higher; `adb root` or an ATD/AOSP image is required for `BaselineProfileRule` to dump ART profiles).

---

## 3. Generating & Updating the Baseline Profile

### Option A: Using the Gradle Managed Device (`pixel6Api34`)

By default, `client/baselineprofile/build.gradle.kts` is configured with `managedDevices += "pixel6Api34"` and `useConnectedDevices = false`. Gradle automatically provisions, boots, runs the generator on, and tears down the emulator:

```bash
cd client
./gradlew :composeApp:generateReleaseBaselineProfile
```

### Option B: Using a Connected Rooted Emulator or Device

If you already have a rooted emulator or device running and visible in `adb devices`, force the plugin to target connected devices instead of launching the Gradle Managed Device:

```bash
cd client
./gradlew :composeApp:generateReleaseBaselineProfile \
  -Pandroidx.baselineprofile.forceonlyconnecteddevices=true
```

Alternatively, you can temporarily set `useConnectedDevices = true` in `client/baselineprofile/build.gradle.kts` inside the `baselineProfile { ... }` block.

> [!NOTE]
> The plugin automatically passes `androidx.benchmark.enabledRules=BaselineProfile` to the instrumentation runner. If you run the instrumentation test directly, you can specify it explicitly with `-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=BaselineProfile`.

---

## 4. Saving & Committing Generated Files

Because `saveInSrc = true` is enabled in `client/composeApp/build.gradle.kts`, running `:composeApp:generateReleaseBaselineProfile` writes the generated profiles directly into the `:composeApp` source tree:

- `client/composeApp/src/release/generated/baselineProfiles/baseline-prof.txt`
- `client/composeApp/src/release/generated/baselineProfiles/startup-prof.txt`

Commit both files to Git so that subsequent `:composeApp:assembleRelease` builds (both locally and in CI) package the updated runtime profile without running an emulator.

> [!TIP]
> Once a real runtime `baseline-prof.txt` and `startup-prof.txt` are generated and committed under `client/composeApp/src/release/generated/baselineProfiles/`, you may optionally prune or replace redundant wildcard rules in `client/composeApp/src/androidMain/baseline-prof.txt`. Until then, keep `src/androidMain/baseline-prof.txt` in place so release builds always ship with curated AOT rules.

---

## 5. Verifying the Compiled Profile in the Release APK

1. Build the release APK (no emulator required):

   ```bash
   cd client
   ./gradlew :composeApp:assembleRelease
   ```

2. Confirm that AGP compiled and packaged the binary ART profile and metadata inside the APK:

   ```bash
   unzip -l composeApp/build/outputs/apk/release/composeApp-release.apk | grep dexopt
   ```

   You should see both:
   - `assets/dexopt/baseline.prof`
   - `assets/dexopt/baseline.profm`

3. Install the release APK on a connected device or emulator and trigger local profile-guided AOT compilation via `adb` to verify runtime behavior:

   ```bash
   adb install -r composeApp/build/outputs/apk/release/composeApp-release.apk
   adb shell cmd package compile -m speed-profile -f fr.passerelle.client
   ```
