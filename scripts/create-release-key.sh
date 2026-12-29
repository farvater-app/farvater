#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077

if [[ $# != 1 || ! -t 0 || ! -t 2 ]]; then
    echo 'Run in a private terminal: scripts/create-release-key.sh /absolute/path/to/new-directory' >&2
    exit 2
fi
repo=$(cd -P -- "$(dirname -- "$0")/.." && pwd -P)
parent=$(cd -P -- "$(dirname -- "$1")" && pwd -P)
name=$(basename -- "$1")
if [[ "$1" != /* || "$parent/" == "$repo/"* || "$name" == . || "$name" == .. ]]; then
    echo 'Choose a new directory outside the repository on an encrypted volume.' >&2
    exit 2
fi
dir="$parent/$name"
mkdir -m 700 -- "$dir"
key="$dir/farvater.app.p12"
keytool -genkeypair -storetype PKCS12 -keystore "$key" -alias farvater.app \
    -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 15000 \
    -dname 'CN=Farvater Android Release, OU=farvater.app'
keytool -list -v -storetype PKCS12 -keystore "$key" -alias farvater.app
