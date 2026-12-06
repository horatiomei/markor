#!/usr/bin/env bash
# Set version name and version code of the app in app/build.gradle
# Usage: scripts/set_version.sh <version-name> [version-code]
set -euo pipefail

VERSION_NAME="${1:-}"
VERSION_CODE="${2:-}"

if [ -z "$VERSION_NAME" ]; then
    echo "Usage: $0 <version-name> [version-code]" >&2
    exit 1
fi

if [ -z "$VERSION_CODE" ]; then
    # Year.Month.Day of the current date, e.g. 261206
    VERSION_CODE="$(date +%y%m%d)"
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUILD_GRADLE="$(dirname "$SCRIPT_DIR")/app/build.gradle"

sed -i -E "s/(versionName[[:space:]]+\")[^\"]*(\")/\1${VERSION_NAME}\2/" "$BUILD_GRADLE"
sed -i -E "s/(versionCode[[:space:]]+)[0-9]+/\1${VERSION_CODE}/" "$BUILD_GRADLE"

echo "versionName set to '${VERSION_NAME}', versionCode set to '${VERSION_CODE}'"
