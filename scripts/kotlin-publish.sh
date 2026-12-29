#!/usr/bin/env bash
# Run after Build, on a clean checkout of the tested master revision.
set -euo pipefail
[[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
repository=kotlin/build/repository
module=io/github/doradsoft/flip-book

# An older push can finish its tests after a newer one. Never promote stale code.
# When retrying the same commit, reuse its atomic publication instead of bumping.
published=$(git tag --list 'v[0-9]*' --contains "$GITHUB_SHA")
if [[ -n "$published" ]]; then
  tag=$(git tag --list 'v[0-9]*' --points-at "$GITHUB_SHA")
  if [[ "$published" != "$tag" ]]; then
    echo "A later release already includes $GITHUB_SHA"
    exit 0
  fi
  [[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
  version=${tag#v}
  subject=$(git log -1 --format=%s origin/maven -- "$module/$version")
  [[ "$subject" == "Publish io.github.doradsoft:flip-book:$version from $GITHUB_SHA" ]]
  echo "version=$version" >> "$GITHUB_OUTPUT"
  exit 0
fi

version=$(node scripts/next-version.mts)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
tag="v$version"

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
for suffix in .aar .pom .module -sources.jar -javadoc.jar; do
  test -s "$repository/$module/$version/flip-book-$version$suffix"
done

git config user.name "github-actions[bot]"
git config user.email "github-actions[bot]@users.noreply.github.com"
git -C "$repository" add -- "$module"
git -C "$repository" commit -m "Publish io.github.doradsoft:flip-book:$version from $GITHUB_SHA"
git tag -a "$tag" "$GITHUB_SHA" -m "Flip Book $tag"
publication=$(git -C "$repository" rev-parse HEAD)
git push --atomic origin "$publication:refs/heads/maven" "refs/tags/$tag"
echo "Published io.github.doradsoft:flip-book:$version from $GITHUB_SHA" >> "$GITHUB_STEP_SUMMARY"
echo "version=$version" >> "$GITHUB_OUTPUT"
