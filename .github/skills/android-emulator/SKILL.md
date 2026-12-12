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

Use the helpers in `owned-emulator.ps1` (#12); they prove ownership instead of trusting a serial or AVD name:

```powershell
. .\.github\skills\android-emulator\owned-emulator.ps1   # dot-source again in every new shell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -list-avds
Get-RunningEmulators                           # serials and AVDs already running: never launch one of these
$emu = Start-OwnedEmulator -Avd '<AvdName>'    # throws if the AVD is running or ownership is not proven
$s = $emu.Serial
$emu | ConvertTo-Json | Set-Content <session files dir>\emulator.json   # reload with ConvertFrom-Json in later shells
```

- Owned means all of: the `emulator.exe` this session started (PID and start time) is alive, it or its `qemu` child listens on the serial's console and adb ports, and the first trimmed `emu avd name` line matches the AVD. `Start-OwnedEmulator` sends no adb command to the serial before the ports are owned, then waits for `sys.boot_completed` and checks the name.
- Parallel sessions can race for the same port or AVD. The losing launch exits (AVD lock or busy port) or never owns the ports; `Start-OwnedEmulator` then stops only its own processes and throws without touching the serial. Retry with an AVD that is not running; the retry picks a newly checked free port.
- Before app commands in a new shell, `Test-OwnedEmulator $emu` must return `True`; otherwise stop and start again.
- `-no-snapshot-save` alone still loads an old Quick Boot snapshot with stale app state; the helper passes both flags.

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
Stop-OwnedEmulator $emu   # `emu kill` only after ownership verifies; otherwise stops only this session's processes
adb devices               # confirm $s is gone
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
