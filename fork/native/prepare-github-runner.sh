#!/usr/bin/env bash
set -euo pipefail

graalvm_version=$(sed -n 's/^graalvm = "\(.*\)"$/\1/p' "$(dirname "$0")/../../libs.versions.toml")

install_graalvm() {
  local system=$1 sha256=$2 home=$3 download
  download=$(mktemp)
  curl --fail --silent --show-error --location --output "$download" \
    --speed-limit 1000000 --speed-time 30 --retry 3 \
    "https://download.oracle.com/graalvm/25/archive/graalvm-jdk-${graalvm_version}_${system}_bin.tar.gz"
  echo "$sha256  $download" | shasum --algorithm 256 --check --quiet
  tar -xzf "$download" -C "$home" --strip-components 1
  rm "$download"
}

add_swap_for_the_peak_of_native_image() {
  local swap=/mnt/native-image.swap
  sudo fallocate -l 8G "$swap"
  sudo chmod 600 "$swap"
  sudo mkswap "$swap"
  sudo swapon "$swap"
}

graalvm=$(mktemp -d)
if [ "$(uname -s)" = Darwin ]; then
  install_graalvm macos-aarch64 0b79e23c133facbad2f7aa55a3b76d17bd59d2fa15e2735bb63391ace223fd13 "$graalvm"
  echo "GRAALVM_HOME=$graalvm/Contents/Home" >>"$GITHUB_ENV"
else
  install_graalvm linux-x64 76007c309f821aaf435bce63162ea0395587fc77350801c81643fe7feea37276 "$graalvm"
  add_swap_for_the_peak_of_native_image
  echo "GRAALVM_HOME=$graalvm" >>"$GITHUB_ENV"
fi
