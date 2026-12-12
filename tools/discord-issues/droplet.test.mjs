import assert from "node:assert/strict";
import { once } from "node:events";
import test from "node:test";
import { localGate, reportServer } from "./droplet.mjs";

test("droplet HTTP entry point responds locally, rejects unsigned requests and accepts a signed Discord PING", async (t) => {
  const keys = await crypto.subtle.generateKey("Ed25519", true, ["sign", "verify"]);
  const key = Buffer.from(await crypto.subtle.exportKey("raw", keys.publicKey)).toString("hex");
  const gate = localGate(":memory:");
  const server = reportServer({ REPORTS_ENABLED: "false", DISCORD_PUBLIC_KEY: key, REPORT_GATE: gate.binding },
    () => assert.fail("No external calls while disabled"));
  server.listen(0, "127.0.0.1");
  t.after(async () => { await new Promise((resolve) => server.close(resolve)); gate.close(); });
  await once(server, "listening");
  const url = `http://127.0.0.1:${server.address().port}`;
  assert.equal(await (await fetch(url + "/healthz")).text(), "ok\n");
  const body = '{"type":1}';
  assert.equal((await fetch(url + "/discord/interactions", { method: "POST", body })).status, 401);
  const timestamp = String(Math.floor(Date.now() / 1000));
  const signature = await crypto.subtle.sign("Ed25519", keys.privateKey, new TextEncoder().encode(timestamp + body));
  const headers = { "x-signature-timestamp": timestamp, "x-signature-ed25519": Buffer.from(signature).toString("hex") };
  const reply = await fetch(url + "/discord/interactions", { method: "POST", headers, body });
  assert.deepEqual(await reply.json(), { type: 1 });
  assert.equal((await fetch(url + "/discord/interactions", { method: "POST", headers, body: " ".repeat(32769) })).status, 413);
});
