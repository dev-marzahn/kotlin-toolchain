#!/bin/sh
set -eu

system=$1
folder=$2
download=$(mktemp -d)

if gh release download --dir "$download" --pattern "kotlin-cli-*-$system.tgz" --pattern SHA256SUMS &&
  (cd "$download" && shasum --algorithm 256 --check --ignore-missing SHA256SUMS); then
  mkdir -p "$folder"
  tar -xzf "$download"/kotlin-cli-*.tgz -C "$folder"
else
  echo "There is no archive of a last version for $system, or its checksum is wrong. Both compilers will be built."
fi
rm -r "$download"
