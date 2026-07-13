#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -ne 2 ]; then
  echo "usage: $0 <ip-address> <output-directory>" >&2
  exit 2
fi

ip_address="$1"
output_dir="$2"

python3 -c 'import ipaddress, sys; ipaddress.ip_address(sys.argv[1])' "$ip_address"

mkdir -p "$output_dir"
for file in ca.key ca.crt server.key server.csr server.crt server.ext; do
  if [ -e "$output_dir/$file" ]; then
    echo "refusing to overwrite existing certificate material in $output_dir" >&2
    exit 1
  fi
done

umask 077

openssl genrsa -out "$output_dir/ca.key" 3072
openssl req -x509 -new -sha256 \
  -key "$output_dir/ca.key" \
  -days 3650 \
  -subj "/CN=Kakeibo Private CA" \
  -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
  -addext "keyUsage=critical,keyCertSign,cRLSign" \
  -out "$output_dir/ca.crt"

openssl genrsa -out "$output_dir/server.key" 3072
openssl req -new -sha256 \
  -key "$output_dir/server.key" \
  -subj "/CN=$ip_address" \
  -out "$output_dir/server.csr"

printf '%s\n' \
  "basicConstraints=critical,CA:FALSE" \
  "keyUsage=critical,digitalSignature,keyEncipherment" \
  "extendedKeyUsage=serverAuth" \
  "subjectAltName=IP:$ip_address" \
  > "$output_dir/server.ext"

openssl x509 -req -sha256 \
  -in "$output_dir/server.csr" \
  -CA "$output_dir/ca.crt" \
  -CAkey "$output_dir/ca.key" \
  -CAcreateserial \
  -days 825 \
  -extfile "$output_dir/server.ext" \
  -out "$output_dir/server.crt"

rm -f "$output_dir/server.csr" "$output_dir/server.ext" "$output_dir/ca.srl"
chmod 0600 "$output_dir/ca.key" "$output_dir/server.key"
chmod 0644 "$output_dir/ca.crt" "$output_dir/server.crt"

echo "generated private CA and IP certificate in $output_dir"
