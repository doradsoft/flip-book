import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { mergeSwiftLcov, swiftLcov } from "./swift-coverage.mts";

const phone = swiftLcov(
	[
		"/phone/swift/Sources/FlipBook/Reader.swift:",
		"  1: *",
		"  2: 4",
		"  3: 0",
		"  4: 2 [",
		"  (10, 1, 4)",
		"  ]",
		"  5: 0",
		"  11: 1",
		"/phone/swift/Tests/FlipBookTests/ReaderTests.swift:",
		"  1: 9",
	].join("\n"),
);
const tablet = swiftLcov(
	[
		"/tablet/swift/Sources/FlipBook/Spread.swift:",
		"  8: 0",
		"/tablet/swift/Sources/FlipBook/Reader.swift:",
		"  2: 0",
		"  3: 9",
		"  4: 3",
		"  5: 0",
		"  7: 2",
	].join("\n"),
);

test("union executable lines from both devices, with one hit per covered line in LH", () => {
	const expected = [
		"SF:swift/Sources/FlipBook/Reader.swift",
		"DA:2,4",
		"DA:3,9",
		"DA:4,5",
		"DA:5,0",
		"DA:7,2",
		"DA:11,1",
		"LF:6",
		"LH:5",
		"end_of_record",
		"SF:swift/Sources/FlipBook/Spread.swift",
		"DA:8,0",
		"LF:1",
		"LH:0",
		"end_of_record",
		"",
	].join("\n");
	assert.equal(mergeSwiftLcov(phone, tablet.replace(/\n/g, "\r\n")), expected);
	assert.equal(mergeSwiftLcov(tablet, phone), expected);
});

test("retain uncovered lines and distinguish same-named sources by path", () => {
	const missed = swiftLcov("/tmp/swift/Sources/Other/Reader.swift:\n  2: 0");
	assert.equal(mergeSwiftLcov(phone, missed), phone + missed);
});

test("reject a missing, truncated, misattributed or internally inconsistent family report", () => {
	for (const bad of [
		"",
		"SF:swift/Sources/FlipBook/Empty.swift\nLF:0\nLH:0\nend_of_record",
		phone.replace("end_of_record", ""),
		phone.replace("swift/Sources/", "/tmp/swift/Sources/"),
		phone.replace("swift/Sources/", "swift/Tests/"),
		phone.replace("swift/Sources/", "swift/Sources/../Tests/"),
		phone.replace("DA:2,4", "DA:0,4"),
		phone.replace("DA:2,4", "DA:2,-1"),
		phone.replace("DA:2,4", "DA:2,4.5"),
		phone.replace("DA:2,4", "DA:2,9007199254740992"),
		phone.replace("DA:2,4", "DA:4,4"),
		phone.replace("LF:5", "LF:6"),
		phone.replace("LH:3", "LH:0"),
		phone + phone,
	]) {
		assert.throws(() => mergeSwiftLcov(bad, tablet), Error, bad);
		assert.throws(() => mergeSwiftLcov(tablet, bad), Error, bad);
	}
	const maxCount = phone.replace("DA:2,4", "DA:2,9007199254740991");
	assert.throws(() => mergeSwiftLcov(phone, maxCount), /overflow/);
});

test("CLI converts xccov on stdin or merges the two simulator reports with --merge", (t) => {
	const folder = mkdtempSync(join(tmpdir(), "swift-coverage-"));
	t.after(() => rmSync(folder, { recursive: true, force: true }));
	const script = join(import.meta.dirname, "swift-coverage.mts");
	const run = (...args: string[]) =>
		spawnSync(process.execPath, [script, ...args], {
			cwd: folder,
			encoding: "utf8",
			input: "/root/swift/Sources/FlipBook/Book.swift:\n  8: 3",
		});
	const stdin = run();
	assert.equal(stdin.status, 0, stdin.stderr);
	assert.equal(
		stdin.stdout,
		"SF:swift/Sources/FlipBook/Book.swift\nDA:8,3\nLF:1\nLH:1\nend_of_record\n",
	);
	const original = process.cwd();
	try {
		process.chdir(folder);
		writeFileSync("iPhone.lcov", phone);
		const incomplete = run("--merge");
		assert.notEqual(incomplete.status, 0);
		assert.match(incomplete.stderr, /iPad\.lcov/);
		assert.equal(incomplete.stdout, "");
		writeFileSync("iPad.lcov", tablet);
	} finally {
		process.chdir(original);
	}
	const merged = run("--merge");
	assert.equal(merged.status, 0, merged.stderr);
	assert.equal(merged.stdout, mergeSwiftLcov(phone, tablet));
	for (const args of [["--unknown"], ["iPhone.lcov", "iPad.lcov"], ["--merge", "extra.lcov"]]) {
		const invalid = run(...args);
		assert.notEqual(invalid.status, 0);
		assert.match(invalid.stderr, /Usage:/);
		assert.equal(invalid.stdout, "");
	}
});
