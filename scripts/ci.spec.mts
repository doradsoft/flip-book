import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { determineChanges, planChanges } from "./determine-changes.mts";
import { swiftLcov } from "./swift-coverage.mts";
import { nextPlatformTag } from "./platform-tag.mts";

const none = {
	web: false,
	swift: false,
	kotlin: false,
	npm: false,
	pages: false,
	swift_tag: false,
	kotlin_release: false,
};
const webChecks = { ...none, web: true };
const swiftChecks = { ...none, swift: true };
const kotlinChecks = { ...none, kotlin: true };
const allChecks = { ...webChecks, swift: true, kotlin: true };
const webRelease = { ...webChecks, npm: true, pages: true };
const swiftRelease = { ...swiftChecks, swift_tag: true };
const kotlinRelease = { ...kotlinChecks, kotlin_release: true };

test("Kotlin production sources and Gradle build inputs select only the Android library release", () => {
	for (const file of [
		"kotlin/src/main/kotlin/dev/FlipBook.kt",
		"kotlin/src/main/AndroidManifest.xml",
		"kotlin/src/main/res/values/strings.xml",
		"kotlin/build.gradle.kts",
		"kotlin/settings.gradle.kts",
		"kotlin/gradle.properties",
		"kotlin/gradle/libs.versions.toml",
		"kotlin/gradle/wrapper/gradle-wrapper.properties",
		"kotlin/gradlew",
		"kotlin/gradlew.bat",
		"kotlin/consumer-rules.pro",
	]) {
		assert.deepEqual(planChanges([file, "CHANGELOG.md"]), kotlinRelease, file);
	}
});

test("Kotlin tests, lint and workflows run checks without publishing", () => {
	for (const file of [
		"kotlin/src/test/kotlin/ReaderTest.kt",
		"kotlin/src/androidTest/kotlin/ReaderTest.kt",
		"kotlin/coverage.init.gradle",
		"kotlin/coverage.py",
		"kotlin/coverage-requirements.txt",
		"kotlin/lint.xml",
		"kotlin/lint-baseline.xml",
		"kotlin/.editorconfig",
		"scripts/kotlin-release.mts",
		".github/actions/setup-kotlin/action.yml",
		".github/workflows/kotlin.yml",
		".github/workflows/kotlin-release.yml",
	]) {
		assert.deepEqual(planChanges([file]), kotlinChecks, file);
	}
});

test("Changes across platforms keep only the publications warranted by each path", () => {
	assert.deepEqual(planChanges(["Package.swift", "kotlin/lint.xml"]), {
		...swiftRelease,
		kotlin: true,
	});
	assert.deepEqual(planChanges(["kotlin/src/main/Book.kt", "react/example/index.html"]), {
		...kotlinRelease,
		web: true,
		pages: true,
	});
});

test("Swift sources and manifest release only the Swift package", () => {
	for (const file of ["Package.swift", "swift/Sources/FlipBook/Reader.swift"]) {
		assert.deepEqual(planChanges([file, "CHANGELOG.md"]), swiftRelease);
	}
	for (const file of [
		"swift/Tests/FlipBookTests/Reader.swift",
		"scripts/swift-coverage.mts",
		".swift-format",
	]) {
		assert.deepEqual(planChanges([file]), swiftChecks);
	}
});

test("Web sources and build inputs update the pair of npm packages and the demo", () => {
	for (const file of [
		"base/src/book.ts",
		"react/src/FlipBook.tsx",
		"react/package.json",
		"assets/icon.svg",
		"package.json",
		"bun.lock",
		"vite.config.ts",
	]) {
		assert.deepEqual(planChanges([file]), webRelease, file);
	}
});

test("The web demo deploys to Pages without publishing packages", () => {
	for (const file of ["react/example/src/index.tsx", "react/example/assets/pages_data/page.md"]) {
		assert.deepEqual(planChanges([file]), { ...webChecks, pages: true });
	}
});

test("Web tests and tooling validate the web packages without distributing them", () => {
	for (const file of [
		"base/src/__tests__/foo.ts",
		"react/src/Box.test.tsx",
		"perf/fixture/a.ts",
		"scripts/perf/scenarios.mts",
		"e2e/flip.spec.ts",
		"typedoc.json",
		".readthedocs.yaml",
		"docs/package.json",
		"docs/bun.lock",
		".github/workflows/perf.yml",
		".github/workflows/cd.yml",
		".github/workflows/auto-bump-version.yml",
	]) {
		assert.deepEqual(planChanges([file]), webChecks, file);
	}
});

