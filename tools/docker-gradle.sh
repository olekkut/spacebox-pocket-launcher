#!/bin/bash
# Runs Gradle in a Debian container: for a host where Gradle can't run (its daemon's loopback blocked), or without
# the Android SDK. The SDK and Gradle's caches live in volumes, so the second run starts at once.
#   docker run --rm -v "<repo>:/src" -v sbpocket-sdk:/sdk -v sbpocket-gradle:/root/.gradle debian:trixie \
#       bash /src/tools/docker-gradle.sh :app:assembleDebug
# Faster: the tools baked into an image (tools/docker/Dockerfile), and the build folder kept in a volume, so a rebuild
# compiles only what changed (Kotlin, the X server's C) instead of everything:
#   docker build -t sbpocket-build tools/docker
#   docker run --rm -v "<repo>:/src" -v sbpocket-sdk:/sdk -v sbpocket-gradle:/root/.gradle -v sbpocket-build:/build \
#       sbpocket-build bash /src/tools/docker-gradle.sh :app:assembleDebug
# One build at a time per build volume: two at once would write the same folder.
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
if ! command -v javac > /dev/null || ! command -v rsync > /dev/null; then
    apt-get update -qq
    apt-get install -y -qq --no-install-recommends openjdk-21-jdk-headless unzip curl ca-certificates git patch \
        python3 file make bison gcc libc6-dev xz-utils rsync > /dev/null
fi
SDK=/sdk
if [ ! -x $SDK/cmdline-tools/latest/bin/sdkmanager ]; then
    curl -sSL -o /tmp/clt.zip https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
    mkdir -p $SDK/cmdline-tools
    unzip -q /tmp/clt.zip -d $SDK/cmdline-tools
    mv $SDK/cmdline-tools/cmdline-tools $SDK/cmdline-tools/latest
fi
PACKAGES=("platforms;android-36" "platforms;android-34" "build-tools;36.0.0" "cmake;3.22.1")
# sdkmanager takes ~20 s even with everything there: only when something is missing.
if [ ! -d $SDK/platforms/android-36 ] || [ ! -d $SDK/platforms/android-34 ] || [ ! -d $SDK/build-tools/36.0.0 ] \
        || [ ! -d $SDK/cmake/3.22.1 ]; then
    yes | $SDK/cmdline-tools/latest/bin/sdkmanager --licenses > /dev/null || true
    $SDK/cmdline-tools/latest/bin/sdkmanager "${PACKAGES[@]}" > /dev/null
fi
# The NDK by hand: sdkmanager's own unzip fails on its symlinks (shader-tools/.../libc++.so).
NDK=$SDK/ndk/29.0.14206865
if [ ! -f $NDK/source.properties ]; then
    rm -rf $NDK $SDK/ndk/android-ndk-r29
    curl -sSL -o /tmp/ndk.zip https://dl.google.com/android/repository/android-ndk-r29-linux.zip
    mkdir -p $SDK/ndk
    unzip -q /tmp/ndk.zip -d $SDK/ndk
    mv $SDK/ndk/android-ndk-r29 $NDK
    rm /tmp/ndk.zip
fi
grep Pkg.Revision $NDK/source.properties
export ANDROID_HOME=$SDK
git config --global --add safe.directory '*'
# Built from a copy in the container: Gradle watching a Windows folder shared into Docker (with Mesa's and glibc's
# trees in it) brought Docker's engine down. The runtime's sources stay out: the APK takes only runtime/out/apk.
# rsync keeps what's unchanged as it was (times too), so with /build in a volume Gradle and CMake pick up their last
# build; excluded paths, the build outputs among them, are neither copied nor deleted.
B=/build
mkdir -p $B
rsync -a --delete \
    --exclude=/runtime/mesa/src --exclude=/runtime/glibc/src --exclude=/runtime/sdl/src \
    --exclude=/runtime/hybris/libhybris --exclude=/runtime/hybris/android-headers \
    --exclude=/runtime/hybris/vulkan-extensionlayer --exclude=/runtime/gles/src --exclude=/runtime/gles/drivers \
    --exclude=/.git/modules/runtime --exclude=/.gradle --exclude=/build-out --exclude=/local.properties \
    --exclude=/app/build --exclude=/app/.cxx --exclude=/third_party/termux-x11/lorie/build \
    --exclude=/third_party/termux-x11/lorie/.cxx --exclude=/third_party/termux-x11/shell-loader/stub/build \
    --exclude=/third_party/shell-loader-parent/build \
    --exclude=/runtime/out/glibc --exclude=/runtime/out/mesa --exclude=/runtime/out/sdl \
    --exclude=/runtime/out/programs --exclude=/runtime/out/hybris --exclude=/runtime/out/gles \
    --exclude=/runtime/out/runtime --exclude=/runtime/out/runtime.tar.xz \
    --exclude='/runtime/out-*.log' /src/ $B/
cd $B
echo "sdk.dir=$SDK" > local.properties
status=0
./gradlew --no-daemon --no-watch-fs "${@:-:app:assembleDebug}" 2>&1 | tee /tmp/gradle.log || status=$?
# A build killed midway (Docker's engine going down) can leave Gradle's or CMake's state in the kept folder broken
# (empty files): once more without it.
if [ $status -ne 0 ] && grep -q -E "Gradle could not start your build|EOFException: End of input|Unexpected lock protocol" \
        /tmp/gradle.log; then
    echo "Gradle's or CMake's state in $B is broken (a build killed midway?): once more without it"
    rm -rf .gradle app/.cxx third_party/termux-x11/lorie/.cxx
    status=0
    ./gradlew --no-daemon --no-watch-fs "${@:-:app:assembleDebug}" || status=$?
fi
mkdir -p /src/build-out
rm -rf /src/build-out/*
cp -r app/build/outputs/apk /src/build-out/ 2>/dev/null || true
cp -r app/build/outputs/mapping /src/build-out/ 2>/dev/null || true   # R8's map, to read a release build's stack traces
cp -r app/build/reports/tests /src/build-out/ 2>/dev/null || true
exit $status
