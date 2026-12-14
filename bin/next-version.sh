#!/usr/bin/env bash
set -euo pipefail

level="${1:-}"
case "$level" in
	patch | minor | major) ;;
	*)
		echo "usage: next-version.sh patch|minor|major" >&2
		exit 1
		;;
esac

bare_version='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'

tags="$(git for-each-ref --sort=-v:refname --sort=-creatordate --format='%(refname:strip=2)' refs/tags)"

current=""
while IFS= read -r tag; do
	if [[ "$tag" =~ $bare_version ]]; then
		current="$tag"
		break
	fi
done <<<"$tags"

if [[ -z "$current" ]]; then
	echo "no tag of the form X.Y.Z found" >&2
	exit 1
fi

[[ "$current" =~ $bare_version ]]
major="${BASH_REMATCH[1]}"
minor="${BASH_REMATCH[2]}"
patch="${BASH_REMATCH[3]}"

case "$level" in
	patch) next="${major}.${minor}.$((patch + 1))" ;;
	minor) next="${major}.$((minor + 1)).0" ;;
	major) next="$((major + 1)).0.0" ;;
esac

if git show-ref --verify --quiet "refs/tags/${next}"; then
	echo "tag ${next} already exists" >&2
	exit 1
fi

echo "$next"
