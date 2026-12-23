#!/bin/bash
# Compila llama.cpp para el cel: app/src/main/jniLibs/arm64-v8a/libcerebro7b.so. Solo hace falta si cambias cerebro7b.cpp.
# dotprod y fp16: los trae el Snapdragon 695 (y casi todos desde 2018). Si no, Cerebro7B dice que ese cel no puede.
set -e
cd "$(dirname "$0")"
NDK=${NDK:?ruta al NDK r28c}
LLAMA=${LLAMA:?carpeta vendor/llama.cpp de llama_cpp_python 0.3.38 en pypi.org}
O=${O:-$(mktemp -d)}
cmake -S . -B "$O" -G Ninja -DCMAKE_BUILD_TYPE=Release -DLLAMA="$LLAMA" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static -DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16 > "$O.log"
cmake --build "$O" --target cerebro7b >> "$O.log"
mkdir -p ../app/src/main/jniLibs/arm64-v8a
cp "$O/libcerebro7b.so" ../app/src/main/jniLibs/arm64-v8a/
echo "Motor listo: $(stat -c %s ../app/src/main/jniLibs/arm64-v8a/libcerebro7b.so) bytes"
