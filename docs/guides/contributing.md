# Contributing

Thank you for your interest in contributing to Flip Book!

## Development Setup

1. Clone the repository:
   ```bash
   git clone https://github.com/DoradSoft/flip-book.git
   cd flip-book
   ```

2. Install dependencies ([Bun](https://bun.com) is the package manager):
   ```bash
   bun install
   ```

3. Install pre-commit hooks:
   ```bash
   pip install pre-commit
   pre-commit install
   ```

4. Start development:
   ```bash
   bun run dev
   ```

## Platform tests and releases

The web packages share a Bun workspace. Swift Package Manager reads the root `Package.swift` and builds the sources in `swift/`. To work only on Swift, clone the repository and use Xcode directly. The Swift library has no npm dependencies.

```sh
swift test
xcodebuild test -scheme FlipBook -destination 'platform=iOS Simulator,name=iPhone 17'
```

Use an installed simulator for the second command. The portable suite covers navigation and turn state. The simulator suite also exercises UIKit and SwiftUI.

To test touch input, run `bash swift/UITests/run.sh <simulator-udid>` on a Mac with Xcode and XcodeGen. Use `xcrun simctl list devices available` to find the UDID. The script builds a temporary SwiftUI app against the local package. CI verifies Hebrew and English swipes on iPhone Duo and iPad, including the first page, a cancelled drag and a turn from the middle of a calendar.

The Android library in `kotlin/` uses the Gradle wrapper, JDK 25 and Android SDK 37.1. To run the checks and inspect a local Maven publication, run the following in that directory.

```shell
./gradlew --init-script coverage.init.gradle testDebugUnitTest lintDebug assembleRelease publishReleasePublicationToStagingRepository
```

The init script adds the Robolectric view tests in `src/robolectric/kotlin`. Run `./gradlew testDebugUnitTest` on its own for the fast logic tests. CI runs both suites and verifies the generated AAR, sources and API documentation in `kotlin/build/repository`.

### Shared releases

Starting with `0.1.4`, a change to any library on `master` runs all three platform suites. Once the required **Build** check passes, CI tags the tested commit as `vX.Y.Z` and uses that version for all four libraries.

- Swift Package Manager resolves the [GitHub release](https://github.com/doradsoft/flip-book/releases/latest) tag directly. Enter the version without the `v` in Xcode. Existing Swift revision pins remain valid.
- The GitHub release triggers `cd.yml`, which publishes `html-flip-book-vanilla` and `html-flip-book-react` using npm trusted publishing. Both publishers point to `doradsoft/flip-book` and use the `npm` environment.
- CI pushes the Android artifacts for `io.github.doradsoft:flip-book` to the public [Maven branch](https://github.com/doradsoft/flip-book/tree/maven) alongside the source tag. It signs the same files for [Maven Central](#publishing-to-maven-central). Published versions are immutable.

Changes limited to tests, tooling, documentation or the demo do not publish packages. Only web library and demo changes deploy GitHub Pages.

### Coverage

The README shows Codecov coverage for `master`. Each library has its own flag. Codecov carries the last report forward when a change skips that library. The combined badge weights libraries by the number of lines Codecov measures. Web reports include branch data, so a line with an untested branch can count as a partial hit. The native reports track line hits.

| Flag | How to reproduce the report |
| --- | --- |
| `base`, `react` | After installing Playwright browsers, run `bun run ci-test` from the repository root. The merger splits unit and browser coverage into `.coverage/merged/base.lcov` and `.coverage/merged/react.lcov`. Codacy receives the complete web report. |
| `swift` | Run the simulator command above once per device family with `-enableCodeCoverage YES -resultBundlePath iPhone.xcresult` and then with an iPad destination and `iPad.xcresult`. Follow the commands below to combine both runs. A line hit on either device counts once. |
| `kotlin` | From `kotlin/`, run the Android commands below. The JVM suite includes Robolectric tests of touch, keyboard and focus behavior on Android API 35. The converter checks `build/kotlin.lcov` against JaCoCo totals for all library classes. |

```sh
for device in iPhone iPad; do
  xcrun xccov view --archive "$device.xcresult" | node scripts/swift-coverage.mts > "$device.lcov"
done
node scripts/swift-coverage.mts --merge > swift.lcov
```

Run the Android commands with Python 3.9 or later in a virtual environment.

```sh
python3 -m pip install --require-hashes --only-binary=:all: -r coverage-requirements.txt
./gradlew --init-script coverage.init.gradle createDebugUnitTestCoverageReport
python3 coverage.py
```

### Publishing to Maven Central

The master-only `maven-central` GitHub environment holds `MAVEN_SIGNING_KEY`, `MAVEN_SIGNING_PASSWORD` and `CENTRAL_CREDENTIALS`. The last secret contains the Central Portal token pair in `username:password` format. Renew it in [Sonatype](https://central.sonatype.com/usertoken) before expiry.

After a new Android release, [Continuous Integration](https://github.com/doradsoft/flip-book/actions/workflows/ci.yml) checks the source tag, signs the archived files and submits the bundle for automatic publication. Verify signatures with [the public key](https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x57527E3F3147878F2E45803E53DDC53A45CFDF8C), fingerprint `57527E3F3147878F2E45803E53DDC53A45CFDF8C`.

To test signing, run Continuous Integration on `master` with `central_version` set to an existing Android version, such as `0.1.4`. Earlier versions retain their original `kotlin-vX.Y.Z` source tags. The job verifies the signatures and retains the signed bundle as a workflow artifact. For a failed upload, check [deployment status](https://central.sonatype.com/publishing/deployments) first. Enable `central_publish` only to retry an unpublished version.

### Optional direct Maven repository

To use the unsigned Android build from the same release, add this block inside `dependencyResolutionManagement.repositories` in `settings.gradle.kts`. It limits the repository to Flip Book.

```kotlin
exclusiveContent {
    forRepository {
        maven { url = uri("https://raw.githubusercontent.com/doradsoft/flip-book/maven/") }
    }
    filter { includeModule("io.github.doradsoft", "flip-book") }
}
```

## Web commands

| Task | Command |
|------|---------|
| Build | `bun run build` |
| Unit Tests | `bun run test` |
| E2E Tests | `bun run test:e2e` |
| Lint & Format | `bunx biome check --write .` |
| Generate Docs | `bun run docs` |

## Guidelines

- Follow the existing code style (Biome formatting)
- Write tests for new features
- Add JSDoc comments for public APIs (auto-generates docs)
- Keep commits focused and descriptive

## Bug Fix Workflow (Red-Green TDD)

1. Write a failing test that exposes the bug
2. Verify the test fails
3. Fix the bug
4. Verify the test passes
5. Run the full test suite

## Pull Requests

1. Create a feature branch from `master`
2. Make your changes
3. Submit a PR and check the selected platform jobs. After each release, the version workflow opens a separate PR for the next shared version.

## License

By contributing, you agree that your contributions will be licensed under the MIT License.
