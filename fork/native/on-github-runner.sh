#!/usr/bin/env bash
set -euo pipefail

graalvm_version=$(sed -n 's/^graalvm = "\(.*\)"$/\1/p' "$(dirname "$0")/../../libs.versions.toml")
graalvm_archive=graalvm-jdk-${graalvm_version}_linux-x64_bin.tar.gz
graalvm_sha256=76007c309f821aaf435bce63162ea0395587fc77350801c81643fe7feea37276

install_graalvm() {
  local home=$1 download
  download=$(mktemp)
  curl --fail --silent --show-error --location --output "$download" \
    --speed-limit 1000000 --speed-time 30 --retry 3 \
    "https://download.oracle.com/graalvm/25/archive/$graalvm_archive"
  echo "$graalvm_sha256  $download" | sha256sum --check --quiet
  tar --extract --gzip --file "$download" --directory "$home" --strip-components 1
  rm "$download"
}

add_swap_for_the_peak_of_native_image() {
  local swap=/mnt/native-image.swap
  sudo fallocate -l 8G "$swap"
  sudo chmod 600 "$swap"
  sudo mkswap "$swap"
  sudo swapon "$swap"
}

GRAALVM_HOME=$(mktemp -d)
export GRAALVM_HOME
install_graalvm "$GRAALVM_HOME"
add_swap_for_the_peak_of_native_image
exec "$@"
