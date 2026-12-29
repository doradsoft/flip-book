import { createHash } from "node:crypto";
import { readFile } from "node:fs/promises";
import { setTimeout as delay } from "node:timers/promises";

const credentials = process.env.CENTRAL_CREDENTIALS?.trim();
if (!credentials || !/^[^:\s]+:[^\s]+$/.test(credentials)) {
	throw new Error(
		"Set CENTRAL_CREDENTIALS to the Central token's username:password in the maven-central environment.",
	);
}
const headers = { Authorization: `Bearer ${Buffer.from(credentials).toString("base64")}` };

function requestOptions() {
	return { method: "POST", headers, redirect: "error", signal: AbortSignal.timeout(90000) };
}

function checkResponse(response) {
	if (!response.ok) throw new Error(`Central Portal returned HTTP ${response.status}`);
}

// A rerun of master CI can follow a successful Central upload. An immutable
// version is complete only if the public artifacts match the staged files.
async function alreadyPublished(version) {
	const checksums = new Set((await readFile("central.sha256", "utf8")).trim().split("\n"));
	const path = `io/github/doradsoft/flip-book/${version}`;
	for (const suffix of [".pom", ".aar", ".module", "-sources.jar", "-javadoc.jar"]) {
		const file = `${path}/flip-book-${version}${suffix}`;
		const result = await fetch(`https://repo.maven.apache.org/maven2/${file}`, {
			redirect: "error",
			signal: AbortSignal.timeout(30000),
		});
		if (suffix === ".pom" && result.status === 404) return false;
		checkResponse(result);
		const digest = createHash("sha256")
			.update(Buffer.from(await result.arrayBuffer()))
			.digest("hex");
		if (!checksums.has(`${digest}  staged/${file}`)) {
			throw new Error(`Maven Central already contains different bytes for ${file}`);
		}
	}
	return true;
}

if (
	(Number(process.env.GITHUB_RUN_ATTEMPT) > 1 ||
		process.env.GITHUB_EVENT_NAME === "workflow_dispatch") &&
	(await alreadyPublished(process.env.RELEASE_VERSION))
) {
	console.log("Maven Central already contains this release");
	process.exit(0);
}

const upload = new FormData();
upload.append("bundle", new Blob([await readFile("central.zip")]), "central.zip");
const response = await fetch(
	"https://central.sonatype.com/api/v1/publisher/upload?publishingType=AUTOMATIC",
	{ ...requestOptions(), body: upload },
);
checkResponse(response);
const id = (await response.text()).trim();
const deploymentId = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
if (!deploymentId.test(id)) {
	throw new Error("Invalid Central Portal deployment ID");
}
console.log(`Central Portal deployment ${id}`);

const statusUrl = new URL("https://central.sonatype.com/api/v1/publisher/status");
statusUrl.searchParams.set("id", id);
for (let attempt = 0; attempt < 90; attempt++) {
	const result = await fetch(statusUrl, requestOptions());
	checkResponse(result);
	const { deploymentState, errors } = await result.json();
	console.log(`Deployment status: ${deploymentState}`);
	if (deploymentState === "PUBLISHED") break;
	if (deploymentState === "FAILED") throw new Error(JSON.stringify(errors));
	if (attempt === 89) throw new Error(`Deployment ${id} is still pending in Central Portal`);
	await delay(15000);
}
