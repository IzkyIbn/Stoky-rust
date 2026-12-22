#!/usr/bin/env bash
# Check that all app-owned launcher icon resources survived APK packaging/resource shrinking.
set -euo pipefail
RESOURCES_FILE="${1:-}"
PACKAGE_NAME="${2:-com.stoky.kyy}"
if [[ -z "$RESOURCES_FILE" || ! -s "$RESOURCES_FILE" ]]; then
  echo "Pemakaian: $0 <file-aapt-dump-resources> [package]" >&2
  exit 2
fi
if [[ ! "$PACKAGE_NAME" =~ ^[A-Za-z0-9_.]+$ ]]; then
  echo "Gagal: nama package tidak valid." >&2
  exit 2
fi
required=(
  'mipmap/ic_launcher'
  'mipmap/ic_launcher_round'
  'drawable/ic_launcher_foreground'
  'drawable/ic_launcher_monochrome'
  'color/ic_launcher_background'
)
for resource in "${required[@]}"; do
  if ! grep -Fq "${PACKAGE_NAME}:${resource}:" "$RESOURCES_FILE"; then
    echo "Gagal: resource ikon APK tidak terpaket: ${PACKAGE_NAME}:${resource}" >&2
    exit 1
  fi
done
echo "PASS: resource launcher adaptive, round, foreground, monochrome, dan background terpaket."
