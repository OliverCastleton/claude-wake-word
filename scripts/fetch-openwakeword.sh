#!/bin/sh
# Optional: downloads the openWakeWord "Hey Jarvis" models before building.
# The keyword model is CC BY-NC-SA 4.0: personal, non-commercial use only.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
dir="$here/../app/src/main/assets/openwakeword"
base=https://github.com/dscripka/openWakeWord/releases/download/v0.5.1
mkdir -p "$dir"
curl -fL -o "$dir/melspectrogram.onnx" "$base/melspectrogram.onnx"
curl -fL -o "$dir/embedding_model.onnx" "$base/embedding_model.onnx"
curl -fL -o "$dir/wakeword.onnx" "$base/hey_jarvis_v0.1.onnx"
cd "$dir" && sha256sum -c "$here/openwakeword.sha256"
