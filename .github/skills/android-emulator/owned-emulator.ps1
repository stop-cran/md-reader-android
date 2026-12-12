# Emulator ownership helpers for the android-emulator skill (#12).
# Dot-source in every new shell: . .\.github\skills\android-emulator\owned-emulator.ps1
# An emulator is owned only when all hold: the emulator.exe this session started (PID + start time) is alive,
# it or its qemu child owns the console port and adb port of the serial, and `emu avd name` matches.

$script:EmulatorExe = "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe"

function Get-RunningEmulators {
    @(adb devices | Select-String '^(emulator-\d+)\s' | ForEach-Object {
        $serial = $_.Matches[0].Groups[1].Value
        [pscustomobject]@{ Serial = $serial; Avd = "$(@(adb -s $serial emu avd name)[0])".Trim() }
    })
}

function Get-OwnedEmulatorProcess($Emulator) {
    $p = Get-Process -Id $Emulator.Pid -ErrorAction SilentlyContinue
    if ($p -and $p.ProcessName -eq 'emulator' -and $p.StartTime.ToString('o') -eq $Emulator.StartTime) { $p }
}

function Test-OwnedEmulatorPorts($Emulator) {
    if (-not (Get-OwnedEmulatorProcess $Emulator)) { return $false }
    foreach ($port in $Emulator.Port, ($Emulator.Port + 1)) {
        $owners = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty OwningProcess -Unique)
        if ($owners.Count -eq 0) { return $false }
        foreach ($o in $owners) {
            if ($o -ne $Emulator.Pid -and
                (Get-CimInstance Win32_Process -Filter "ProcessId=$o").ParentProcessId -ne $Emulator.Pid) { return $false }
        }
    }
    $true
}

function Test-OwnedEmulator($Emulator) {
    if (-not (Test-OwnedEmulatorPorts $Emulator)) { return $false }
    $name = @(adb -s $Emulator.Serial emu avd name)
    $LASTEXITCODE -eq 0 -and $name.Count -gt 0 -and "$($name[0])".Trim() -ceq $Emulator.Avd
}

function Stop-OwnedEmulatorProcess($Emulator) {
    # Never touches the serial: stops only the processes this session started.
    if (-not (Get-OwnedEmulatorProcess $Emulator)) { return }
    Get-CimInstance Win32_Process -Filter "ParentProcessId=$($Emulator.Pid)" |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Stop-Process -Id $Emulator.Pid -Force -ErrorAction SilentlyContinue
}

function Start-OwnedEmulator {
    param([Parameter(Mandatory)][string]$Avd, [int]$BootTimeoutSec = 300)
    $running = Get-RunningEmulators
    if ($running.Avd -ccontains $Avd) { throw "AVD $Avd is already running; choose an AVD that is not running." }
    $port = 5554
    while ($running.Serial -contains "emulator-$port" -or
           (Get-NetTCPConnection -LocalPort $port, ($port + 1) -State Listen -ErrorAction SilentlyContinue)) { $port += 2 }
    $proc = Start-Process $script:EmulatorExe -WindowStyle Hidden -PassThru `
        -ArgumentList '-avd', $Avd, '-port', "$port", '-no-snapshot-load', '-no-snapshot-save'
    $emulator = [pscustomobject]@{
        Avd = $Avd; Port = $port; Serial = "emulator-$port"; Pid = $proc.Id; StartTime = $proc.StartTime.ToString('o')
    }
    $deadline = (Get-Date).AddSeconds($BootTimeoutSec)
    $abort = {
        param($why)
        Stop-OwnedEmulatorProcess $emulator
        throw "Emulator ownership not proven for $($emulator.Serial) ($why). No adb command was sent to it; retry Start-OwnedEmulator."
    }
    # No adb command reaches the serial until this session's process tree owns its ports.
    while (-not (Test-OwnedEmulatorPorts $emulator)) {
        if (-not (Get-OwnedEmulatorProcess $emulator)) { & $abort 'emulator process exited, e.g. AVD locked by another instance' }
        if ((Get-Date) -gt $deadline) { & $abort 'ports not owned before timeout' }
        Start-Sleep 2
    }
    do {
        if ((Get-Date) -gt $deadline) { & $abort 'boot timeout' }
        Start-Sleep 5
    } until ((adb -s $emulator.Serial shell getprop sys.boot_completed 2>$null) -match '1')
    if (-not (Test-OwnedEmulator $emulator)) { & $abort 'ownership check failed after boot' }
    $emulator
}

function Stop-OwnedEmulator($Emulator) {
    if (Test-OwnedEmulator $Emulator) {
        adb -s $Emulator.Serial emu kill | Out-Null
        $p = Get-OwnedEmulatorProcess $Emulator
        if ($p -and -not $p.WaitForExit(60000)) { Stop-OwnedEmulatorProcess $Emulator }
    } else {
        Stop-OwnedEmulatorProcess $Emulator
    }
}