test("Shared and unknown changes validate all platforms without triggering a release", () => {
	for (const file of [
		"scripts/determine-changes.mts",
		".github/workflows/ci.yml",
		"future/build.tool",
	]) {
		assert.deepEqual(planChanges([file]), allChecks);
		assert.deepEqual(planChanges([file, "Package.swift"]), { ...allChecks, swift_tag: true });
	}
});

test("An empty diff or documentation-only change skips platform jobs", () => {
	assert.deepEqual(planChanges([]), none);
	assert.deepEqual(
		planChanges(["README.md", "docs/guides/page.md", "swift/README.md", "docs/images/a.png"]),
		none,
	);
});

test("PR, merge-group and push compare the supplied base, preserving deletions and both rename paths", () => {
	const sha = "a".repeat(40);
	for (const event of ["pull_request", "merge_group", "push"]) {
		const plan = determineChanges(event, sha, (base) => {
			assert.equal(base, sha);
			return "base/src/old\nfile.ts\0swift/Sources/FlipBook/new.swift\0";
		});
		assert.deepEqual(plan, { ...webRelease, swift: true, swift_tag: true });
		assert.deepEqual(
			determineChanges(event, sha, () => "Package.swift\0"),
			swiftRelease,
		);
		assert.deepEqual(
			determineChanges(event, sha, () => "docs/image\nbase/src/demo.ts\0"),
			none,
		);
	}
});

test("Manual and missing-base events exercise all without publishing, bad comparisons fail", () => {
	assert.deepEqual(determineChanges("workflow_dispatch", "a".repeat(40)), allChecks);
	assert.deepEqual(determineChanges("push", "0".repeat(40)), allChecks);
	assert.deepEqual(determineChanges("pull_request", undefined), allChecks);
	assert.throws(() => determineChanges("push", "--bad"), /Invalid comparison/);
	assert.throws(
		() =>
			determineChanges("push", "a".repeat(40), () => {
				throw new Error("Missing commit");
			}),
		/Missing commit/,
	);
});

test("Only the routing booleans go to the Actions output file", () => {
	const output = execFileSync("node", ["scripts/determine-changes.mts"], {
		env: { ...process.env, GITHUB_EVENT_NAME: "workflow_dispatch" },
		encoding: "utf8",
		stdio: ["ignore", "pipe", "pipe"],
	});
	assert.equal(
		output,
		"web=true\nswift=true\nkotlin=true\nnpm=false\npages=false\nswift_tag=false\nkotlin_release=false\n",
	);
	const ci = readFileSync(".github/workflows/ci.yml", "utf8");
	assert.ok(ci.includes('node scripts/determine-changes.mts >> "$GITHUB_OUTPUT"'));
});

test("The required Build gate waits for and enforces selected Kotlin tests", () => {
	const ci = readFileSync(".github/workflows/ci.yml", "utf8");
	const android = ci.split("\n  kotlin-tests:\n")[1].split("\n  swift-tests:\n")[0];
	assert.ok(android.includes("if: needs.changes.outputs.kotlin == 'true'"));
	assert.ok(android.includes("uses: ./.github/workflows/kotlin.yml"));
	assert.ok(android.includes("contents: read"));
	const build = ci.split("\n  build:\n")[1].split("\n  swift-release:\n")[0];
	assert.ok(build.includes("needs.kotlin-tests.result"));
	assert.ok(build.includes('if [[ "$KOTLIN" == true ]]; then'));
	assert.ok(build.includes('[[ "$KOTLIN_TESTS" == success ]]'));
});

test("Native versions are independent, order patches numerically and tolerate reruns", () => {
	const web = "v0.0.0-alpha.137";
	assert.equal(nextPlatformTag("swift", [web, "swift-v0.1.invalid"], [web]), "swift-v0.1.0");
	const tags = [web, "swift-v0.1.10", "swift-v0.1.9"];
	assert.equal(nextPlatformTag("swift", tags, []), "swift-v0.1.11");
	assert.equal(nextPlatformTag("swift", tags, ["swift-v0.1.9"]), undefined);
	assert.equal(nextPlatformTag("kotlin", tags, tags), "kotlin-v0.1.0");
	tags.push("kotlin-v0.1.2");
	assert.equal(nextPlatformTag("kotlin", tags, []), "kotlin-v0.1.3");
	assert.equal(nextPlatformTag("kotlin", tags, ["kotlin-v0.1.2"]), undefined);
});

test("Only the release workflow opens a version bump pull request", () => {
	const bump = readFileSync(".github/workflows/auto-bump-version.yml", "utf8");
	const auto = readFileSync(".github/workflows/auto-create-pr.yml", "utf8");
	assert.ok(bump.includes('BRANCH="codex/bump-version-$NEXT_VERSION"'));
	assert.ok(auto.includes("- codex/bump-version-*"));
});

