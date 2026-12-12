# No emulator, adb server, process or network operation is used by these tests.
. "$PSScriptRoot\owned-emulator.ps1"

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
        Mock Get-Date { $script:clock = $script:clock.AddSeconds($script:clockStepSec); $script:clock }
        Mock Get-RunningEmulators { @() }
        Mock Get-NetTCPConnection { @() }
        Mock Start-Process { [pscustomobject]@{ Id = 1234; StartTime = [datetime]'2026-12-12T10:00:00Z' } }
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
}
