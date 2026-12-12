# No emulator, adb server, process or network operation is used by these tests.
. "$PSScriptRoot\owned-emulator.ps1"
$script:EmulatorExe = 'TestDrive:\not-an-emulator.exe'

function adb { throw "Unexpected adb invocation: $args" }

Describe 'ADB transport classification' {
    It 'matches the exact serial in mixed device output' {
        Mock adb {
            $global:LASTEXITCODE = 0
            'List of devices attached'
            "emulator-55540`tunauthorized"
            "emulator-5554`tdevice product:sdk"
            "emulator-5556`toffline"
        }
        Get-AdbTransportState 'emulator-5554' | Should Be 'device'
        Get-AdbTransportState 'emulator-55540' | Should Be 'unauthorized'
        Get-AdbTransportState 'emulator-5556' | Should Be 'offline'
        Get-AdbTransportState 'emulator-5558' | Should Be 'missing'
    }

    It 'does not treat daemon messages or an empty device list as authorization' {
        Mock adb {
            $global:LASTEXITCODE = 0
            '* daemon started successfully'
            'List of devices attached'
            ''
        }
        Get-AdbTransportState 'emulator-5554' | Should Be 'missing'
    }

    It 'surfaces an adb inventory failure rather than a boot timeout' {
        Mock adb { $global:LASTEXITCODE = 1; 'adb: cannot connect to daemon' }
        { Get-AdbTransportState 'emulator-5554' } | Should Throw 'Cannot query adb transport'
    }
}

