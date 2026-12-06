#!/usr/bin/env bash
#
# Copyright (c) 2026 GRNET
#
# Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
# Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
# except in compliance with the Licence.
#
# You may obtain a copy of the Licence at:
# https://joinup.ec.europa.eu/software/page/eupl
#
# Unless required by applicable law or agreed to in writing, software distributed under
# the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF
# ANY KIND, either express or implied. See the Licence for the specific language
# governing permissions and limitations under the Licence.
#
# Check S1: detekt with its ktlint rules on our Kotlin files only. No Gradle.
set -euo pipefail

VERSION="2.0.0-alpha.7"
CLI_JAR="detekt-cli-${VERSION}-all.jar"
CLI_SHA256="c28467b0cfb164007dbc8427f5246fc557b5c84e6e99b20a9831503144580ac6"  # pragma: allowlist secret (public checksum from the release page)
KTLINT_JAR="detekt-rules-ktlint-wrapper-${VERSION}.jar"
KTLINT_SHA256="2ad8a4905b4c632251542f39e589146990d05de55c03cc6a8baa942508e77e89"  # pragma: allowlist secret (public checksum from the release page)
BASE_URL="https://github.com/detekt/detekt/releases/download/v${VERSION}"
CACHE="${GRNETLAB_DETEKT_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/grnetlab-detekt}"

usage() {
  cat <<EOF
Usage: grnetlab/tools/detekt.sh [FILE...]

Runs detekt ${VERSION} (with its ktlint rules) on our Kotlin files, with the configuration
grnetlab/quality/detekt.yml on top of detekt's defaults. Without FILE arguments it checks every
tracked .kt and .kts file under grnetlab/, app/src/grnetlab/ and app/src/testGrnetlab/.

Prints one line: PASS, FAIL (findings listed above it) or SKIP (no Kotlin files of ours;
never a PASS). Exit code 1 on FAIL, 2 on a setup error.

The two jars are downloaded once from GitHub's release page into
  ${CACHE}
(set GRNETLAB_DETEKT_CACHE to move it) and refused if their SHA-256 differs from the one pinned
in this script. Needs Java 17 or newer, curl and sha256sum.

Moving to a new detekt version: change VERSION and both SHA-256 values (the release page lists
them), run this script, fix or discuss the new findings. It is a change to the checks: the pull
request waits for the label ok-to-merge.
EOF
}

case "${1:-}" in -h|--help) usage; exit 0 ;; esac

die() { echo "detekt.sh: $*" >&2; exit 2; }

fetch() {  # name sha256
  local name="$1" sum="$2" target="$CACHE/$1"
  if [ -f "$target" ] && echo "$sum  $target" | sha256sum --check --status; then
    return 0
  fi
  mkdir -p "$CACHE"
  echo "detekt.sh: downloading $name" >&2
  curl -fsSL --retry 3 -o "$target.part" "$BASE_URL/$name" || die "download of $name failed"
  if ! echo "$sum  $target.part" | sha256sum --check --status; then
    rm -f "$target.part"
    die "$name: SHA-256 does not match the pinned value; refused"
  fi
  mv "$target.part" "$target"
}

command -v java >/dev/null || die "java not found (Java 17 or newer needed)"
cd "$(git rev-parse --show-toplevel)"

if [ "$#" -gt 0 ]; then
  files=("$@")
else
  mapfile -t files < <(git ls-files -- 'grnetlab/*.kt' 'grnetlab/*.kts' \
    'app/src/grnetlab/*.kt' 'app/src/testGrnetlab/*.kt')
fi
if [ "${#files[@]}" -eq 0 ]; then
  echo "SKIP  S1  detekt: no Kotlin files of ours"
  exit 0
fi

fetch "$CLI_JAR" "$CLI_SHA256"
fetch "$KTLINT_JAR" "$KTLINT_SHA256"

input="$(IFS=:; echo "${files[*]}")"  # detekt 2.0 separates paths with ":"
if java -jar "$CACHE/$CLI_JAR" \
    --input "$input" \
    --config grnetlab/quality/detekt.yml \
    --build-upon-default-config \
    --plugins "$CACHE/$KTLINT_JAR" \
    --jvm-target 17; then
  echo "PASS  S1  detekt ${VERSION} on ${#files[@]} file(s)"
else
  code=$?
  echo "FAIL  S1  detekt ${VERSION} on ${#files[@]} file(s) (exit $code; findings above)"
  exit 1
fi
