#!/usr/bin/env bash
set -euo pipefail

missing=()
for name in STOKY_KEYSTORE_BASE64 STOKY_KEYSTORE_PASSWORD STOKY_KEY_ALIAS STOKY_KEY_PASSWORD; do
  if [[ -z "${!name:-}" ]]; then missing+=("$name"); fi
done
if ((${#missing[@]})); then
  printf 'Release dihentikan: GitHub Actions Secrets belum lengkap (%s). Tidak ada APK debug yang akan dipublikasikan sebagai Release.\n' "$(IFS=', '; echo "${missing[*]}")" >&2
  exit 2
fi
: "${RUNNER_TEMP:?RUNNER_TEMP tidak tersedia}"
: "${GITHUB_ENV:?GITHUB_ENV tidak tersedia}"

keystore="$RUNNER_TEMP/stoky-release-upload.jks"
printf '%s' "$STOKY_KEYSTORE_BASE64" | base64 --decode > "$keystore"
chmod 600 "$keystore"
if [[ ! -s "$keystore" ]]; then
  echo 'Release dihentikan: berkas keystore kosong/tidak valid.' >&2
  exit 3
fi
if ! keytool -list -keystore "$keystore" -storepass:env STOKY_KEYSTORE_PASSWORD -alias "$STOKY_KEY_ALIAS" >/dev/null 2>&1; then
  echo 'Release dihentikan: keystore, password, atau alias tidak cocok.' >&2
  rm -f "$keystore"
  exit 4
fi
printf 'STOKY_KEYSTORE_FILE=%s\n' "$keystore" >> "$GITHUB_ENV"
echo 'Release signing key siap; isi rahasia tidak ditampilkan.'
