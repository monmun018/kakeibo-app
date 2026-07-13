#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
output_dir="$(mktemp -d)"
test_ip="192.0.2.10"
trap 'rm -rf "$output_dir"' EXIT

"$repo_root/deploy/nginx/generate-ip-cert.sh" "$test_ip" "$output_dir"

openssl x509 -in "$output_dir/ca.crt" -noout -text \
  | grep -F "CA:TRUE" >/dev/null
openssl x509 -in "$output_dir/server.crt" -noout -text \
  | grep -F "IP Address:$test_ip" >/dev/null
openssl verify -CAfile "$output_dir/ca.crt" "$output_dir/server.crt" \
  | grep -F "server.crt: OK" >/dev/null

if stat -c '%a' "$output_dir/server.key" >/dev/null 2>&1; then
  key_mode="$(stat -c '%a' "$output_dir/server.key")"
else
  key_mode="$(stat -f '%Lp' "$output_dir/server.key")"
fi
test "$key_mode" = "600"

if "$repo_root/deploy/nginx/generate-ip-cert.sh" "$test_ip" "$output_dir" 2>/dev/null; then
  echo "generator must refuse to overwrite existing keys" >&2
  exit 1
fi
