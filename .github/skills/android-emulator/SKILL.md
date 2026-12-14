---
name: android-emulator
description: Use when running, inspecting or screenshotting MD Reader on an Android emulator on Windows, or delivering a release APK to the owner's phone — selects an AVD by name, starts and verifies it on a free port, drives it with adb/uiautomator, and shuts it down when done.
---

# Android emulator and device workflow (Windows, PowerShell)

Build debug with `.\gradlew.bat assembleDebug` (on this host, with the grant,
limits and flags in [coordinator](../coordinator/SKILL.md) step 4, #68); APK:
`app\build\outputs\apk\debug\app-debug.apk`. Do not use `installDebug`: it can
target an emulator another session owns. Install only with
`adb -s $s install -r <apk>` after the ownership check below passes for `$s`.
Release commands/signing: [release guide](../../../docs/RELEASE.md). (#3)

This route is the default: deviate only within the ownership rules below, report why, and log what did not fit in `docs/skill-lessons.md`.

## Ownership rules

- Emulators are memory-heavy and shared by parallel sessions. Use only an emulator **you started in this session**, addressed by its serial `$s`.
- Never kill, wipe, reconfigure or reuse an emulator or AVD you did not start; never kill emulators by process name; always pass `-s $s` to adb.
- **Stop your emulator as soon as you no longer need it**, and before ending the session.

## Preflight and handoff (each run)

Before every start, including a restart:

- In coordinated work, confirm you hold the emulator window your coordinator
  assigned (see [coordinator](../coordinator/SKILL.md) step 4); without one,
  ask, do not wait silently or launch anyway.
- Record available host memory (`Get-CimInstance Win32_OperatingSystem`,
  `FreePhysicalMemory` in KiB), running emulators (`Get-RunningEmulators`,
  after dot-sourcing the helper below; its `emu avd name` query of each listed
  serial is a read-only identity check) and active builds you know of. This is
  a partial inventory, not proof the host is idle. No fixed free-memory
  threshold is established here: if conditions look constrained, report them
  and pause for the coordinator, or the owner when working alone; a threshold
  is an owner decision for the run.
- Use a new, collision-resistant `-RecordPath` for each attempt (a GUID name,
  as in the Start example) and keep earlier records until their cleanup is
  confirmed, so a record is never mistaken for another attempt's.
- Report the AVD before each start (to the coordinator, or in your session when
  working alone). After a start, report this attempt's serial and PIDs
  (`$emu.Serial`, `$emu.Pid`, `$emu.ChildPid`; say which are unset). If the
  start failed, report the error, whether this attempt's record exists, its
  PIDs if any, and any helper cleanup warning.
- End each attempt with exactly one of these reports:
  - **No launch**: the helper threw `AVD … is already running`, which it
    checks before launching. Skip the cleanup check. This says nothing about
    whether another session's running AVD is available.
  - **Cleanup confirmed**: after a stop or any other failed start, the
    [cleanup check](#stop) read a valid record for this attempt, every query
    succeeded, and it printed `0; 0; missing`. Report the record's serial and
    PIDs with that output.
  - **Unresolved**: anything else, including a missing or invalid record, a
    failed query, or remaining processes or listeners. Report what remains or
    could not be checked, keep the record, and the resource stays held. A
    vanished serial alone proves nothing.
- Never stop, reuse, reconfigure or otherwise change a process, listener or
  emulator you cannot prove is yours. (#32)

A window also ends only after any
[HTTP server](#serve-a-local-test-document-over-http-83) you started is
reported in its own report, separate from the attempt reports above. An
unresolved server is settled with the coordinator or owner and does not hold
the AVD. (#83)

## Start

### Dedicated D-drive AVD (verified for #3)

The owner approved `D:\Copilot\md-reader-android` for large local files.
Keep AVD data there with **process-scoped** variables only; never change
user/machine variables or move/alter existing AVDs on C:. Keep Gradle's user
home unchanged. Create this app's AVD once, using the already-installed API 35
x86_64 image; do not overwrite an existing AVD or create it again when present:

```powershell
$env:ANDROID_AVD_HOME = 'D:\Copilot\md-reader-android\avd'
$env:ANDROID_EMULATOR_HOME = 'D:\Copilot\md-reader-android\emulator'
New-Item -ItemType Directory -Force $env:ANDROID_AVD_HOME, $env:ANDROID_EMULATOR_HOME | Out-Null
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
& "$sdk\emulator\emulator.exe" -list-avds
# Only when MdReader_API35 is absent:
'no' | & "$sdk\cmdline-tools\latest\bin\avdmanager.bat" create avd -n MdReader_API35 -k 'system-images;android-35;google_apis_playstore;x86_64' -d pixel_7
```

Use the same process-scoped variables in **each new shell** that lists/starts
this AVD. Confirm no other session is running it before launching; an existing
AVD is not evidence of ownership. `MdReader_API35` was verified for debug
installation and light/dark launch in #3. Cold boot took longer than three
minutes: use a bounded, sufficient boot wait and report a timeout, not success.
Stop your emulator when finished; the dedicated AVD files may stay on D: for
reuse.

### ADB authorization on secure Play Store images (#25)

Fresh userdata on secure (`user`) Play Store images can wait at **Allow USB
debugging?** even when the host keys are consistent. One-time on-screen owner
approval is required after the owner verifies the displayed host-key fingerprint.
Never automate Allow, disable adb authentication or replace keys to bypass it.
Prefer a known-authorized AVD **that is not currently running**; authorization
does not grant ownership of another session's instance.

Recorded authorization evidence (not a guarantee after userdata/key changes):
`MdReader_API35` is known-authorized from #4's successful adb use; the owner chose
it for #5 in #25. Fresh `MdReader5_API35` was unauthorized in #5 and must not be
treated as approved. Do not retry that AVD expecting a longer boot wait to fix
authorization.

After proving port ownership, `Start-OwnedEmulator` polls the exact serial's
transport state. Three consecutive `unauthorized` readings (about 4 seconds), or
`unauthorized` at the boot deadline, fail fast with owner-assisted setup
remediation, not a boot timeout or a successful boot; a transient reading that
turns into `device` continues the boot. Failure stops only this launch's
recorded processes, so the helper never leaves a window open for approval.
Owner-assisted setup is a separate, coordinated step outside the helper: the
owner launches that AVD in a visible window, verifies the displayed host-key
fingerprint against the host key: the dialog shows the colon-separated MD5 of the
base64-decoded key in `adbkey.pub` (AOSP `AdbDebuggingManager.getFingerprints`).
With `ANDROID_USER_HOME` unset, that file is normally `$HOME\.android\adbkey.pub`:
`([Security.Cryptography.MD5]::Create().ComputeHash([Convert]::FromBase64String((Get-Content "$HOME\.android\adbkey.pub" -Raw).Trim().Split(' ')[0])) | % { $_.ToString('X2') }) -join ':'`
(derivation from source; not yet compared with a live dialog, #41). Then the owner
ticks **Always allow from this computer**, taps **Allow** and closes the emulator.
Then retry the helper with that now-authorized userdata.
Missing/offline transports still use the bounded boot wait.
Run the mock-only regression suite without launching an emulator. The tests use
Pester 3 syntax (`Should Be`), so pin that version (verified with PowerShell 7
and Pester 3.4):
`pwsh -NoProfile -Command "Import-Module Pester -MaximumVersion 3.99; Invoke-Pester .\.github\skills\android-emulator\owned-emulator.Tests.ps1 -EnableExit"`.
Mocks are not live evidence.

The #3 storage setup and screenshots used a manually launched, process/port-
identified instance before integrating #13. #16 ran the helper live (L-001):
boot, a preflight-rejected second start, a sequential already-launched loser and
`Stop-OwnedEmulator`. Still mock-only or probe-only: unauthorized-transport
handling (unverified live; deferred to #41 by the owner), Ctrl+C before the first save, the port-ownership rechecks and cleanup-time record errors.
A simultaneous same-port/same-AVD race has not been run live.

Use the helpers in `owned-emulator.ps1` (#12); they prove ownership instead of trusting a serial or AVD name:

```powershell
. .\.github\skills\android-emulator\owned-emulator.ps1   # dot-source again in every new shell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -list-avds
Get-RunningEmulators                           # serials and AVDs already running: never launch one of these
$rec = "<session files dir>\emulator-$([guid]::NewGuid()).json"   # this session's own files dir, new per attempt
$emu = Start-OwnedEmulator -Avd '<AvdName>' -RecordPath $rec   # throws if the AVD is running or ownership is not proven
$s = $emu.Serial
# in later shells, or after an interrupted start: $emu = Get-Content $rec -Raw | ConvertFrom-Json
```

- Owned means all of: the `emulator.exe` this session started (PID and start time) is alive; only it or its recorded `qemu-system-*` child (PID and creation time; created after the launcher started) listens on the serial's console and adb ports; and the first trimmed `emu avd name` line matches the AVD. A parent PID match alone is never trusted: Windows keeps stale parent PIDs and reuses PIDs.
- `Start-OwnedEmulator` writes the launch record to `-RecordPath` right after launch and again when the qemu child is verified. It checks port ownership before boot polling and rechecks it before each targeted `sys.boot_completed` probe. Boot requires a successful result of exactly `1` and a final ownership/name check. On error or Ctrl+C, cleanup targets only the identified launch processes, even if Ctrl+C arrives before the first save (mock evidence only for the current code). A cleanup-time record error is reported as a warning so it does not hide the original failure (mock evidence only). A hard kill of the shell skips cleanup: if a record was written, load it (`$emu = Get-Content $rec -Raw | ConvertFrom-Json`), run `Stop-OwnedEmulator $emu`, then run the [cleanup check](#stop) and report any unproven listeners.
- Startup inventory reads AVD names and rejects an already-running AVD without launching or stopping anything. If parallel sessions pass inventory at the same time, a losing launch never owns the ports: `Start-OwnedEmulator` throws and stops only its own recorded processes without sending adb to either serial. In staged #16 runs (winner already booted, inventory bypassed; L-001), the loser took the next free port and its emulator exited (cause presumed AVD lock; not captured), giving `emulator process exited`. In a truly simultaneous start both may pick the same port; foreign listeners only keep the loser polling, so it fails with `emulator process exited` or, after up to `-BootTimeoutSec`, `ports not owned before timeout` (unverified live). Retry with an AVD that is not running.
- After `emu kill`, the emulator may briefly leave its own `emulator -kill <qemu PID> -sleep 20` watchdog processes; they exit by themselves. Do not kill them.
- Before app commands in a new shell, `Test-OwnedEmulator $emu` must return `True`; otherwise stop and start again.
- `-no-snapshot-save` alone still loads an old Quick Boot snapshot with stale app state; the helper passes both flags.

## Install and launch

Only after `Test-OwnedEmulator $emu` returns `True`:

```powershell
adb -s $s install -r <apk>
adb -s $s shell monkey -p io.github.stopcran.mdreader 1
```
Use `monkey` without `-c`: with a category it fails to resolve the launcher intent.

The #5 manifest declares `VIEW`/`SEND` filters. Web URLs remain best effort;
Share is the dependable entry. These recipes still require the live emulator
acceptance run (#5); #3 verified only `MAIN`/`LAUNCHER`. Open a URL or share:
```powershell
adb -s $s shell am start -a android.intent.action.VIEW -d "<url>" io.github.stopcran.mdreader
adb -s $s shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "<url>" io.github.stopcran.mdreader
```

## Serve a local test document over HTTP (#83)

For an `http://` source, serve a scratch folder from the host. Bind to
`127.0.0.1` so nothing is exposed to the network; the emulator reaches the
host's loopback at `10.0.2.2` (cleartext is allowed by the manifest). Serve
only a folder in the session's files dir, never the repo or a home folder:
everything in it is readable. Use a new folder per server so its record is
never another attempt's, and report its path. Port `0` lets Windows pick a
free port, so no existing listener is disturbed; the check after start proves
the listener is yours (if it fails, stop your process as below and retry):

```powershell
$dir = "<session files dir>\http-$([guid]::NewGuid())"; New-Item -ItemType Directory $dir | Out-Null
Set-Content -Encoding utf8 "$dir\doc.md" "# HTTP test`n`nServed from the host."
$l = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0); $l.Start(); $port = $l.LocalEndpoint.Port; $l.Stop()
$srv = Start-Process python -ArgumentList '-m', 'http.server', $port, '--bind', '127.0.0.1', '--directory', "`"$dir`"" -PassThru -WindowStyle Hidden
@{ Port = $port; Pid = $srv.Id } | ConvertTo-Json | Set-Content "$dir.json"   # the server outlives this shell
Start-Sleep 3; @(Get-NetTCPConnection -State Listen -ErrorAction Stop | Where-Object LocalPort -eq $port).OwningProcess -eq $srv.Id   # must print True
"Folder: $dir; port: $port; PID: $($srv.Id)"   # report these
adb -s $s shell am start -a android.intent.action.VIEW -d "http://10.0.2.2:$port/doc.md" io.github.stopcran.mdreader
```

Stop it when you no longer need it, and at the latest before the cleanup
report that ends the emulator window, or before your session ends: by its
recorded PID after confirming the command line, never by name. In a later
shell, first set `$dir` to the folder the start block reported:

```powershell
$h = Get-Content "$dir.json" -Raw -ErrorAction Stop | ConvertFrom-Json -ErrorAction Stop
if (-not ($h.Pid -gt 0 -and $h.Port -gt 0)) { throw "Record $dir.json is invalid; the server's state is unknown." }
$p = Get-CimInstance Win32_Process -Filter "ProcessId=$($h.Pid)" -ErrorAction Stop
if ($p.CommandLine -like "* -m http.server $($h.Port) *") { Stop-Process -Id $h.Pid -ErrorAction Stop } elseif ($p) { "PID $($h.Pid) is not this server: $($p.CommandLine)" }
@(Get-NetTCPConnection -State Listen -ErrorAction Stop | Where-Object LocalPort -eq $h.Port).Count   # 0 when stopped
```

Report its folder, PID, port and final count to the coordinator, or in your
session when working alone. `0` means it is stopped; an error, or a count
other than `0`, is unresolved for the server: keep its folder and record and
settle it with the coordinator, or the owner when working alone. Only after
`0`, remove the folder and its record:
`Remove-Item -Recurse -LiteralPath $dir, "$dir.json"`.

## Inspect and drive

- Screenshot: `cmd /c "adb -s $s exec-out screencap -p > %TEMP%\mdr.png"`, then view the file. Always use `cmd /c`: PowerShell redirection corrupts the PNG.
- Coordinates: the image viewer may downscale. `adb -s $s shell wm size` gives the real size; scale every tap/swipe by `real width / image width`. Unscaled taps miss silently.
- Exact bounds: `adb -s $s shell uiautomator dump /sdcard/ui.xml; adb -s $s pull /sdcard/ui.xml $env:TEMP\ui.xml`, then read `bounds="[l,t][r,b]"` (real pixels).
- Tap `input tap X Y`; drag `input swipe x1 y1 x2 y2 250`; long-press `input swipe x y x y 800`. Wait 2–3 s after navigation before a screenshot.
- Crashes: `adb -s $s logcat -d -b crash`.
- Emulator results are evidence, not device acceptance: list gesture/edge-drawer behavior as "not tested on a real device" unless it was.

## Stop

Before the cleanup report that ends the window, stop and report any HTTP
server you started, as in
[Serve a local test document over HTTP](#serve-a-local-test-document-over-http-83).

```powershell
Stop-OwnedEmulator $emu   # `emu kill` only after ownership verifies; otherwise stops only the recorded launcher/qemu pair
```

If the launcher has exited, `Stop-OwnedEmulator` still stops a surviving qemu through its recorded identity and warns. Listeners it cannot prove are owned are reported, never killed; report them to the owner instead of killing by name or serial.
The helper rechecks port ownership after the AVD-name check, immediately before asking adb for a graceful stop; if that recheck fails it warns, skips `emu kill` and stops only the recorded processes (mock evidence only). These are separate operations, not an atomic guarantee.

Cleanup check, also after a failed start (#32). The helper lookups suppress errors, so their empty output is not proof; every query here stops on error, and a recorded PID reused by another process counts as remaining, not as yours:

```powershell
$e = Get-Content $rec -Raw -ErrorAction Stop | ConvertFrom-Json -ErrorAction Stop   # $rec: this attempt's record
# Validate types and ranges first: PowerShell would otherwise coerce strings in the comparisons below.
$isId = { param($v) ($v -is [int] -or $v -is [long]) -and $v -gt 0 -and $v -le [int]::MaxValue }
if (-not ((& $isId $e.Pid) -and $e.PSObject.Properties.Name -contains 'ChildPid' -and
          ($null -eq $e.ChildPid -or (& $isId $e.ChildPid)) -and
          ($e.Port -is [int] -or $e.Port -is [long]) -and $e.Port -ge 5554 -and $e.Port -le 65534 -and
          $e.Port % 2 -eq 0 -and $e.Serial -is [string] -and $e.Serial -ceq "emulator-$($e.Port)")) {
    throw "Launch record $rec is invalid; cleanup is unknown." }
$procs = @(Get-CimInstance Win32_Process -ErrorAction Stop |
    Where-Object { $_.ProcessId -in @($e.Pid, $e.ChildPid) -or ($_.ParentProcessId -eq $e.Pid -and $_.Name -like 'qemu-system-*') })
$listeners = @(Get-NetTCPConnection -State Listen -ErrorAction Stop | Where-Object LocalPort -in $e.Port, ($e.Port + 1))
$transport = Get-AdbTransportState "emulator-$($e.Port)"   # throws if adb fails
"processes: $($procs.Count); listeners: $($listeners.Count); transport: $transport"   # confirmed only for 0; 0; missing
```

```powershell
Remove-Item $rec          # only after the cleanup check confirmed 0; 0; missing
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
