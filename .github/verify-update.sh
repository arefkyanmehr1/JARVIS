#!/usr/bin/env bash
set -euo pipefail
tools=$(dirname "$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)")
cert=ee25dd646f1dc26f2b93669906a6214ffd396b62029486c40c38ea064bf551fd
id=com.aistudio.jarvis.smsai
last=0
for apk in "$@"; do
  sha256sum "$apk"
  signer=$("$tools/apksigner" verify --print-certs "$apk" | awk '/certificate SHA-256 digest:/ {print $NF}')
  meta=$("$tools/aapt2" dump badging "$apk" | sed -n '1p')
  echo "$signer $meta"
  [[ "$signer" == "$cert" && "$meta" == "package: name='$id' "* ]]
  code=$(echo "$meta" | cut -d"'" -f4)
  version=$(echo "$meta" | cut -d"'" -f6)
  [[ "$code" =~ ^[0-9]+$ && "$code" -gt "$last" && "$apk" == "JARVIS-v$version.apk" ]]
  last=$code
done
