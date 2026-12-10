#!/usr/bin/env bash
# Installs Rhubarb Lip Sync (MIT licence) into studio/vendor/rhubarb.
set -euo pipefail
cd "$(dirname "$0")/.."
V=1.14.0
[ -x vendor/rhubarb/rhubarb ] && { echo "rhubarb already installed"; exit 0; }
mkdir -p vendor
curl -fsSL -o vendor/rhubarb.zip "https://github.com/DanielSWolf/rhubarb-lip-sync/releases/download/v$V/Rhubarb-Lip-Sync-$V-Linux.zip"
rm -rf vendor/rhubarb && mkdir -p vendor/tmp && unzip -q vendor/rhubarb.zip -d vendor/tmp
mv vendor/tmp/Rhubarb-Lip-Sync-$V-Linux vendor/rhubarb && rm -rf vendor/tmp vendor/rhubarb.zip
chmod +x vendor/rhubarb/rhubarb
echo "installed vendor/rhubarb"
