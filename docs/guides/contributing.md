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

- Pull requests and merge groups validate the affected platforms. Shared CI changes validate all three. The required Build check collects the selected results.
- On master, web package changes create a `v*` release. The `cd.yml` workflow uses npm trusted publishing for `html-flip-book-vanilla` and `html-flip-book-react`. Both publishers point to `doradsoft/flip-book` and use the `npm` environment.
- Swift releases use annotated `swift-v0.1.N` tags on tested commits. Pin the commit in Xcode. The unprefixed semantic version series belongs to the web packages.
- Android releases publish `io.github.doradsoft:flip-book` to the public [Maven branch](https://github.com/doradsoft/flip-book/tree/maven). The release job pushes the updated Maven tree and the corresponding `kotlin-v0.1.N` source tag together. An existing version cannot be overwritten.
- Each platform releases independently. Native test-only edits run their own checks and do not publish. Demo changes deploy Pages without a package release.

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

To test signing, run Continuous Integration on `master` with `central_version` set to an existing Android version. The job verifies the signatures and retains the signed bundle as a workflow artifact. For a failed upload, check [deployment status](https://central.sonatype.com/publishing/deployments) first. Enable `central_publish` only to retry an unpublished version.

### Optional direct Maven repository

To use the unsigned build from the matching Kotlin release tag, add this block inside `dependencyResolutionManagement.repositories` in `settings.gradle.kts`. It limits the repository to Flip Book.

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
3. Submit a PR and check the selected platform jobs. After an npm release, the version workflow opens a separate PR for the next web version.

## License

By contributing, you agree that your contributions will be licensed under the MIT License.
