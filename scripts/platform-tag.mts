import { execFileSync } from "node:child_process";

/** Each native target has an independent release series. Reruns never retag a commit. */
export function nextPlatformTag(platform: "swift" | "kotlin", tags: string[], existing: string[]) {
	const version = platform === "swift" ? /^swift-v0\.1\.(\d+)$/ : /^kotlin-v0\.1\.(\d+)$/;
	if (existing.some((tag) => version.test(tag))) return undefined;

	let patch = 0;
	for (const tag of tags) {
		const match = version.exec(tag);
		if (match) patch = Math.max(patch, Number(match[1]) + 1);
	}
	return `${platform}-v0.1.${patch}`;
}

if (import.meta.main) {
	const platform = process.argv[2];
	if (platform !== "swift" && platform !== "kotlin") throw new Error("Expected swift or kotlin");
	const list = (...args: string[]) =>
		execFileSync("git", ["tag", "--list", ...args], { encoding: "utf8" }).split("\n");
	const tag = nextPlatformTag(platform, list(), list("--points-at", "HEAD"));
	if (tag) console.log(tag);
}
