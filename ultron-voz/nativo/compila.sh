#!/bin/bash
# Compila llama.cpp para el cel. Solo hace falta si cambias cerebro7b.cpp. Salen dos motores en app/src/main/jniLibs/arm64-v8a:
#   libcerebro7b.so         con dotprod y fp16: los trae el Snapdragon 695 (y casi todos los de gama media desde 2018)
#   libcerebro7b_basico.so  para procesadores viejitos o de gama baja (Cortex-A53). Más lento, pero no se cierra.
# Cerebro7B escoge cuál abre según el procesador. Para hacer solo uno: ./compila.sh basico
set -e
cd "$(dirname "$0")"
NDK=${NDK:?ruta al NDK r28c}
LLAMA=${LLAMA:?carpeta vendor/llama.cpp de llama_cpp_python 0.3.38 en pypi.org}
O=${O:-$(mktemp -d)}
S=../app/src/main/jniLibs/arm64-v8a
mkdir -p $S
hazlo() {  # nombre, procesador
  cmake -S . -B "$O/$1" -G Ninja -DCMAKE_BUILD_TYPE=Release -DLLAMA="$LLAMA" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static -DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=$2 > "$O/$1.log"
  cmake --build "$O/$1" --target cerebro7b >> "$O/$1.log"
  cp "$O/$1/libcerebro7b.so" "$S/$1.so"
  echo "Motor listo: $1, $(stat -c %s "$S/$1.so") bytes"
}
[ "$1" = basico ] || hazlo libcerebro7b armv8.2-a+dotprod+fp16
[ "$1" = nuevo ] || hazlo libcerebro7b_basico armv8-a
