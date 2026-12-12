# Emulator ownership helpers for the android-emulator skill (#12).
# Dot-source in every new shell: . .\.github\skills\android-emulator\owned-emulator.ps1
# An emulator is owned only when all hold: the emulator.exe this session started (PID + start time) is alive,
# only it or its recorded qemu child (PID + creation time) listens on the serial's console and adb ports,
# and `emu avd name` matches. Stop paths only ever target that recorded launcher/child pair.

$script:EmulatorExe = "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe"

function Get-RunningEmulators {
    @(adb devices | Select-String '^(emulator-\d+)\s' | ForEach-Object {
        $serial = $_.Matches[0].Groups[1].Value
        [pscustomobject]@{ Serial = $serial; Avd = "$(@(adb -s $serial emu avd name)[0])".Trim() }
    })
}

function Get-AdbTransportState([string]$Serial) {
    $devices = @(adb devices 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "Cannot query adb transport for ${Serial}: $($devices -join ' ')" }
    foreach ($line in $devices) {
        if ("$line" -match "^$([regex]::Escape($Serial))\s+(\S+)(?:\s|$)") { return $Matches[1] }
    }
    'missing'
}

function Test-SameInstant($Actual, $Recorded) {
    # Records may round-trip through JSON, where PowerShell 7 turns ISO strings into DateTime.
    if ($null -eq $Actual -or $null -eq $Recorded) { return $false }
    $r = if ($Recorded -is [datetime]) { $Recorded } else { [datetime]::Parse("$Recorded", $null, 'RoundtripKind') }
    ([datetime]$Actual).ToUniversalTime() -eq $r.ToUniversalTime()
}

function Save-OwnedEmulatorRecord($Emulator) {
    if ($Emulator -and $Emulator.RecordPath) {
        $Emulator | ConvertTo-Json | Set-Content -Encoding utf8 -LiteralPath $Emulator.RecordPath -ErrorAction Stop
    }
}

