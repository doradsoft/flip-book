#!/usr/bin/env bash
# Run after Build, on a clean checkout of the tested master revision.
set -euo pipefail
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
tag=$(node scripts/platform-tag.mts kotlin)
if [[ -z "$tag" ]]; then
  echo "Kotlin already released at $GITHUB_SHA"
  exit 0
fi
[[ "$tag" =~ ^kotlin-v0\.1\.[0-9]+$ ]]
version=${tag#kotlin-v}
repository=kotlin/build/repository
module=io/github/doradsoft/flip-book

# Keep the public Maven tree separate from sources and Pages. Gradle merges
# version metadata with the previous tree. Never overwrite a released version.
if git show-ref --verify --quiet refs/remotes/origin/maven; then
  git worktree add --detach "$repository" origin/maven
else
  git worktree add --orphan -b maven "$repository"
fi
[[ ! -e "$repository/$module/$version" ]]
(
  cd kotlin
  ./gradlew --no-daemon "-PreleaseVersion=$version" publishReleasePublicationToStagingRepository
)
for extension in aar pom module; do
  test -s "$repository/$module/$version/flip-book-$version.$extension"
done

git config user.name "github-actions[bot]"
git config user.email "github-actions[bot]@users.noreply.github.com"
git -C "$repository" add -- "$module"
git -C "$repository" commit -m "Publish io.github.doradsoft:flip-book:$version from $GITHUB_SHA"
git tag -a "$tag" "$GITHUB_SHA" -m "FlipBook Android $tag"
publication=$(git -C "$repository" rev-parse HEAD)
git push --atomic origin "$publication:refs/heads/maven" "refs/tags/$tag"
echo "Published io.github.doradsoft:flip-book:$version from $GITHUB_SHA" >> "$GITHUB_STEP_SUMMARY"
echo "version=$version" >> "$GITHUB_OUTPUT"
