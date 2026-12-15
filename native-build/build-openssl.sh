#!/usr/bin/env bash
set -euo pipefail
base="$(cd "$(dirname "$0")" && pwd)"
input="$base/../integration"
target="$base/ssl"
ndk="${1:?supply Android NDK path in WSL}"
scratch="$(mktemp -d /tmp/orbit-ssl.XXXXXXXX)"
echo "OpenSSL build: $scratch"
cd "$scratch"
echo "e828336126e9435ae3a2e066efc0b1c9126a3bfe253454d34d2571d998cac8c1  $input/openssl-3.5.10.tar.gz" | sha256sum --check
for package in "$input"/*18_18.1.3-1ubuntu1_amd64.deb "$input"/libclang-common-18-dev_18.1.3-1ubuntu1_amd64.deb; do
    name="$(dpkg-deb -f "$package" Package)"
    checksum="$(apt-cache show "$name=1:18.1.3-1ubuntu1" | awk '/^SHA256:/ && !seen++ {print $2}')"
    echo "$checksum  $package" | sha256sum --check
    dpkg-deb --extract "$package" "$scratch/llvm"
done
export LD_LIBRARY_PATH="$scratch/llvm/usr/lib/x86_64-linux-gnu"
export ANDROID_NDK_ROOT="$scratch/ndk"
bin="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$bin" "$scratch/headers/usr"
cp "$ndk/source.properties" "$ANDROID_NDK_ROOT/"
cp -r "$ndk/toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/include" "$scratch/headers/usr/"
ln -s "$scratch/llvm/usr/lib/llvm-18/bin/clang" "$bin/clang"
ln -s "$bin/clang" "$bin/aarch64-linux-android35-clang"
ln -s "$(command -v ar)" "$bin/llvm-ar"
export PATH="$bin:$PATH"
clang --version
tar xzf "$input/openssl-3.5.10.tar.gz"
cd openssl-openssl-3.5.10
./Configure android-arm64 -D__ANDROID_API__=35 no-shared no-tests no-module no-ui-console no-engine no-legacy -fPIC -O2 "--target=aarch64-linux-android35" "--sysroot=$scratch/headers" "-isystem$scratch/headers/usr/include/aarch64-linux-android" "--prefix=$scratch/installation"
make -j12 build_generated > "$scratch/generate.log" 2>&1 || { tail -25 "$scratch/generate.log"; exit 1; }
make -j12 libssl.a libcrypto.a > "$scratch/build.log" 2>&1 || { grep -m6 'error:' "$scratch/build.log"; tail -4 "$scratch/build.log"; exit 1; }
mkdir -p "$target/lib" "$target/include"
cp libssl.a libcrypto.a "$target/lib/"
cp -r include/openssl "$target/include/"
cp LICENSE.txt "$target/"
sha256sum "$target/lib/"*.a
