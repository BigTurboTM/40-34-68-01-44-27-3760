#!/usr/bin/env bash
# Downloads the speech model into a folder, unless it is already there. Usage: fetch.sh <folder>
#
# - Parakeet TDT 0.6B v2 by NVIDIA (CC BY 4.0), converted to ONNX and made smaller by the sherpa-onnx project
# - Silero VAD (MIT), which tells voices from other sounds
set -euo pipefail

folder="$1"
parakeet=https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3
silero=https://huggingface.co/onnx-community/silero-vad/resolve/e71cae966052b992a7eca6b17738916ce0eca4ec/onnx

mkdir -p "$folder"

fetch() {
    local name="$1" url="$2" sum="$3"
    if ! sha256sum --check --status <<< "$sum  $folder/$name" 2> /dev/null; then
        curl --fail --silent --show-error --location --retry 8 --retry-all-errors --output "$folder/$name" "$url"
        sha256sum --check --quiet <<< "$sum  $folder/$name"
    fi
}

fetch encoder.int8.onnx "$parakeet/encoder.int8.onnx" 928beda4b0aeebed5f577a60d7047a798228073fc3d32782ed3e7526f5760353
fetch decoder.int8.onnx "$parakeet/decoder.int8.onnx" 4d097bae3bac5c96018d5293ba39f1b657296102b142affda40378f38b020f41
fetch joiner.int8.onnx "$parakeet/joiner.int8.onnx" 77a29f3e5ac7d37074e0af465391b80f314015d5b97f0f90c6c7767f1d56f428
fetch tokens.txt "$parakeet/tokens.txt" ec182b70dd42113aff6c5372c75cac58c952443eb22322f57bbd7f53977d497d
fetch silero_vad.onnx "$silero/model.onnx" a4a068cd6cf1ea8355b84327595838ca748ec29a25bc91fc82e6c299ccdc5808
