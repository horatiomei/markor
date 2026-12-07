#!/usr/bin/env bash
# Set version name and version code of the app in app/build.gradle
# Usage: scripts/set_version.sh <version-name> [version-code]
#
# Version code: YYMMDD*100 + sequence number of the -sync.N suffix, so that it
# always increases (also when several releases are made on the same day) and an
# update can be installed over a previously released version.
set -euo pipefail

VERSION_NAME="${1:-}"
VERSION_CODE="${2:-}"

if [ -z "$VERSION_NAME" ]; then
    echo "Usage: $0 <version-name> [version-code]" >&2
    exit 1
fi

# Only allow characters that are safe for the file and for the release tag
if ! printf '%s' "$VERSION_NAME" | grep -Eq '^[A-Za-z0-9][A-Za-z0-9._-]*$'; then
    echo "Invalid version name: '$VERSION_NAME'" >&2
    exit 1
fi

if [ -z "$VERSION_CODE" ]; then
    SEQUENCE="$(echo "$VERSION_NAME" | sed -nE 's/.*-sync\.([0-9]+)$/\1/p')"
    SEQUENCE="${SEQUENCE:-0}"
    VERSION_CODE=$(( $(date +%y%m%d) * 100 + SEQUENCE ))
fi

if ! printf '%s' "$VERSION_CODE" | grep -Eq '^[0-9]+$'; then
    echo "Invalid version code: '$VERSION_CODE'" >&2
    exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUILD_GRADLE="$(dirname "$SCRIPT_DIR")/app/build.gradle"

# Use python for the replacement: the version can contain characters that would
# break a sed expression (for example a slash).
python3 - "$BUILD_GRADLE" "$VERSION_NAME" "$VERSION_CODE" <<'PYTHON'
import re
import sys

path, name, code = sys.argv[1], sys.argv[2], sys.argv[3]
with open(path, encoding="utf-8") as f:
    content = f.read()

content = re.sub(r'(versionName\s+")[^"]*(")',
                 lambda m: m.group(1) + name + m.group(2), content, count=1)
content = re.sub(r'(versionCode\s+)\d+',
                 lambda m: m.group(1) + code, content, count=1)

with open(path, "w", encoding="utf-8") as f:
    f.write(content)
PYTHON

echo "versionName set to '${VERSION_NAME}', versionCode set to '${VERSION_CODE}'"
