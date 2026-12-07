#!/usr/bin/env bash
# Print the next release version in the form <upstream version>-sync.<N>
# The upstream version is taken from app/build.gradle, the sequence number is the
# highest existing sync number for that base version plus one.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(dirname "$SCRIPT_DIR")"
BUILD_GRADLE="$ROOT/app/build.gradle"

BASE="$(grep -E 'versionName[[:space:]]+"' "$BUILD_GRADLE" | head -1 \
    | sed -E 's/.*versionName[[:space:]]+"([^"]+)".*/\1/')"
if [ -z "$BASE" ]; then
    echo "Could not read the upstream version from $BUILD_GRADLE" >&2
    exit 1
fi

TAGS=""
if [ -n "${GITHUB_REPOSITORY:-}" ] && command -v gh >/dev/null 2>&1; then
    TAGS="$(gh api "repos/$GITHUB_REPOSITORY/tags?per_page=100" --jq '.[].name' 2>/dev/null || true)"
fi

MAX=0
for tag in $TAGS; do
    case "$tag" in
        v"${BASE}"-sync.*|"${BASE}"-sync.*)
            number="${tag##*-sync.}"
            if [[ "$number" =~ ^[0-9]+$ ]] && [ "$number" -gt "$MAX" ]; then
                MAX="$number"
            fi
            ;;
    esac
done

RESULT="${BASE}-sync.$((MAX + 1))"
if ! printf '%s' "$RESULT" | grep -Eq '^[A-Za-z0-9][A-Za-z0-9._-]*$'; then
    echo "Invalid version computed: '$RESULT'" >&2
    exit 1
fi
echo "$RESULT"
