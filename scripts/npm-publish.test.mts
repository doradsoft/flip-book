import { expect, it } from "vitest";
import { needsPublish } from "./npm-publish.mts";

const vanilla = "html-flip-book-vanilla";
const react = "html-flip-book-react";
const sha = "a".repeat(40);
const version = "0.1.4";

function published(name: string, release = version) {
	const dependencies = name === react ? { [vanilla]: release } : undefined;
	return {
		name,
		"dist-tags": { latest: release },
		versions: { [release]: { name, version: release, gitHead: sha, dependencies } },
	};
}

it("resumes after the vanilla publish and skips a completed release", () => {
	for (const name of [vanilla, react]) {
		expect(needsPublish(name, version, sha, published(name, "0.0.0-alpha.143"))).toBe(true);
		expect(needsPublish(name, version, sha, published(name))).toBe(false);
	}
});

it("rejects a different source, package, version, dependency or newer latest tag", () => {
	const check = (pkg: ReturnType<typeof published>) => needsPublish(react, version, sha, pkg);
	expect(() => check(published(vanilla))).toThrow();
	expect(() => check(published(react, "0.1.10"))).toThrow();
	for (const mismatch of [
		{ gitHead: "b".repeat(40) },
		{ version: "0.1.3" },
		{ dependencies: { [vanilla]: "^0.1.4" } },
	]) {
		const pkg = published(react);
		const [entry] = Object.values(pkg.versions);
		Object.assign(entry, mismatch);
		expect(() => check(pkg)).toThrow();
	}
});

it("rejects missing metadata for an existing latest version", () => {
	const pkg = { ...published(vanilla), versions: {} };
	expect(() => needsPublish(vanilla, version, sha, pkg)).toThrow(/Missing npm metadata/);
});
