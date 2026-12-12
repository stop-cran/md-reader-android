---
name: android-emulator
description: Use when running, inspecting or screenshotting MD Reader on an Android emulator on Windows, or delivering a release APK to the owner's phone — selects an AVD by name, starts and verifies it on a free port, drives it with adb/uiautomator, and shuts it down when done.
---

# Android emulator and device workflow (Windows, PowerShell)

<!-- TODO(#3): add the exact Gradle install/assemble tasks, APK output paths and a verified AVD name once the scaffold exists. -->

This route is the default: deviate only within the ownership rules below, report why, and log what did not fit in `docs/skill-lessons.md`.

## Ownership rules

- Emulators are memory-heavy and shared by parallel sessions. Use only an emulator **you started in this session**, addressed by its serial `$s`.
- Never kill, wipe, reconfigure or reuse an emulator or AVD you did not start; never kill emulators by process name; always pass `-s $s` to adb.
- **Stop your emulator as soon as you no longer need it**, and before ending the session.

## Start

```powershell
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
& "$sdk\emulator\emulator.exe" -list-avds      # choose the AVD by name
$avd = '<AvdName>'
adb devices                                    # serials already in use
$port = 5554; while ((adb devices) -match "emulator-$port") { $port += 2 }   # first free even port
$s = "emulator-$port"
Start-Process "$sdk\emulator\emulator.exe" -ArgumentList '-avd',$avd,'-port',"$port",'-no-snapshot-load','-no-snapshot-save' -WindowStyle Hidden
adb -s $s wait-for-device; do { Start-Sleep 5 } until ((adb -s $s shell getprop sys.boot_completed) -match '1')
$avdOutput = @(adb -s $s emu avd name)
if ($LASTEXITCODE -ne 0 -or $avdOutput.Count -eq 0 -or $avdOutput[0].Trim() -cne $avd) {
    throw "AVD ownership check failed for ${s}: $($avdOutput -join '; '). Do not use or stop this serial; retry startup on a newly checked free port."
}
```

- `wait-for-device` alone returns before Android has booted; poll `sys.boot_completed` (about 1 minute).
- Parallel starts can race for the same free port (#12). The first trimmed AVD-name output line must match `$avd` before any app commands; a failed check aborts this attempt without sending shutdown commands to that serial. A name match does not replace the requirement to use an AVD you started in this session.
- `-no-snapshot-save` alone still loads an old Quick Boot snapshot with stale app state; use both flags.

## Install and launch

```powershell
adb -s $s install -r <apk>
adb -s $s shell monkey -p io.github.stopcran.mdreader 1
```
Use `monkey` without `-c`: with a category it fails to resolve the launcher intent.

Open a URL or share into the app:
```powershell
adb -s $s shell am start -a android.intent.action.VIEW -d "<url>" io.github.stopcran.mdreader
adb -s $s shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "<url>" io.github.stopcran.mdreader
```

## Inspect and drive

- Screenshot: `cmd /c "adb -s $s exec-out screencap -p > %TEMP%\mdr.png"`, then view the file. Always use `cmd /c`: PowerShell redirection corrupts the PNG.
- Coordinates: the image viewer may downscale. `adb -s $s shell wm size` gives the real size; scale every tap/swipe by `real width / image width`. Unscaled taps miss silently.
- Exact bounds: `adb -s $s shell uiautomator dump /sdcard/ui.xml; adb -s $s pull /sdcard/ui.xml $env:TEMP\ui.xml`, then read `bounds="[l,t][r,b]"` (real pixels).
- Tap `input tap X Y`; drag `input swipe x1 y1 x2 y2 250`; long-press `input swipe x y x y 800`. Wait 2–3 s after navigation before a screenshot.
- Crashes: `adb -s $s logcat -d -b crash`.
- Emulator results are evidence, not device acceptance: list gesture/edge-drawer behavior as "not tested on a real device" unless it was.

## Stop

```powershell
adb -s $s emu kill
adb devices   # confirm $s is gone
```

## Release APK to the owner's phone (MTP)

- Build a **release** APK (debug builds may not install). Unsigned output is signed with the owner's local release key: ask the owner for the local signing guide (kept outside the repo); verify with `apksigner verify`. Never commit signing material.
- Name the copy with a version or commit suffix so it does not overwrite older APKs: `md-reader-<versionName>-<shortSHA>.apk`.
- The phone must be unlocked and in "File transfer" mode. Copy with the Shell COM API:
  ```powershell
  $shell = New-Object -ComObject Shell.Application
  $phone = $shell.NameSpace(17).Items() | Where-Object { $_.Type -eq 'Mobile Phone' } | Select-Object -First 1
  $storage = $phone.GetFolder.Items() | Select-Object -First 1
  $download = $storage.GetFolder.Items() | Where-Object { $_.Name -eq 'Download' }
  $download.GetFolder.CopyHere($apkPath, 16)
  ```
- Verify with `ExtendedProperty('Size')` on the copied item, polling until it matches the local size (Explorer shows 0 KB for a while). The owner installs it from Downloads.
