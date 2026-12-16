#!/usr/bin/env bash
# Experimental native build; never replaces the certified AAR or publishes files.
set -euo pipefail
umask 077
[[ $# == 4 ]] || { echo 'Usage: build-native-no-tts.sh SHERPA_CHECKOUT ORT_ZIP NDK NEW_OUTPUT_DIR' >&2; exit 2; }
source_dir=$(realpath "$1")
ort_zip=$(realpath "$2")
ndk=$(realpath "$3")
out=$(realpath -m "$4")
commit=1cb484af5e69d3c7803c1eb0b3b5ab8041e0e911
ort_sha=defade26209f72cf4fa9769b18052c842833d6bef12924595d26f03b995548ca
native_sha=dc5e4c172b1be9e530c6a62ad8f1be3e0a911cabdee6195abf28dab72477e194
[[ -d "$source_dir/.git" && -f "$ort_zip" && -f "$ndk/source.properties" && -f "$ndk/build/cmake/android.toolchain.cmake" ]] || { echo 'Missing source, ZIP or NDK' >&2; exit 2; }
[[ "$out" != "$source_dir" && "$out" != "$source_dir/"* && ! -e "$out" ]] || { echo 'Output must be new and outside checkout' >&2; exit 2; }
[[ "$(git -C "$source_dir" rev-parse HEAD)" == "$commit" ]] || { echo 'Unexpected source commit' >&2; exit 2; }
[[ -z "$(git -C "$source_dir" status --porcelain --untracked-files=all)" && ! -e "$source_dir/build-android-arm64-v8a" ]] || { echo 'Use a clean disposable checkout' >&2; exit 2; }
[[ "$(sha256sum "$ort_zip" | cut -d ' ' -f1)" == "$ort_sha" ]] || { echo 'ORT ZIP mismatch' >&2; exit 2; }
for command in cmake make unzip readelf python3; do command -v "$command" >/dev/null; done
mkdir "$out"
unzip -q "$ort_zip" -d "$out/ort"
ort_lib="$out/ort/jni/arm64-v8a"
[[ "$(sha256sum "$ort_lib/libonnxruntime.so" | cut -d ' ' -f1)" == "$native_sha" ]]
[[ -d "$out/ort/headers" ]]
cp "$ndk/source.properties" "$out/ndk-source.properties"
(
  cd "$source_dir"
  env -u SHERPA_ONNX_ONNXRUNTIME_ROOT \
    BUILD_SHARED_LIBS=ON ANDROID_NDK="$ndk" \
    SHERPA_ONNX_ONNXRUNTIME_VERSION=1.27.1 \
    SHERPA_ONNXRUNTIME_LIB_DIR="$ort_lib" \
    SHERPA_ONNXRUNTIME_INCLUDE_DIR="$out/ort/headers" \
    SHERPA_ONNX_ENABLE_TTS=OFF SHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=ON \
    SHERPA_ONNX_ENABLE_BINARY=OFF SHERPA_ONNX_ENABLE_C_API=ON \
    SHERPA_ONNX_ENABLE_JNI=ON SHERPA_ONNX_ENABLE_RKNN=OFF \
    SHERPA_ONNX_ENABLE_QNN=OFF SHERPA_ONNX_ANDROID_PLATFORM=android-21 \
    bash build-android-arm64-v8a.sh
) 2>&1 | tee "$out/build.log"
cache="$source_dir/build-android-arm64-v8a/CMakeCache.txt"
grep -Fx 'SHERPA_ONNX_ENABLE_TTS:BOOL=OFF' "$cache"
cp "$cache" "$out/CMakeCache.txt"
libdir="$source_dir/build-android-arm64-v8a/install/lib"
mkdir "$out/native"
for lib in libonnxruntime.so libsherpa-onnx-c-api.so libsherpa-onnx-cxx-api.so libsherpa-onnx-jni.so; do
  test -s "$libdir/$lib"
  cp "$libdir/$lib" "$out/native/$lib"
  readelf -h -d "$out/native/$lib" > "$out/$lib.elf.txt"
  grep -Eq 'Machine:.*AArch64' "$out/$lib.elf.txt"
done
[[ "$(sha256sum "$out/native/libonnxruntime.so" | cut -d ' ' -f1)" == "$native_sha" ]]
(cd "$out/native" && sha256sum *.so) > "$out/native.sha256"
git -C "$source_dir" diff --exit-code HEAD --
printf '%s\n' "$commit" > "$out/source-commit.txt"
printf '%s\n' 'EXPERIMENTAL_NATIVE_ONLY; no APK, no regression result, no license approval.' > "$out/status.txt"
