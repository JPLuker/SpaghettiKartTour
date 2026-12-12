import assert from "node:assert/strict";
import test from "node:test";
import { DatabaseSync } from "node:sqlite";
import { handle, ReportGate } from "./worker.mjs";

const app = "100000000000000001", guild = "100000000000000002", channel = "100000000000000003";
const endpoint = "https://local.test/discord/interactions";
const keys = await crypto.subtle.generateKey("Ed25519", true, ["sign", "verify"]);
const DISCORD_PUBLIC_KEY = Buffer.from(await crypto.subtle.exportKey("raw", keys.publicKey)).toString("hex");
const base = { application_id: app, guild_id: guild, channel_id: channel, id: "100000000000000004",
  token: "example-fake-token", member: { user: { id: "100000000000000005", username: "DO_NOT_FORWARD" } } };
const env = { DISCORD_PUBLIC_KEY, DISCORD_APPLICATION_ID: app, DISCORD_GUILD_ID: guild,
  DISCORD_ISSUES_CHANNEL_ID: channel, REPORTS_ENABLED: "true", GITHUB_ISSUES_TOKEN: "not-a-real-token" };
const fields = (consent = "PUBLIC") => [
  ["title", "@here Kart clips through wall"],
  ["details", "Go against the wall at sector five. @Someone <@123> ``` <img src=x>"],
  ["consent", consent],
].map(([id, value]) => ({ type: 18, component: { type: 4, custom_id: id, value } }));
const form = (consent) => ({ ...base, type: 5, data: { custom_id: "kart-report-v1", components: fields(consent) } });

async function request(payload, { stale = false, tampered = false, wrongSig = false } = {}) {
  const body = JSON.stringify(payload);
  const timestamp = String(Math.floor(Date.now() / 1000) - (stale ? 600 : 0));
  const signature = await crypto.subtle.sign("Ed25519", keys.privateKey, new TextEncoder().encode(timestamp + body));
  return new Request(endpoint, { method: "POST", body: tampered ? body + " " : body,
    headers: { "x-signature-timestamp": timestamp,
      "x-signature-ed25519": wrongSig ? "00".repeat(64) : Buffer.from(signature).toString("hex") } });
}

function actualGate() {
  const db = new DatabaseSync(":memory:");
  let alarm;
  const storage = {
    sql: { exec(source, ...args) {
      const s = db.prepare(source);
      if (/^SELECT/.test(source)) return { toArray: () => s.all(...args), one: () => s.get(...args) };
      s.run(...args);
    } },
    transactionSync(fn) {
      db.exec("BEGIN IMMEDIATE");
      try { const result = fn(); db.exec("COMMIT"); return result; }
      catch (error) { db.exec("ROLLBACK"); throw error; }
    },
    async setAlarm(value) { alarm = value; },
  };
  const gate = new ReportGate({ storage });
  const binding = { idFromName: (n) => n, get: () => ({ fetch: (url, init) => gate.fetch(new Request(url, init)) }) };
  return { db, gate, binding, alarm: () => alarm };
}

function setup({ status = 201 } = {}) {
  const gate = actualGate();
  const jobs = [];
  const requests = [];
  const active = { ...env, REPORT_GATE: gate.binding };
  const ctx = { waitUntil(promise) { jobs.push(promise); } };
  const outbound = async (url, init) => {
    requests.push({ url, init, json: JSON.parse(init.body) });
    if (init.method === "POST") return Response.json({ number: 42 }, { status });
    return Response.json({ ok: true });
  };
  return {
    ...gate, requests,
    async run(body, init, override) { return handle(await request(body, init), { ...active, ...override }, ctx, outbound); },
    join: () => Promise.all(jobs),
  };
}

test("verifies exact signed bytes and freshness; PING works before enablement", async () => {
  const s = setup();
  for (const init of [{stale: true}, {tampered: true}, {wrongSig: true}]) {
    assert.equal((await s.run({ type: 1 }, init)).status, 401);
  }
  assert.deepEqual(await (await s.run({ type: 1 }, {}, { REPORTS_ENABLED: "false" })).json(), {type:1});
  assert.equal(s.requests.length, 0);
});

test("command restricted to configured app, guild and channel; modal states public consent", async () => {
  const s = setup();
  const command = { ...base, type: 2, data: { name: "report" } };
  for (const where of [{channel_id:guild}, {guild_id:channel}, {application_id:channel}]) {
    const denied = await (await s.run({ ...command, ...where })).json();
    assert.equal(denied.data.flags, 64);
    assert.match(denied.data.content, /#issues/);
  }
  assert.match((await (await s.run(command, {}, {REPORTS_ENABLED:"false"})).json()).data.content, /not enabled|isn't enabled/);
  const modal = await (await s.run(command)).json();
  assert.equal(modal.type, 9);
  assert.match(modal.data.title, /PUBLIC/);
  assert.equal(modal.data.components[2].component.custom_id, "consent");
  assert.equal(s.requests.length, 0);
});

test("no-public-consent and malformed forms never leave the worker", async () => {
  const s = setup();
  assert.match((await (await s.run(form("no"))).json()).data.content, /Nothing was posted/);
  const tooLong = form();
  tooLong.data.components[1].component.value = "x".repeat(1501);
  assert.match((await (await s.run(tooLong)).json()).data.content, /Nothing was posted/);
  assert.equal(s.requests.length, 0);
});

test("consented public report defers privately, strips pings, sends no username, and is deduplicated", async () => {
  const s = setup();
  const resp = await s.run(form());
  assert.deepEqual(await resp.json(), { type: 5, data: { flags: 64 } });
  await Promise.all([s.run(form()), s.run(form())]);
  await s.join();
  assert.equal(s.requests.length, 2);
  const [gh, discord] = s.requests;
  assert.equal(gh.url, "https://api.github.com/repos/JPLuker/SpaghettiKartTour/issues");
  assert.equal(gh.init.method, "POST");
  assert.equal(gh.init.redirect, "error");
  assert.doesNotMatch(JSON.stringify(gh.json), /@|DO_NOT_FORWARD|100000000000000005/);
  assert.equal(gh.json.body.match(/```/g).length, 2);
  assert.match(discord.json.content, /\/issues\/42$/);
  assert.deepEqual(discord.json.allowed_mentions, {parse: []});
  assert.equal(s.db.prepare("SELECT count(*) AS n FROM reservations").get().n, 1);
});

test("per-hour cap is atomic, applies across reporters, and stored IDs expire", async () => {
  const s = setup();
  for (let i=10;i<17;i++) await s.run({ ...form(), id: `1000000000000000${i}` });
  await s.join();
  assert.equal(s.requests.filter((v) => v.init.method === "POST").length, 6);
  assert.equal(s.requests.filter((v) => /Too many/.test(v.json.content)).length, 1);
  assert.ok(s.alarm() > Date.now());
  s.db.prepare("UPDATE reservations SET at=0").run();
  await s.gate.alarm();
  assert.equal(s.db.prepare("SELECT count(*) AS n FROM reservations").get().n, 0);
});

test("failed GitHub publication gets a private warning and same interaction is never retried", async () => {
  const s = setup({status: 500});
  await s.run(form());
  await s.join();
  await s.run(form());
  await s.join();
  assert.equal(s.requests.length, 2);
  assert.match(s.requests[1].json.content, /did not confirm/);
});
