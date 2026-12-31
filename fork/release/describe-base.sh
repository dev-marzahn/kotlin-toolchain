#!/bin/sh
set -eu

base=$(git merge-base HEAD origin/main)
version_in_development=$(git show "$base:next-amper-version.txt")
echo "Based on JetBrains' commit $base, made while Kotlin Toolchain $version_in_development was in development."
