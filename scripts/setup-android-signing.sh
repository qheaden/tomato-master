#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077

if [[ $# != 1 || ! $1 =~ ^[[:alnum:]_.-]+/[[:alnum:]_.-]+$ ]]; then
  printf 'Usage: bash %s OWNER/REPO\n' "$0" >&2
  exit 1
fi

for command in keytool gh base64; do
  if ! command -v "$command" >/dev/null; then
    printf 'Required command not found: %s\n' "$command" >&2
    exit 1
  fi
done

repo="$1"
key_alias=tomato-master
keystore_dir="$HOME/.local/share/tomato-master"
keystore="$keystore_dir/release.p12"

remote_keystore="$(gh secret list --repo "$repo" --json name \
  --jq '.[] | select(.name == "ANDROID_KEYSTORE_BASE64") | .name')"

if [[ -n "$remote_keystore" && ! -f "$keystore" ]]; then
  printf '%s already has an Android keystore secret. Restore its original keystore to %s before rerunning.\n' \
    "$repo" "$keystore" >&2
  exit 1
fi

if [[ -f "$keystore" ]]; then
  printf 'Using existing keystore: %s\n' "$keystore"
else
  printf 'Creating a new signing keystore at %s\n' "$keystore"
fi
printf 'Destination: GitHub Actions secrets for %s\n' "$repo"
if [[ -n "$remote_keystore" ]]; then
  IFS= read -r -p 'Replace the existing signing secrets with this keystore? [y/N] ' answer </dev/tty
  [[ "$answer" == y || "$answer" == Y ]] || exit 1
fi

IFS= read -r -s -p 'Keystore password: ' password </dev/tty
printf '\n' >&2

if [[ -f "$keystore" ]]; then
  KEYSTORE_PASSWORD="$password" keytool -list -storetype PKCS12 \
    -keystore "$keystore" -alias "$key_alias" -storepass:env KEYSTORE_PASSWORD >/dev/null
else
  IFS= read -r -s -p 'Confirm keystore password: ' confirmation </dev/tty
  printf '\n' >&2
  if [[ "$password" != "$confirmation" ]]; then
    printf 'Passwords do not match.\n' >&2
    exit 1
  fi
  unset confirmation

  mkdir -p "$keystore_dir"
  temp_dir="$(mktemp -d "$keystore_dir/.setup.XXXXXXXX")"
  trap 'rm -f -- "$temp_dir/release.p12"; rmdir -- "$temp_dir"' EXIT
  KEYSTORE_PASSWORD="$password" keytool -genkeypair -storetype PKCS12 \
    -keystore "$temp_dir/release.p12" -alias "$key_alias" -storepass:env KEYSTORE_PASSWORD \
    -dname 'CN=Tomato Master Android Release' -keyalg RSA -keysize 3072 -validity 10000
  # Publish the completed keystore locally without overwriting an existing key.
  ln -- "$temp_dir/release.p12" "$keystore"
fi

# Keep the keystore on disk if any upload fails so a rerun uses the same key.
printf '%s' "$password" | gh secret set ANDROID_KEYSTORE_PASSWORD --repo "$repo"
printf '%s' "$password" | gh secret set ANDROID_KEY_PASSWORD --repo "$repo"
unset password
gh secret set ANDROID_KEY_ALIAS --repo "$repo" --body "$key_alias"
base64 < "$keystore" | tr -d '\n' | gh secret set ANDROID_KEYSTORE_BASE64 --repo "$repo"

printf 'Signing secrets configured for %s. Back up %s and its password securely.\n' "$repo" "$keystore"
