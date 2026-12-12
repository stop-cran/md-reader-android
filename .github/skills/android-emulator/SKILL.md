---
name: android-emulator
description: Use when running, inspecting or screenshotting MD Reader on an Android emulator on Windows, or delivering a release APK to the owner's phone — selects an AVD by name, starts and verifies it, drives it with adb/uiautomator, and shuts it down when done.
---

# Android emulator (Windows / PowerShell)

<!-- TODO(#3): add the exact Gradle install/assemble tasks, APK output path and a verified AVD name once the scaffold exists. -->

## Ownership rules

- Emulators are memory-heavy and shared by parallel sessions. Use only an emulator **you started in this session**; record its serial (e.g. `emulator-5556`).
- Never kill, wipe, reconfigure or reuse an emulator or AVD you did not start. Never run `adb kill-server` or `adb emu kill` without `-s <your serial>`.
- **Shut down your emulator as soon as you no longer need it**, and before ending the session.

## Start

```powershell
$sdk = $env:ANDROID_HOME; if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
& "$sdk\emulator\emulator.exe" -list-avds          # choose the AVD by name
adb devices                                        # note serials already in use
```
Start in a detached/background shell on a free even port, so the serial is known:
```powershell
& "$sdk\emulator\emulator.exe" -avd <AvdName> -port 5556 -no-snapshot-save -no-boot-anim
```
Verify boot: `adb -s emulator-5556 wait-for-device; adb -s emulator-5556 shell getprop sys.boot_completed` → `1`.

## Install and launch

```powershell
adb -s emulator-5556 install -r <apk>
adb -s emulator-5556 shell monkey -p io.github.stopcran.mdreader -c android.intent.category.LAUNCHER 1
```
Open a URL or share into the app:
```powershell
adb -s emulator-5556 shell am start -a android.intent.action.VIEW -d "<url>" io.github.stopcran.mdreader
adb -s emulator-5556 shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "<url>" io.github.stopcran.mdreader
```

## Inspect

- Screenshot: `adb -s emulator-5556 exec-out screencap -p > $env:TEMP\mdr.png` (use `cmd /c` if PowerShell corrupts binary output), then view the PNG.
- UI tree: `adb -s emulator-5556 shell uiautomator dump /sdcard/ui.xml; adb -s emulator-5556 pull /sdcard/ui.xml $env:TEMP\ui.xml` — use node `bounds` for tap targets.
- Coordinates: screenshots may be scaled when viewed; convert to device pixels with `adb -s emulator-5556 shell wm size` before `input tap x y` / `input swipe x1 y1 x2 y2 ms`. Long-press: `input swipe x y x y 800`.
- Crashes: `adb -s emulator-5556 logcat -d -b crash` and `logcat -d *:E | Select-String mdreader`.
- Emulator results are evidence, not device acceptance: list gesture/edge-drawer behavior as "not tested on a real device" unless it was.

## Shut down

```powershell
adb -s emulator-5556 emu kill
adb devices   # confirm your serial is gone
```

## Release APK to the owner's phone

- Build a **release** APK (debug builds may not install). Unsigned output must be signed with the owner's local release key and checked with `apksigner verify` before delivery; never commit signing material.
- Name the copy with a version or commit suffix so it does not overwrite older APKs: `md-reader-<versionName>-<shortSHA>.apk`.
- Copy via MTP to the phone's `Internal storage\Download` (Windows Explorer / Shell.Application). The owner installs it manually.
