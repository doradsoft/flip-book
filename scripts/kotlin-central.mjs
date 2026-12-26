import { readFile } from "node:fs/promises";
import { setTimeout as delay } from "node:timers/promises";

const credentials = process.env.CENTRAL_CREDENTIALS?.trim();
if (!credentials || !/^[^:\s]+:[^\s]+$/.test(credentials)) {
	throw new Error(
		"Set CENTRAL_CREDENTIALS to the Central token's username:password in the maven-central environment.",
	);
}
const headers = { Authorization: `Bearer ${Buffer.from(credentials).toString("base64")}` };

async function portal(path, body) {
	const response = await fetch(`https://central.sonatype.com/api/v1/publisher/${path}`, {
		method: "POST",
		headers,
		body,
		redirect: "error",
		signal: AbortSignal.timeout(90000),
	});
	if (!response.ok) throw new Error(`Central Portal returned HTTP ${response.status}`);
	return response;
}

const upload = new FormData();
upload.append("bundle", new Blob([await readFile("central.zip")]), "central.zip");
const response = await portal("upload?publishingType=AUTOMATIC", upload);
const id = (await response.text()).trim();
if (!/^[0-9a-f-]{36}$/i.test(id)) throw new Error("Invalid Central Portal deployment ID");
console.log(`Central Portal deployment ${id}`);

for (let attempt = 0; attempt < 90; attempt++) {
	const result = await portal(`status?id=${id}`);
	const { deploymentState, errors } = await result.json();
	console.log(`Deployment status: ${deploymentState}`);
	if (deploymentState === "PUBLISHED") break;
	if (deploymentState === "FAILED") throw new Error(JSON.stringify(errors));
	if (attempt === 89) throw new Error(`Deployment ${id} is still pending in Central Portal`);
	await delay(15000);
}
