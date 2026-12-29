#!/usr/bin/env bash
# Exercise real Git tag and Maven pushes against a disposable local remote.
set -euo pipefail
temp_root=$(cd "${TMPDIR:-/tmp}" && pwd -P)
fixture=$(mktemp -d "$temp_root/flip-book-release.XXXXXXXX")
[[ "$fixture" == "$temp_root"/flip-book-release.???????? ]]
trap 'cd "$temp_root" && rm -rf -- "$fixture"' EXIT
git init --bare -q "$fixture/remote.git"
git init -q "$fixture/source"
mkdir -p "$fixture/source"/{scripts,base,kotlin,node_modules}
cp scripts/{next-version.mts,kotlin-publish.sh} "$fixture/source/scripts/"
cp -RL node_modules/semver "$fixture/source/node_modules/"
cd "$fixture/source"
git config core.autocrlf false
git config user.email "test@example.com"
git config user.name "Release test"
git remote add origin "$fixture/remote.git"
echo '{"version":"0.0.0-alpha.144"}' > base/package.json
cat > kotlin/gradlew <<'GRADLE'
#!/usr/bin/env bash
set -eu
version=${2#-PreleaseVersion=}
dir="build/repository/io/github/doradsoft/flip-book/$version"
mkdir -p "$dir"
for suffix in .aar .pom .module -sources.jar -javadoc.jar; do
  echo "$version" > "$dir/flip-book-$version$suffix"
done
GRADLE
chmod +x kotlin/gradlew
git add base scripts kotlin
git commit -qm "Legacy releases"
git tag v0.0.0-alpha.143
git tag kotlin-v0.1.3
git tag swift-v0.1.1
git commit -q --allow-empty -m "First shared release"
GITHUB_SHA=$(git rev-parse HEAD)
export GITHUB_SHA GITHUB_OUTPUT="$fixture/output" GITHUB_STEP_SUMMARY="$fixture/summary"

bash scripts/kotlin-publish.sh
[[ "$(cat "$GITHUB_OUTPUT")" == version=0.1.4 ]]
[[ "$(git --git-dir="$fixture/remote.git" rev-parse 'v0.1.4^{commit}')" == "$GITHUB_SHA" ]]
[[ "$(git show origin/maven:io/github/doradsoft/flip-book/0.1.4/flip-book-0.1.4.pom)" == 0.1.4 ]]

# A retry must return the same version without rebuilding or adding commits.
first=$(git rev-parse origin/maven)
: > "$GITHUB_OUTPUT"
bash scripts/kotlin-publish.sh
[[ "$(cat "$GITHUB_OUTPUT")" == version=0.1.4 ]]
[[ "$(git rev-parse origin/maven)" == "$first" ]]

# A second push uses the previous Maven tree and increments even if the
# manifest PR is still pending. A late rerun of the first push is a no-op.
firstSource=$GITHUB_SHA
git worktree remove kotlin/build/repository
git commit -q --allow-empty -m "Subsequent changes"
GITHUB_SHA=$(git rev-parse HEAD)
: > "$GITHUB_OUTPUT"
bash scripts/kotlin-publish.sh
[[ "$(cat "$GITHUB_OUTPUT")" == version=0.1.5 ]]
git merge-base --is-ancestor "$first" origin/maven
GITHUB_SHA=$firstSource
git checkout -q --detach "$GITHUB_SHA"
: > "$GITHUB_OUTPUT"
bash scripts/kotlin-publish.sh
[[ ! -s "$GITHUB_OUTPUT" ]]
