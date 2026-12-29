import semver from "semver";

type RegistryPackage = {
	name: string;
	"dist-tags": { latest: string };
	versions: Record<
		string,
		{
			name: string;
			version: string;
			gitHead: string;
			dependencies?: Record<string, string>;
		}
	>;
};

/** A retry can skip an immutable version only when it matches this release. */
export function needsPublish(name: string, version: string, sha: string, pkg: RegistryPackage) {
	const latest = pkg["dist-tags"].latest;
	if (pkg.name !== name || semver.valid(version) !== version || semver.gt(latest, version)) {
		throw new Error(`Cannot publish ${name}@${version} over ${pkg.name}@${latest}`);
	}
	const existing = pkg.versions[version];
	if (existing === undefined && latest !== version) return true;
	if (
		latest !== version ||
		existing?.name !== name ||
		existing.version !== version ||
		existing.gitHead !== sha ||
		(name === "html-flip-book-react" && existing.dependencies?.["html-flip-book-vanilla"] !== version)
	) {
		throw new Error(`Published ${name}@${version} does not match the release at ${sha}`);
	}
	return false;
}

if (import.meta.main) {
	const [version, sha] = process.argv.slice(2);
	for (const kind of ["vanilla", "react"]) {
		const name = `html-flip-book-${kind}`;
		const response = await fetch(`https://registry.npmjs.org/${name}`, {
			redirect: "error",
			signal: AbortSignal.timeout(30000),
		});
		if (!response.ok) throw new Error(`npm lookup for ${name} returned HTTP ${response.status}`);
		console.log(`${kind}=${needsPublish(name, version, sha, await response.json())}`);
	}
}