function New-EmulatorLauncher([string]$Avd, [int]$Port) {
    $launcher = [System.Diagnostics.Process]::new()
    $launcher.StartInfo.FileName = $script:EmulatorExe
    $launcher.StartInfo.Arguments = "-avd `"$Avd`" -port $Port -no-snapshot-load -no-snapshot-save"
    $launcher.StartInfo.WorkingDirectory = $PWD.ProviderPath
    $launcher.StartInfo.UseShellExecute = $true
    $launcher.StartInfo.WindowStyle = 'Hidden'
    $launcher
}

function Set-OwnedEmulatorLaunchIdentity($Emulator, $Launcher) {
    if ($Launcher.Id) {
        $Emulator.Pid = $Launcher.Id
        $Emulator.StartTime = $Launcher.StartTime.ToString('o')
    }
}

function Get-OwnedEmulatorProcess($Emulator) {
    $p = Get-Process -Id $Emulator.Pid -ErrorAction SilentlyContinue
    if ($p -and $p.ProcessName -eq 'emulator' -and (Test-SameInstant $p.StartTime $Emulator.StartTime)) { $p }
}

function Get-OwnedEmulatorChild($Emulator) {
    # The recorded qemu child, matched by PID, image name and creation time; never by parent PID alone.
    if (-not $Emulator.ChildPid) { return }
    $c = Get-CimInstance Win32_Process -Filter "ProcessId=$($Emulator.ChildPid)" -ErrorAction SilentlyContinue
    if ($c -and $c.Name -like 'qemu-system-*' -and (Test-SameInstant $c.CreationDate $Emulator.ChildStart)) { $c }
}

function Find-OwnedEmulatorChild($Emulator) {
    # Only while the launcher is alive: a child created after it started, with a qemu image name.
    # Parent PIDs are not cleared on exit and PIDs are reused, so the PPID match alone proves nothing.
    $launcher = Get-OwnedEmulatorProcess $Emulator
    if (-not $launcher) { return }
    @(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($Emulator.Pid)" -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -like 'qemu-system-*' -and $_.CreationDate -ge $launcher.StartTime })
}

function Register-OwnedEmulatorChild($Emulator) {
    if ($Emulator.ChildPid) { return }
    $children = @(Find-OwnedEmulatorChild $Emulator)
    if ($children.Count -eq 1) {
        $Emulator.ChildPid = $children[0].ProcessId
        $Emulator.ChildStart = $children[0].CreationDate.ToString('o')
        Save-OwnedEmulatorRecord $Emulator
    }
}

function Get-EmulatorPortListeners($Emulator) {
    @(Get-NetTCPConnection -LocalPort $Emulator.Port, ($Emulator.Port + 1) -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique)
}

function Test-OwnedEmulatorPorts($Emulator) {
    if (-not (Get-OwnedEmulatorProcess $Emulator)) { return $false }
    $allowed = @($Emulator.Pid)
    if ($Emulator.ChildPid) {
        if (-not (Get-OwnedEmulatorChild $Emulator)) { return $false }
        $allowed += $Emulator.ChildPid
    }
    foreach ($port in $Emulator.Port, ($Emulator.Port + 1)) {
        $owners = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty OwningProcess -Unique)
        if ($owners.Count -eq 0) { return $false }
        foreach ($o in $owners) { if ($allowed -notcontains $o) { return $false } }
    }
    $true
}

function Test-OwnedEmulator($Emulator) {
    if (-not (Test-OwnedEmulatorPorts $Emulator)) { return $false }
    $name = @(adb -s $Emulator.Serial emu avd name)
    $LASTEXITCODE -eq 0 -and $name.Count -gt 0 -and "$($name[0])".Trim() -ceq $Emulator.Avd
}

function Stop-OwnedEmulatorProcess($Emulator) {
    # Never touches the serial: stops only the recorded launcher/child pair, and reports what it could not prove.
    if (-not $Emulator) { return }
    # A failed record write must not prevent stopping an identified process or reporting what remains.
    $recordError = $null
    try { Register-OwnedEmulatorChild $Emulator } catch { $recordError = $_ }
    $child = Get-OwnedEmulatorChild $Emulator
    if ($child) { Stop-Process -Id $child.ProcessId -Force -ErrorAction SilentlyContinue }
    if (Get-OwnedEmulatorProcess $Emulator) { Stop-Process -Id $Emulator.Pid -Force -ErrorAction SilentlyContinue }
    Start-Sleep 2
    if (Get-OwnedEmulatorChild $Emulator) {
        Write-Warning "Owned qemu child $($Emulator.ChildPid) of $($Emulator.Serial) is still running after Stop-Process."
    }
    $left = @(Get-EmulatorPortListeners $Emulator)
    if ($left.Count -gt 0) {
        $what = if ($Emulator.ChildPid) { 'not the recorded child' } else { 'no qemu child was recorded, so it may be an orphan of this launch' }
        Write-Warning ("Ports $($Emulator.Port)/$($Emulator.Port + 1) still have listeners (PID $($left -join ', ')); " +
            "not stopped because ownership is unproven ($what). Report it; do not kill by name or serial.")
    }
    if ($recordError) { throw $recordError }
}

function Start-OwnedEmulator {
    # RecordPath: a file in this session's own files dir. The launch record is written there right after launch
    # and again once the qemu child is verified, so the owned processes stay stoppable if this shell is lost.
    param([Parameter(Mandatory)][string]$Avd, [Parameter(Mandatory)][string]$RecordPath, [int]$BootTimeoutSec = 300)
    $running = Get-RunningEmulators
    if ($running.Avd -ccontains $Avd) { throw "AVD $Avd is already running; choose an AVD that is not running." }
    $port = 5554
    while ($running.Serial -contains "emulator-$port" -or
           (Get-NetTCPConnection -LocalPort $port, ($port + 1) -State Listen -ErrorAction SilentlyContinue)) { $port += 2 }
    $emulator = [pscustomobject]@{
        Avd = $Avd; Port = $port; Serial = "emulator-$port"; Pid = $null; StartTime = $null
        ChildPid = $null; ChildStart = $null; RecordPath = $RecordPath
    }
    # Keep the process object before starting it so finally can recover the identity before the first save.
    $launcher = New-EmulatorLauncher $Avd $port
    $ok = $false
    try {
        if (-not $launcher.Start()) { throw "Could not start emulator process for AVD $Avd." }
        Set-OwnedEmulatorLaunchIdentity $emulator $launcher
        Save-OwnedEmulatorRecord $emulator
        $deadline = (Get-Date).AddSeconds($BootTimeoutSec)
        $fail = { param($why) throw "Emulator ownership not proven for $($emulator.Serial) ($why). Stopping only this session's recorded processes (see warnings). Retry Start-OwnedEmulator." }
        # Do not probe the new launch's serial until this session's process tree owns its ports.
        while ($true) {
            Register-OwnedEmulatorChild $emulator
            if (Test-OwnedEmulatorPorts $emulator) { break }
            if (-not (Get-OwnedEmulatorProcess $emulator)) { & $fail 'emulator process exited, e.g. AVD locked by another instance' }
            if ((Get-Date) -gt $deadline) { & $fail 'ports not owned before timeout' }
            Start-Sleep 2
        }
        $unauthorizedPolls = 0
        while ($true) {
            $state = Get-AdbTransportState $emulator.Serial
            # A single reading can be transient while adbd starts; require consecutive polls.
            if ($state -ceq 'unauthorized') { $unauthorizedPolls++ } else { $unauthorizedPolls = 0 }
            if ($unauthorizedPolls -ge 3 -or ($unauthorizedPolls -gt 0 -and (Get-Date) -gt $deadline)) {
                throw ("ADB transport unauthorized for $($emulator.Serial) (AVD $Avd); boot readiness is not proven. " +
                    "Fresh secure Play Store userdata requires one-time owner approval of 'Allow USB debugging?' " +
                    "after verifying the host key fingerprint. Prefer a known-authorized AVD that is not running. " +
                    "Do not automate Allow, disable adb authentication, or replace keys. " +
                    "This launch is being stopped using only its recorded processes; coordinate an owner-assisted setup before retrying.")
            }
            $boot = @('not queried (transport not ready)')
            if ($state -ceq 'device') {
                if (-not (Test-OwnedEmulatorPorts $emulator)) { & $fail 'ports no longer owned before boot probe' }
                $boot = @(adb -s $emulator.Serial shell getprop sys.boot_completed 2>&1)
                if ($LASTEXITCODE -eq 0 -and ($boot -join "`n").Trim() -ceq '1') { break }
            }
            if ((Get-Date) -gt $deadline) {
                throw "Emulator $($emulator.Serial) (AVD $Avd) boot timeout after ${BootTimeoutSec}s; last adb transport: $state; boot probe: $($boot -join ' '). Boot readiness is not proven."
            }
            Start-Sleep $(if ($unauthorizedPolls -gt 0) { 2 } else { 5 })
        }
        Register-OwnedEmulatorChild $emulator
        if (-not (Test-OwnedEmulator $emulator)) { throw "Emulator ownership check failed after boot for $($emulator.Serial); stopping only this session's recorded processes." }
        $ok = $true
        $emulator
    } finally {
        try {
            if (-not $ok) {
                if (-not $emulator.StartTime) { Set-OwnedEmulatorLaunchIdentity $emulator $launcher }
                # Keep the original failure; report a cleanup-time record error instead of replacing it.
                if ($emulator.StartTime) {
                    try { Stop-OwnedEmulatorProcess $emulator } catch { Write-Warning "Cleanup of $($emulator.Serial) reported: $($_.Exception.Message)" }
                }
            }
        } finally {
            $launcher.Dispose()
        }
    }
}

function Stop-OwnedEmulator($Emulator) {
    $named = Test-OwnedEmulator $Emulator
    if ($named -and (Test-OwnedEmulatorPorts $Emulator)) {
        adb -s $Emulator.Serial emu kill | Out-Null
        $p = Get-OwnedEmulatorProcess $Emulator
        if ($p) { $p.WaitForExit(60000) | Out-Null }
    } elseif ($named) {
        Write-Warning "Ports of $($Emulator.Serial) are no longer owned after the AVD-name check; skipping emu kill and stopping only the recorded processes."
    } elseif (-not (Get-OwnedEmulatorProcess $Emulator) -and (Get-OwnedEmulatorChild $Emulator)) {
        Write-Warning "Launcher $($Emulator.Pid) exited but its recorded qemu child $($Emulator.ChildPid) is still running; stopping that child only."
    }
    Stop-OwnedEmulatorProcess $Emulator
}
