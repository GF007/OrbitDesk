param([switch]$Install)
$ErrorActionPreference = 'Stop'
$avd = 'Pico_Emulator_6_3'
$app = 'com.orbitdesk.app'
$apk = Join-Path $PSScriptRoot 'dist\OrbitDesk-0.7.0-pico-arm64.apk'
if (Test-Path 'D:\PicoEnv\pico-home\6.3\emulator') {
    $env:PICO_HOME = 'D:\PicoEnv\pico-home'
    $env:PICO_EMULATOR_HOME = 'D:\PicoEnv\emulator'
    $env:ANDROID_AVD_HOME = Join-Path $HOME '.pico\avd'
}
$env:Path = "$env:LOCALAPPDATA\Android\Sdk\platform-tools;$env:Path"

function Get-OrbitEmulator([string]$id) {
    $options = if ($id) { @('--adb-device', $id) } else { @() }
    $state = (pico-cli emulator status @options --format json | ConvertFrom-Json).data
    if (!$state.adbOnline) { return $null }
    $chosen = $state.selectedCandidate
    if (!$chosen.isPico -or $state.guestProperties.roBootQemu -ne '1' -or $chosen.product -ne 'swan' -or !$state.adbDeviceId) {
        throw 'The active target is not the PICO Space emulator. No device was changed.'
    }
    if ($id -and $state.adbDeviceId -ne $id) { throw 'The emulator changed.' }
    return $state.adbDeviceId
}

$device = Get-OrbitEmulator
if (!$device) {
    $installed = (pico-cli emulator list --format json | ConvertFrom-Json).data.avds
    if ($installed.name -notcontains $avd) {throw "Missing emulator: $avd"}
    $boot = pico-cli emulator start --avd $avd --format json | ConvertFrom-Json
    if ($boot.tool_status -ne 'SUCCESS') { throw 'Emulator failed to start.' }
    $device = Get-OrbitEmulator
}
if (!$device) {throw 'Emulator not available.'}
for ($attempt = 0; $attempt -lt 45; $attempt++) {
    if ((adb -s $device shell getprop sys.boot_completed) -eq '1') {break}
    Start-Sleep -Seconds 2
}
if ($attempt -eq 45) {throw 'Emulator boot timeout.'}
if ((adb -s $device emu avd name | Select-Object -First 1) -ne $avd) {throw "Expected $avd."}
$installed = adb -s $device shell pm path $app
if ($Install -or !$installed) {
    if (!(Get-OrbitEmulator $device)) {throw 'Emulator not available.'}
    if ((Get-FileHash -LiteralPath $apk).Hash -ne '8AC0D790298852A1C6F9EC903C9FA2990C71C092A1D7B1C96D76E44941DCAC4C') {
        throw 'Unexpected preview package hash.'
    }
    $result = pico-cli app install $apk --device $device --replace --format json | ConvertFrom-Json
    if ($result.tool_status -ne 'SUCCESS') {throw 'APK install failed.'}
}
if (!(Get-OrbitEmulator $device)) {throw 'Emulator not available.'}
$launch = pico-cli app launch $app --activity .platform.LaunchActivity --device $device --format json | ConvertFrom-Json
if ($launch.tool_status -ne 'SUCCESS') {throw 'Launch failed.'}
Start-Sleep -Seconds 3
if (!(adb -s $device shell pidof $app)) { throw 'Application did not stay running.' }
Write-Output "Orbit Desk is running on $device. No connection was initiated by this script."
