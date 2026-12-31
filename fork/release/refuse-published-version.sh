#!/bin/sh
set -eu

tag=v$1
tags=$(gh api "repos/$GH_REPO/git/matching-refs/tags/$tag" --jq '.[].ref | ltrimstr("refs/tags/")')
releases=$(gh api --paginate "repos/$GH_REPO/releases" --jq '.[] | select(.draft | not) | .tag_name')
if printf '%s\n%s\n' "$tags" "$releases" | grep --fixed-strings --line-regexp --quiet "$tag"; then
  echo "::error::$tag is already published, or its tag exists. Choose a higher version."
  exit 1
fi