test("Convert only executable Swift library lines from xccov into relative LCOV", () => {
	const report = [
		"/tmp/app/swift/Sources/FlipBook/Reader.swift:",
		"  1: *",
		"  2: 0",
		"  3: 42 [",
		"  (22, 1, 17)",
		"  ]",
		"/tmp/app/swift/Tests/FlipBookTests/ReaderTest.swift:",
		"  1: 99",
		"/tmp/app/swift/Sources/FlipBook/Book.swift:",
		"  1: 1",
	].join("\n");
	assert.equal(
		swiftLcov(report),
		[
			"SF:swift/Sources/FlipBook/Reader.swift",
			"DA:2,0",
			"DA:3,42",
			"LF:2",
			"LH:1",
			"end_of_record",
			"SF:swift/Sources/FlipBook/Book.swift",
			"DA:1,1",
			"LF:1",
			"LH:1",
			"end_of_record",
			"",
		].join("\n"),
	);
	assert.throws(() => swiftLcov(""), /No executable Swift/);
});

test("Only validated pushes distribute each selected platform, with distinct tag namespaces", () => {
	const ci = readFileSync(".github/workflows/ci.yml", "utf8");
	assert.match(ci, /name: Build\s+if: always\(\)/);
	assert.match(ci, /name: Deploy to GitHub Pages/);
	for (const output of ["npm", "pages", "swift_tag", "kotlin_release"]) {
		assert.ok(
			ci.includes(`github.event_name == 'push' && needs.changes.outputs.${output} == 'true'`),
		);
	}
	for (const id of ["release", "deploy-pages", "swift-release", "kotlin-release"]) {
		const job = ci.split(`\n  ${id}:\n`)[1].split("\n\n")[0];
		assert.ok(job.includes("needs.build.result == 'success'"), id);
	}
	assert.match(ci, /git tag -a "\$tag" "\$GITHUB_SHA"/);
	assert.match(ci, /target_commitish: \$\{\{ github\.sha \}\}/);
	assert.match(
		readFileSync(".github/workflows/cd.yml", "utf8"),
		/startsWith\(inputs\.tag \|\| github\.event\.release\.tag_name, 'v'\)/,
	);
	assert.match(
		readFileSync(".github/workflows/auto-bump-version.yml", "utf8"),
		/startsWith\(github\.event\.release\.tag_name, 'v'\)/,
	);
});

test("Android release stages a matching source tag and signs only the published artifacts", () => {
	const release = readFileSync("scripts/kotlin-publish.sh", "utf8");
	assert.ok(release.includes("git push --atomic origin"));
	assert.ok(release.includes("scripts/platform-tag.mts kotlin"));
	const ci = readFileSync(".github/workflows/ci.yml", "utf8");
	const central = ci.split("\n  kotlin-central:\n")[1].split("\n  swift-release:\n")[0];
	assert.ok(central.includes("github.ref == 'refs/heads/master'"));
	assert.ok(central.includes("needs.build.result == 'success'"));
	assert.ok(central.includes("needs.kotlin-release.result == 'success'"));
	assert.ok(central.includes("needs.kotlin-release.outputs.version != ''"));
	assert.ok(central.includes("git merge-base --is-ancestor"));
	assert.ok(central.includes("git archive"));
	assert.ok(!central.includes("gradlew"));
});

test("Central credentials stay in one environment job and manual signing defaults to no upload", () => {
	const ci = readFileSync(".github/workflows/ci.yml", "utf8");
	const [before, rest] = ci.split("\n  kotlin-central:\n");
	const [job, after] = rest.split("\n  swift-release:\n");
	assert.ok(job.includes("environment: maven-central"));
	assert.ok(job.includes("contents: read"));
	assert.ok(job.includes("persist-credentials: false"));
	assert.ok(!job.includes("secrets: inherit"));
	for (const name of ["MAVEN_SIGNING_KEY", "MAVEN_SIGNING_PASSWORD", "CENTRAL_CREDENTIALS"]) {
		assert.ok(job.includes(`secrets.${name}`));
		assert.ok(!(before + after).includes(`secrets.${name}`));
	}
	assert.match(before, /central_publish:\s+description: [^\n]+\s+type: boolean\s+default: false/);
	assert.ok(job.includes("github.event_name == 'workflow_dispatch' && inputs.central_version != ''"));
	const [sign, upload] = job.split("if: github.event_name == 'push' || inputs.central_publish");
	assert.ok(sign.includes("bash scripts/kotlin-sign.sh"));
	assert.ok(!sign.includes("CENTRAL_CREDENTIALS"));
	assert.ok(upload.includes("node scripts/kotlin-central.mjs"));
});
