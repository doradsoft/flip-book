/**
 * Prepare a version change for review. Only master CI may publish a shared
 * tag, because it must land atomically with the Android repository.
 *
 * Usage: node scripts/release.mts [patch|minor|major]
 */

import { execSync } from "node:child_process";
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

import semver from "semver";

const rootDir = join(import.meta.dirname, "..");

type ReleaseType = "patch" | "minor" | "major";

function getCurrentVersion(): string {
	const packageJson = JSON.parse(readFileSync(join(rootDir, "package.json"), "utf-8"));
	return packageJson.version;
}

function writePackageJson(pkgPath: string, packageJson: Record<string, unknown>): void {
	// Manifests keep a blank line after "version" — restore it since
	// JSON.stringify collapses separators.
	const text = `${JSON.stringify(packageJson, null, "\t")}\n`.replace(
		/("version": "[^"]+",)\n(\t")/,
		"$1\n\n$2",
	);
	writeFileSync(pkgPath, text);
}

function updateChangelog(version: string): void {
	const changelogPath = join(rootDir, "CHANGELOG.md");
	let changelog = readFileSync(changelogPath, "utf-8");

	const today = new Date().toISOString().split("T")[0];

	// Check if there are any entries under [Unreleased]
	const unreleasedMatch = changelog.match(/## \[Unreleased\]\n([\s\S]*?)(?=\n---|\n## \[)/);
	if (!unreleasedMatch || !unreleasedMatch[1].trim()) {
		console.warn("⚠️  No unreleased changes found in CHANGELOG.md");
	}

	// Replace [Unreleased] header with versioned header and add new [Unreleased] section
	const newUnreleasedSection = `## [Unreleased]

### Added

- None

### Fixed

- None

### Changed

- None

### Breaking Changes

- None

### Engineering

- None

---

## [${version}] - ${today}`;

	changelog = changelog.replace("## [Unreleased]", newUnreleasedSection);

	writeFileSync(changelogPath, changelog);
	console.log(`✅ Updated CHANGELOG.md with version ${version}`);
}

function syncPackageVersions(version: string): void {
	const packages = ["package.json", "base/package.json", "react/package.json", "react/example/package.json"];

	for (const pkg of packages) {
		const pkgPath = join(rootDir, pkg);
		const packageJson = JSON.parse(readFileSync(pkgPath, "utf-8"));
		packageJson.version = version;
		writePackageJson(pkgPath, packageJson);
		console.log(`✅ Updated ${pkg} to version ${version}`);
	}

	// Keep workspace entries in the root lockfile consistent with the manifests.
	execSync("bun install --lockfile-only", { cwd: rootDir });
	console.log("✅ Synced bun.lock workspace versions");
}

function main(): void {
	const releaseType = (process.argv[2] as ReleaseType) || "patch";
	if (!["patch", "minor", "major"].includes(releaseType)) {
		throw new Error("Expected patch, minor or major");
	}

	const currentVersion = getCurrentVersion();
	const nextVersion = semver.inc(currentVersion, releaseType);
	if (!nextVersion) throw new Error("Cannot increment " + currentVersion);
	updateChangelog(nextVersion);
	syncPackageVersions(nextVersion);
	console.log("Review the changes and submit a pull request for v" + nextVersion);
}

main();
