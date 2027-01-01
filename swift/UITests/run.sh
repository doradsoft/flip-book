#!/usr/bin/env bash
set -euo pipefail

udid=${1:?Usage: bash swift/UITests/run.sh SIMULATOR_UDID}
cd "$(dirname "$0")"
FLIPBOOK_ROOT=$(cd ../.. && pwd)
export FLIPBOOK_ROOT
command -v xcodegen >/dev/null || HOMEBREW_NO_AUTO_UPDATE=1 brew install xcodegen

# xcodebuild's first UI-test application launch has a fixed handoff deadline. Boot
# the selected simulator and wait for its services before building so a cold runner
# does not spend that deadline on simulator startup.
xcrun simctl bootstatus "$udid" -b

# Keep generated files out of the local Swift package.
output=${RUNNER_TEMP:-$(mktemp -d)}
fixture=$(mktemp -d "$output/FlipBookGestures.XXXXXXXX")
cp -R project.yml Host Tests "$fixture/"
cd "$fixture"
xcodegen generate
result="$output/FlipBookGestures-$udid.xcresult"
xcodebuild test -project FlipBookGestures.xcodeproj -scheme FlipBookGestures \
  -destination "platform=iOS Simulator,id=$udid" -parallel-testing-enabled NO \
  -derivedDataPath "$fixture/DerivedData" -resultBundlePath "$result"

xcrun xcresulttool get test-results summary --path "$result" | python3 -c '
import json, sys
summary = json.load(sys.stdin)
print("Gesture tests:", summary["passedTests"], "passed")
if summary["passedTests"] < 5:
    raise SystemExit("Expected the scroll and page curl gesture tests to pass")
'
