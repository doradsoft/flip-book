import { execFileSync } from "node:child_process";

const webBuildInputs = new Set([
	"package.json",
	"bun.lock",
	"bunfig.toml",
	"tsconfig.json",
	"vite.config.ts",
]);

const webChecks = new Set([
	"biome.json",
	"playwright.config.ts",
	"vitest.config.ts",
	"typedoc.json",
	".readthedocs.yaml",
	"docs/package.json",
	"docs/bun.lock",
	".github/workflows/perf.yml",
	".github/workflows/cd.yml",
	".github/workflows/auto-bump-version.yml",
]);

const kotlinBuildInputs = new Set([
	"kotlin/build.gradle.kts",
	"kotlin/settings.gradle.kts",
	"kotlin/gradle.properties",
	"kotlin/gradlew",
	"kotlin/gradlew.bat",
	"kotlin/consumer-rules.pro",
	"kotlin/proguard-rules.pro",
]);

const none = {
	web: false,
	swift: false,
	kotlin: false,
	npm: false,
	pages: false,
	swift_tag: false,
	kotlin_release: false,
};
type Action = keyof typeof none;

function webActions(file: string): Action[] {
	if (file.startsWith("react/example/")) return ["web", "pages"];
	if (webBuildInputs.has(file) || /^(base|react|assets)\//.test(file)) {
		if (file.includes("/__tests__/") || /\.test\.tsx?$/.test(file)) return ["web"];
		return ["web", "npm", "pages"];
	}
	if (/^(vanilla|e2e|perf)\//.test(file)) return ["web"];
	if (
		/^scripts\/(coverage-|e2e-|merge-coverage|next-version|perf\/|release\.|verify-version)/.test(
			file,
		)
	) {
		return ["web"];
	}
	return [];
}

function nativeActions(file: string): Action[] {
	if (file === "Package.swift" || file.startsWith("swift/Sources/")) return ["swift", "swift_tag"];
	if (/^(swift\/|\.swift|Package\.resolved$|scripts\/swift-)/.test(file)) return ["swift"];
	if (
		kotlinBuildInputs.has(file) ||
		/^kotlin\/(src\/main|gradle|buildSrc|build-logic)\//.test(file)
	) {
		return ["kotlin", "kotlin_release"];
	}
	if (/^(kotlin\/|scripts\/kotlin-|\.github\/actions\/setup-kotlin\/)/.test(file)) return ["kotlin"];
	if (/^\.github\/workflows\/kotlin[^/]*\.yml$/.test(file)) return ["kotlin"];
	return [];
}

function actionsFor(file: string): Action[] {
	if (webChecks.has(file)) return ["web"];
	// Markdown in the web demo is rendered book content.
	if (/^(docs|badges)\//.test(file) || /^(?:[^/]*|.*\/README)\.md$/i.test(file)) return [];
	const native = nativeActions(file);
	if (native.length) return native;

	// Shared workflows and unfamiliar paths need all suites without publication.
	const actions = webActions(file);
	return actions.length ? actions : ["web", "swift", "kotlin"];
}

/** Select CI separately from releases, accumulating every action across the diff. */
export function planChanges(files: string[]) {
	const selected = new Set(files.flatMap(actionsFor));
	return {
		web: selected.has("web"),
		swift: selected.has("swift"),
		kotlin: selected.has("kotlin"),
		npm: selected.has("npm"),
		pages: selected.has("pages"),
		swift_tag: selected.has("swift_tag"),
		kotlin_release: selected.has("kotlin_release"),
	};
}

export function determineChanges(
	event: string,
	base: string | undefined,
	diff: (base: string) => string = changedPaths,
) {
	// Manual checks and a new branch have no trustworthy publication range.
	if (event === "workflow_dispatch" || !base || /^0+$/.test(base)) {
		return { ...none, web: true, swift: true, kotlin: true };
	}
	if (!/^[0-9a-f]{40}$/.test(base)) throw new Error("Invalid comparison commit");

	// HEAD is the tested merge for PRs and merge groups, or the tip of the entire push.
	const files = diff(base).split("\0").filter(Boolean);
	return planChanges(files);
}

function changedPaths(base: string) {
	// Report a rename as a deletion and an addition so both platforms see it.
	return execFileSync("git", ["diff", "--name-only", "--no-renames", "-z", base, "HEAD", "--"], {
		encoding: "utf8",
		maxBuffer: 32 * 1024 * 1024,
	});
}

if (import.meta.main) {
	const { GITHUB_EVENT_NAME, BASE_SHA } = process.env;
	if (!GITHUB_EVENT_NAME) throw new Error("Expected a GitHub Actions event");
	const plan = determineChanges(GITHUB_EVENT_NAME, BASE_SHA);
	console.error("Selected checks and publication inputs", plan);
	for (const [key, selected] of Object.entries(plan)) {
		console.log(`${key}=${selected}`);
	}
}