Describe 'Owned emulator boot diagnostics' {
    BeforeEach {
        $script:transportStates = @('device')
        $script:bootOutput = '1'
        $script:bootExitCode = 0
        $script:adbCalls = @()
        $script:cleanupCalls = @()
        $script:bootCalls = 0
        $script:clock = [datetime]'2026-12-12T10:00:00Z'
        $script:clockStepSec = 1
        $script:interruptLaunch = $false
        Mock Get-Date { $script:clock = $script:clock.AddSeconds($script:clockStepSec); $script:clock }
        Mock Get-RunningEmulators { @() }
        Mock Get-NetTCPConnection { @() }
        Mock New-EmulatorLauncher {
            $launcher = [pscustomobject]@{ Id = $null; StartTime = $null; Interrupted = $script:interruptLaunch }
            $launcher | Add-Member ScriptMethod Start {
                $this.Id = 1234
                $this.StartTime = [datetime]'2026-12-12T10:00:00Z'
                if ($this.Interrupted) { throw 'Interrupted after starting the launcher' }
                $true
            }
            $launcher | Add-Member ScriptMethod Dispose {}
            $launcher
        }
        Mock Save-OwnedEmulatorRecord {}
        Mock Register-OwnedEmulatorChild {}
        Mock Test-OwnedEmulatorPorts { $true }
        Mock Get-OwnedEmulatorProcess { [pscustomobject]@{ Id = 1234 } }
        Mock Test-OwnedEmulator { $true }
        Mock Stop-OwnedEmulatorProcess { $script:cleanupCalls += $Emulator }
        Mock Start-Sleep {}
        Mock adb {
            $script:adbCalls += ($args -join ' ')
            $global:LASTEXITCODE = 0
            if ($args[0] -eq 'devices') {
                $state = $script:transportStates[0]
                if ($script:transportStates.Count -gt 1) {
                    $script:transportStates = $script:transportStates[1..($script:transportStates.Count - 1)]
                }
                if ($state -ne 'missing') { "emulator-5554`t$state" }
            } elseif (($args -join ' ') -eq '-s emulator-5554 shell getprop sys.boot_completed') {
                $script:bootCalls++
                $global:LASTEXITCODE = $script:bootExitCode
                $script:bootOutput
            } else {
                throw "Unexpected adb command: $args"
            }
        }
    }

    It 'fails on persistent unauthorized without boot probing and cleans up only the launch record' {
        $script:transportStates = @('unauthorized')
        { Start-OwnedEmulator -Avd FreshPlayStore -RecordPath 'unused.json' -BootTimeoutSec 600 } |
            Should Throw 'ADB transport unauthorized'
        $script:bootCalls | Should Be 0
        $script:cleanupCalls.Count | Should Be 1
        $script:cleanupCalls[0].Pid | Should Be 1234
        $script:cleanupCalls[0].Avd | Should Be 'FreshPlayStore'
        ($script:adbCalls -join ',') | Should Be 'devices,devices,devices'
        Assert-MockCalled Start-Sleep -Times 2 -Exactly -Scope It
        Assert-MockCalled Test-OwnedEmulator -Times 0 -Exactly -Scope It
    }

    It 'treats a transient unauthorized reading followed by device as authorized' {
        $script:transportStates = @('unauthorized', 'unauthorized', 'device')
        $result = Start-OwnedEmulator -Avd Authorized -RecordPath 'unused.json'
        $result.Serial | Should Be 'emulator-5554'
        $script:bootCalls | Should Be 1
        $script:cleanupCalls.Count | Should Be 0
    }

    It 'reports unauthorized rather than a boot timeout when the deadline passes first' {
        $script:transportStates = @('unauthorized')
        { Start-OwnedEmulator -Avd FreshPlayStore -RecordPath 'unused.json' -BootTimeoutSec -1 } |
            Should Throw 'ADB transport unauthorized'
        ($script:adbCalls -join ',') | Should Be 'devices'
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'waits through missing and offline transports then checks boot and ownership' {
        $script:transportStates = @('missing', 'offline', 'device')
        $result = Start-OwnedEmulator -Avd Authorized -RecordPath 'unused.json'
        $result.Serial | Should Be 'emulator-5554'
        $script:bootCalls | Should Be 1
        $script:cleanupCalls.Count | Should Be 0
        Assert-MockCalled Start-Sleep -Times 2 -Exactly -Scope It
        Assert-MockCalled Test-OwnedEmulator -Times 1 -Exactly -Scope It
    }

    It 'reports offline as a boot timeout, not an authorization failure' {
        $script:transportStates = @('offline')
        { Start-OwnedEmulator -Avd Offline -RecordPath 'unused.json' -BootTimeoutSec -1 } |
            Should Throw 'last adb transport: offline'
        $script:bootCalls | Should Be 0
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'detects unauthorized after an initially offline transport' {
        $script:transportStates = @('offline', 'unauthorized')
        { Start-OwnedEmulator -Avd FreshPlayStore -RecordPath 'unused.json' } |
            Should Throw 'one-time owner approval'
        $script:bootCalls | Should Be 0
        $script:cleanupCalls.Count | Should Be 1
        Assert-MockCalled Start-Sleep -Times 3 -Exactly -Scope It
    }

    It 'cleans up the recorded launch if querying adb inventory fails' {
        Mock adb { $global:LASTEXITCODE = 1; 'adb: cannot connect to daemon' }
        { Start-OwnedEmulator -Avd UnavailableAdb -RecordPath 'unused.json' } |
            Should Throw 'Cannot query adb transport'
        $script:cleanupCalls.Count | Should Be 1
        Assert-MockCalled Test-OwnedEmulator -Times 0 -Exactly -Scope It
    }

    It 'does not accept a nonzero boot probe exit code even when output is 1' {
        $script:bootExitCode = 1
        { Start-OwnedEmulator -Avd FailedProbe -RecordPath 'unused.json' -BootTimeoutSec 1 } |
            Should Throw 'boot timeout'
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'does not accept a boot value containing 1 instead of exactly 1' {
        $script:bootOutput = '10'
        { Start-OwnedEmulator -Avd NotBooted -RecordPath 'unused.json' -BootTimeoutSec 1 } |
            Should Throw 'boot timeout'
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'cleans up if the final ownership check fails and never sends emu kill' {
        Mock Test-OwnedEmulator { $false }
        { Start-OwnedEmulator -Avd WrongName -RecordPath 'unused.json' } |
            Should Throw 'ownership check failed after boot'
        $script:cleanupCalls.Count | Should Be 1
        ($script:adbCalls -join ',') | Should Be 'devices,-s emulator-5554 shell getprop sys.boot_completed'
    }

    It 'sends no adb command when port ownership is not proven' {
        Mock Test-OwnedEmulatorPorts { $false }
        { Start-OwnedEmulator -Avd ForeignPorts -RecordPath 'unused.json' -BootTimeoutSec -1 } |
            Should Throw 'ports not owned'
        $script:adbCalls.Count | Should Be 0
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'skips the next boot probe if the ports are taken after an earlier probe' {
        $script:bootOutput = '0'
        Mock Test-OwnedEmulatorPorts { $script:bootCalls -eq 0 }
        $message = try { Start-OwnedEmulator -Avd LostPorts -RecordPath 'unused.json' -BootTimeoutSec 2 } catch { $_.Exception.Message }
        $message | Should Match 'ports no longer owned before boot probe'
        $message | Should Not Match 'No adb command was sent'
        $script:bootCalls | Should Be 1
        $script:cleanupCalls.Count | Should Be 1
    }

    It 'rejects an already-running AVD without starting or cleaning up a loser' {
        Mock Get-RunningEmulators { [pscustomobject]@{ Avd = 'Winner'; Serial = 'emulator-5554' } }
        { Start-OwnedEmulator -Avd Winner -RecordPath 'unused.json' } | Should Throw 'already running'
        Assert-MockCalled New-EmulatorLauncher -Times 0 -Exactly -Scope It
        $script:adbCalls.Count | Should Be 0
        $script:cleanupCalls.Count | Should Be 0
    }

    It 'recovers the started launcher identity if interrupted before the first save' {
        $script:interruptLaunch = $true
        { Start-OwnedEmulator -Avd Interrupted -RecordPath 'unused.json' } | Should Throw 'Interrupted after starting the launcher'
        Assert-MockCalled Save-OwnedEmulatorRecord -Times 0 -Exactly -Scope It
        $script:cleanupCalls.Count | Should Be 1
        $script:cleanupCalls[0].Pid | Should Be 1234
        $script:cleanupCalls[0].StartTime | Should Not BeNullOrEmpty
        $script:adbCalls.Count | Should Be 0
    }
}

Describe 'Owned emulator stop' {
    BeforeEach {
        $script:emu = [pscustomobject]@{ Serial = 'emulator-5554'; Pid = 1234; ChildPid = 1235 }
        Mock Test-OwnedEmulator { $true }
        Mock Test-OwnedEmulatorPorts { $true }
        Mock Get-OwnedEmulatorProcess {}
        Mock Get-OwnedEmulatorChild {}
        Mock Stop-OwnedEmulatorProcess {}
        Mock adb {}
    }

    It 'skips emu kill if the ports are no longer owned after the name check' {
        Mock Test-OwnedEmulatorPorts { $false }
        Mock Write-Warning {}
        Stop-OwnedEmulator $script:emu
        Assert-MockCalled adb -Times 0 -Exactly -Scope It
        Assert-MockCalled Write-Warning -Times 1 -Exactly -Scope It -ParameterFilter { $Message -like '*skipping emu kill*' }
        Assert-MockCalled Stop-OwnedEmulatorProcess -Times 1 -Exactly -Scope It -ParameterFilter { $Emulator -eq $script:emu }
    }

    It 'requests a graceful stop if the ports still belong to the launch' {
        Stop-OwnedEmulator $script:emu
        Assert-MockCalled adb -Times 1 -Exactly -Scope It -ParameterFilter { ($args -join ' ') -eq '-s emulator-5554 emu kill' }
        Assert-MockCalled Stop-OwnedEmulatorProcess -Times 1 -Exactly -Scope It -ParameterFilter { $Emulator -eq $script:emu }
    }
}

Describe 'Recorded-process cleanup' {
    It 'still stops the identified pair and reports listeners when saving a newly discovered child fails' {
        $emu = [pscustomobject]@{ Pid = 1234; ChildPid = 1235; Port = 5554; Serial = 'emulator-5554' }
        Mock Register-OwnedEmulatorChild { throw 'Cannot save record' }
        Mock Get-OwnedEmulatorProcess { [pscustomobject]@{ Id = 1234 } }
        Mock Get-OwnedEmulatorChild { [pscustomobject]@{ ProcessId = 1235 } }
        Mock Get-EmulatorPortListeners { 4321 }
        Mock Stop-Process {}
        Mock Start-Sleep {}
        Mock Write-Warning {}

        { Stop-OwnedEmulatorProcess $emu } | Should Throw 'Cannot save record'
        Assert-MockCalled Stop-Process -Times 2 -Exactly -Scope It
        Assert-MockCalled Stop-Process -Times 1 -Exactly -Scope It -ParameterFilter { $Id -eq 1234 }
        Assert-MockCalled Stop-Process -Times 1 -Exactly -Scope It -ParameterFilter { $Id -eq 1235 }
        Assert-MockCalled Write-Warning -Times 1 -Exactly -Scope It -ParameterFilter { $Message -like '*PID 4321*' }
    }

    It 'keeps the original start failure when cleanup cannot save the record' {
        Mock Get-RunningEmulators { @() }
        Mock Get-NetTCPConnection { @() }
        Mock New-EmulatorLauncher {
            $launcher = [pscustomobject]@{ Id = $null; StartTime = $null }
            $launcher | Add-Member ScriptMethod Start { $this.Id = 1234; $this.StartTime = [datetime]'2026-12-12T10:00:00Z'; $true }
            $launcher | Add-Member ScriptMethod Dispose {}
            $launcher
        }
        Mock Save-OwnedEmulatorRecord {}
        Mock Get-Date { [datetime]'2026-12-12T10:00:00Z' }
        Mock Register-OwnedEmulatorChild { throw 'Original start failure' }
        Mock Stop-OwnedEmulatorProcess { throw 'Cannot save record' }
        Mock Write-Warning {}

        { Start-OwnedEmulator -Avd SaveFails -RecordPath 'unused.json' } | Should Throw 'Original start failure'
        Assert-MockCalled Write-Warning -Times 1 -Exactly -Scope It -ParameterFilter { $Message -like '*Cannot save record*' }
    }
}
