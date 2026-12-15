param(
    [switch]$RebuildSsl,
    [switch]$DisplayControl = $true,
    [string]$Ndk = (Join-Path $env:ANDROID_HOME 'ndk\27.2.12479018'),
    [string]$CMake = 'C:\Program Files\Microsoft Visual Studio\2022\Community\Common7\IDE\CommonExtensions\Microsoft\CMake\CMake\bin\cmake.exe',
    [string]$Ninja = 'C:\Program Files\Microsoft Visual Studio\2022\Community\Common7\IDE\CommonExtensions\Microsoft\CMake\Ninja\ninja.exe'
)
$ErrorActionPreference = 'Stop'
$work = Split-Path -Parent $PSScriptRoot
$integration = Join-Path $work 'integration'
$abi = 'arm64-v8a'
$rdpsrc = Join-Path $integration 'FreeRDP-3.34.2'
New-Item -ItemType Directory -Path $integration -Force | Out-Null
function Fetch([string]$file, [string]$url, [string]$checksum) {
    $path = Join-Path $integration $file
    if (!(Test-Path -LiteralPath $path)) {
        curl.exe -fLsS --retry 2 --max-time 240 -o $path $url
        if ($LASTEXITCODE) {throw "Download failed: $file"}
    }
    if ((Get-FileHash -LiteralPath $path).Hash -ne $checksum) {throw "Unexpected hash: $file"}
}
Fetch 'FreeRDP-3.34.2.tar.gz' 'https://codeload.github.com/FreeRDP/FreeRDP/tar.gz/refs/tags/3.34.2' '257B0A89562166ADC3E752A2425A4E26DEAD741F2EAED8AFEFB741C8F631D187'
if (!(Test-Path -LiteralPath "$rdpsrc\CMakeLists.txt")) {
    tar.exe -xf "$integration\FreeRDP-3.34.2.tar.gz" -C $integration
    if($LASTEXITCODE){throw 'FreeRDP extraction failed'}
}
if ($RebuildSsl -or !(Test-Path -LiteralPath "$PSScriptRoot\ssl\lib\libcrypto.a")) {
    Fetch 'openssl-3.5.10.tar.gz' 'https://codeload.github.com/openssl/openssl/tar.gz/refs/tags/openssl-3.5.10' 'E828336126E9435AE3A2E066EFC0B1C9126A3BFE253454D34D2571D998CAC8C1'
    $packages = wsl -d Ubuntu -e apt-get --print-uris download clang-18 libclang-cpp18 libclang-common-18-dev libllvm18
    if ($LASTEXITCODE) { throw 'The Ubuntu 24.04 WSL build requires the pinned LLVM 18 packages.' }
    foreach ($line in $packages) {
        if ($line -notmatch "^'https?://[^/]+/ubuntu/([^']+)' .+ SHA512:([a-f0-9]+)$") { continue }
        $relative = $Matches[1]
        $expected = $Matches[2]
        $deb = Join-Path $integration (Split-Path -Leaf $relative)
        foreach ($mirror in 'https://archive.ubuntu.com/ubuntu','https://mirrors.tuna.tsinghua.edu.cn/ubuntu') {
            if ((Test-Path -LiteralPath $deb) -and (Get-FileHash -LiteralPath $deb -Algorithm SHA512).Hash -eq $expected) {break}
            curl.exe --connect-timeout 8 --max-time 120 -fsSL -o $deb "$mirror/$relative"
        }
        if (!(Test-Path -LiteralPath $deb) -or (Get-FileHash -LiteralPath $deb -Algorithm SHA512).Hash -ne $expected) { throw "Bad package: $relative" }
    }
    $wslNdk = wsl -d Ubuntu -e wslpath -a -u ($Ndk.Replace('\','/'))
    $script = wsl -d Ubuntu -e wslpath -a -u ($PSScriptRoot.Replace('\','/') + '/build-openssl.sh')
    wsl -d Ubuntu -e bash $script $wslNdk
    if ($LASTEXITCODE) {throw 'OpenSSL build failed'}
}
$ErrorActionPreference = 'Stop'
$ssl="$work\native-build\ssl"
$suffix = if ($DisplayControl) { '-display' } else { '' }
$build = Join-Path $work "native-build\build-$abi$suffix"
$prefix = Join-Path $work "native-build\out\$abi$suffix"
$opts = @('-G','Ninja',"-DCMAKE_MAKE_PROGRAM=$ninja","-DCMAKE_TOOLCHAIN_FILE=$ndk\build\cmake\android.toolchain.cmake","-DANDROID_ABI=$abi",'-DANDROID_PLATFORM=android-35','-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON','-DCMAKE_BUILD_TYPE=Release',"-DCMAKE_INSTALL_PREFIX=$prefix",'-DCMAKE_INSTALL_LIBDIR=lib','-DBUILD_SHARED_LIBS=OFF','-DWITH_LTO=OFF', '-DCMAKE_POSITION_INDEPENDENT_CODE=ON',"-DOPENSSL_INCLUDE_DIR=$ssl\include","-DOPENSSL_CRYPTO_LIBRARY=$ssl\lib\libcrypto.a","-DOPENSSL_SSL_LIBRARY=$ssl\lib\libssl.a",'-DOPENSSL_USE_STATIC_LIBS=TRUE','-DWITH_INTERNAL_MD4=ON','-DWITH_INTERNAL_RC4=ON','-DWITH_JSON_DISABLED=ON')
$opts += @("SERVER","SAMPLE","CLIENT","SWSCALE","FFMPEG","OPENH264","X11","WAYLAND","PULSE","ALSA","GSSAPI","KRB5","CUPS","MANPAGES","WINPR_TOOLS","AAD","URIPARSER","SMARTCARD_EMULATE","PCSC","SDL","CAIRO","DOCS","PROXY","RDTK","WEBVIEW","OPENCL","MEDIACODEC","OSS","OPUS","ZMQ","FDKAAC","USB","CJSON_REQUIRED","JPEG","PNG","WEBP") | ForEach-Object { "-DWITH_$_=OFF" }
if ($DisplayControl) {
    $opts += @('-DWITH_CHANNELS=ON','-DWITH_CLIENT_CHANNELS=ON','-DWITH_SERVER_CHANNELS=OFF',
        '-DCHANNEL_DRDYNVC=ON','-DCHANNEL_DRDYNVC_CLIENT=ON','-DCHANNEL_DRDYNVC_SERVER=OFF',
        '-DCHANNEL_DISP=ON','-DCHANNEL_DISP_CLIENT=ON','-DCHANNEL_DISP_SERVER=OFF')
    $channelNames = Get-ChildItem -LiteralPath (Join-Path $rdpsrc 'channels') -Directory |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'ChannelOptions.cmake') } |
        ForEach-Object { $_.Name.ToUpperInvariant() }
    foreach ($channelName in $channelNames) {
        if ($channelName -notin @('DRDYNVC','DISP')) {
            $opts += "-DCHANNEL_${channelName}=OFF"
            $opts += "-DCHANNEL_${channelName}_CLIENT=OFF"
            $opts += "-DCHANNEL_${channelName}_SERVER=OFF"
        }
    }
} else {
    $opts += '-DWITH_CHANNELS=OFF'
}
& $cmake -S "$rdpsrc" -B "$build" @opts 2>&1 | Tee-Object "$integration\$abi-config.log" | Select-Object -Last 32
if($LASTEXITCODE){ throw "CMake configure failed" }
& $cmake --build "$build" --target install --parallel 14 2>&1 | Tee-Object "$integration\$abi-build.log" | Select-Object -Last 10
if($LASTEXITCODE){throw "FreeRDP build failed"}
& "$work\Link-Rdp.ps1" -Prefix $prefix -OpenSSL $ssl -Ndk $Ndk -Abi $abi
$licenses = "$work\OrbitDesk\app\src\main\assets\licenses"
New-Item -ItemType Directory -Path $licenses -Force | Out-Null
Copy-Item -LiteralPath "$rdpsrc\LICENSE" -Destination "$licenses\FreeRDP-WinPR.txt"
Copy-Item -LiteralPath "$ssl\LICENSE.txt" -Destination "$licenses\OpenSSL.txt"
