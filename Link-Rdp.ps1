param(
    [ValidateSet('arm64-v8a','x86_64')][string]$Abi = 'arm64-v8a',
    [string]$Prefix = (Join-Path $PSScriptRoot "native-build\out\$Abi-display"),
    [string]$OpenSSL = (Join-Path $PSScriptRoot 'native-build\ssl'),
    [string]$Ndk = (Join-Path $env:ANDROID_HOME 'ndk\27.2.12479018')
)
$ErrorActionPreference = 'Stop'
$prefixPath = (Resolve-Path -LiteralPath $Prefix).Path
$libraryPath = Join-Path $prefixPath 'lib'
$bin = Join-Path $Ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$target = if ($Abi -eq 'arm64-v8a') {'aarch64-linux-android35'} else {'x86_64-linux-android35'}
$destination = Join-Path $PSScriptRoot "OrbitDesk\app\src\main\jniLibs\$Abi"
$build = Join-Path $PSScriptRoot "OrbitDesk\app\build\native\$Abi"
New-Item -Path $build -ItemType Directory -Force | Out-Null
$binary = Join-Path $build 'liborbitrdp.so'
$sslRoot = (Resolve-Path -LiteralPath $OpenSSL).Path
$sslLib = @("$sslRoot\lib", "$sslRoot\$Abi", $sslRoot) | Where-Object { Test-Path -LiteralPath (Join-Path $_ 'libssl.a') } | Select-Object -First 1
if (!$sslLib) {throw 'Provide a matching static OpenSSL installation or directory with ABI subdirectories.'}
$libNames = @('freerdp-client3','freerdp3','winpr3')
$archives = foreach ($libName in $libNames) {
    $file = Join-Path $libraryPath "lib$libName.a"
    if (Test-Path -LiteralPath $file) { $file }
    elseif ($libName -ne 'freerdp-client3') { throw "Missing library: $file" }
}
$source = Join-Path $PSScriptRoot 'bridge\rdp.c'
& "$bin\clang.exe" "--target=$target" -std=gnu11 -Wall -Wextra -Werror=implicit-function-declaration -fPIC -O2 -fvisibility=hidden -ffunction-sections -fdata-sections -fstack-protector-strong -D_FORTIFY_SOURCE=2 -shared "-I$prefixPath\include\freerdp3" "-I$prefixPath\include\winpr3" "-I$sslRoot\include" $source '-Wl,-soname,liborbitrdp.so' '-Wl,-z,relro,-z,now,-z,noexecstack' '-Wl,-z,max-page-size=16384,-z,common-page-size=16384' "-Wl,--version-script=$PSScriptRoot\bridge\exports.map" '-Wl,-u,JNI_OnLoad,--gc-sections,--no-undefined' '-Wl,--start-group' @archives "$sslLib\libssl.a" "$sslLib\libcrypto.a" '-Wl,--end-group' -landroid -ljnigraphics -llog -latomic -lz -lm -ldl -o $binary
if ($LASTEXITCODE) { throw 'RDP JNI link failed' }
$symbolsPath = Join-Path $build 'liborbitrdp.debug.so'
Copy-Item -LiteralPath $binary -Destination $symbolsPath -Force
& "$bin\llvm-strip.exe" --strip-unneeded $binary
if ($LASTEXITCODE) { throw 'RDP JNI strip failed' }
$headers = & "$bin\llvm-readelf.exe" -hlWd $binary
$segments = $headers | Where-Object { $_ -match '^\s*LOAD\s' }
if (!$segments -or ($segments | Where-Object { $_ -notmatch '0x4000\s*$' })) { throw 'Unexpected ELF alignment' }
$headers | Select-String 'Machine:|NEEDED|SONAME'
$symbols = & "$bin\llvm-nm.exe" -D --defined-only $binary
$requiredSymbols = @(
    'Java_com_orbitdesk_app_NativeRdp_run',
    'Java_com_orbitdesk_app_NativeRdp_resize',
    'Java_com_orbitdesk_app_NativeRdp_stop',
    'Java_com_orbitdesk_app_NativeRdp_pointer',
    'Java_com_orbitdesk_app_NativeRdp_key',
    'Java_com_orbitdesk_app_NativeRdp_unicode',
    ' T JNI_OnLoad'
)
foreach ($symbol in $requiredSymbols) {
    if (!$symbols -or !($symbols -match [regex]::Escape($symbol))) { throw "Missing JNI entry point: $symbol" }
}
New-Item -Path $destination -ItemType Directory -Force | Out-Null
Copy-Item -LiteralPath $binary -Destination $destination -Force
Get-FileHash -LiteralPath $binary | Format-List Algorithm, Hash
