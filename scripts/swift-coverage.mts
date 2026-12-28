import { readFileSync } from "node:fs";
import { posix } from "node:path";

interface SwiftFile {
	path: string;
	lines: { number: number; count: number }[];
}

function sourceFile(header: string): SwiftFile | undefined {
	const path = header.match(/(?:^|\/)(swift\/Sources\/.*\.swift):$/)?.[1];
	return path ? { path, lines: [] } : undefined;
}

/** Capture executable lines only, ignoring '*' markers and branch subranges. */
function swiftFiles(archive: string) {
	const files: SwiftFile[] = [];
	let file: SwiftFile | undefined;
	for (const row of archive.split(/\r?\n/)) {
		if (row.endsWith(":")) {
			file = sourceFile(row);
			if (file) files.push(file);
			continue;
		}
		const line = row.match(/^\s*(\d+):\s+(\d+)\b/);
		if (file && line) file.lines.push({ number: Number(line[1]), count: Number(line[2]) });
	}
	return files;
}

function renderLcov(files: SwiftFile[]) {
	const records: string[] = [];
	for (const { path, lines } of files) {
		records.push(`SF:${path}`);
		for (const { number, count } of lines) records.push(`DA:${number},${count}`);
		const hit = lines.filter((line) => line.count > 0).length;
		records.push(`LF:${lines.length}`, `LH:${hit}`, "end_of_record");
	}
	return records.join("\n") + "\n";
}

/** Convert xccov's archive to Codecov line coverage, excluding tests and external packages. */
export function swiftLcov(archive: string) {
	const files = swiftFiles(archive);
	if (!files.some((file) => file.lines.length > 0)) {
		throw new Error("No executable Swift package lines found in xccov output");
	}
	return renderLcov(files);
}

function readSourcePath(header: string) {
	const path = header.match(/^SF:(swift\/Sources\/.+\.swift)$/)?.[1];
	if (!path || path.includes("\\") || posix.normalize(path) !== path) {
		throw new Error(`Invalid Swift source path: ${header}`);
	}
	return path;
}

function readLine(row: string, path: string) {
	const match = /^DA:(\d+),(\d+)$/.exec(row);
	const number = Number(match?.[1]);
	const count = Number(match?.[2]);
	if (!Number.isSafeInteger(number) || number < 1 || !Number.isSafeInteger(count)) {
		throw new Error(`Invalid line coverage for ${path}: ${row}`);
	}
	return { number, count };
}

/** Accept only the package-relative line records emitted by swiftLcov. */
function readRecord(rows: string[]) {
	const path = readSourcePath(rows[0]);
	const lines = new Map<number, number>();
	let hits = 0;
	for (const row of rows.slice(1, -2)) {
		const { number, count } = readLine(row, path);
		if (lines.has(number)) throw new Error(`Duplicate line ${number} in ${path}`);
		lines.set(number, count);
		if (count > 0) hits++;
	}
	if (rows.at(-2) !== `LF:${lines.size}` || rows.at(-1) !== `LH:${hits}`) {
		throw new Error(`Incorrect LCOV totals for ${path}`);
	}
	return { path, lines };
}

function readFamily(report: string) {
	const files = new Map<string, Map<number, number>>();
	const records = report.trimEnd().split(/^end_of_record\r?$/m);
	if (records.pop() !== "") throw new Error("Incomplete Swift LCOV record");
	for (const record of records) {
		const { path, lines } = readRecord(record.trim().split(/\r?\n/));
		if (files.has(path)) throw new Error(`Duplicate Swift LCOV record for ${path}`);
		files.set(path, lines);
	}
	if (![...files.values()].some((lines) => lines.size > 0)) {
		throw new Error("No executable Swift package lines found in LCOV report");
	}
	return files;
}

/** Count each executable source line once, adding its execution counts across both simulators. */
export function mergeSwiftLcov(phone: string, tablet: string) {
	const combined = readFamily(phone);
	for (const [path, lines] of readFamily(tablet)) {
		const totals = combined.get(path) ?? new Map<number, number>();
		for (const [number, count] of lines) {
			const sum = (totals.get(number) ?? 0) + count;
			if (!Number.isSafeInteger(sum)) throw new Error(`Hit count overflow at ${path}:${number}`);
			totals.set(number, sum);
		}
		combined.set(path, totals);
	}
	const files = [...combined].map(([path, counts]) => ({
		path,
		lines: [...counts].sort(([a], [b]) => a - b).map(([number, count]) => ({ number, count })),
	}));
	return renderLcov(files.sort((a, b) => a.path.localeCompare(b.path)));
}

function main(args: string[]) {
	if (!args.length) return swiftLcov(readFileSync(0, "utf8"));
	if (args.length !== 1 || args[0] !== "--merge") {
		throw new Error("Usage: node scripts/swift-coverage.mts [--merge]");
	}
	return mergeSwiftLcov(readFileSync("iPhone.lcov", "utf8"), readFileSync("iPad.lcov", "utf8"));
}

if (import.meta.main) process.stdout.write(main(process.argv.slice(2)));
