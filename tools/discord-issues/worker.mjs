const REPO = "JPLuker/SpaghettiKartTour";
const MODAL = "kart-report-v1";
const MAX_BODY = 32 * 1024;
const ONE_HOUR = 60 * 60 * 1000;
const RATE_LIMIT = 6;
const encoder = new TextEncoder();
const snowflake = (value) => typeof value === "string" && /^\d{16,22}$/.test(value);
const reply = (type, data) => Response.json(data ? { type, data } : { type });
const privateReply = (content) => reply(4, { content, flags: 64, allowed_mentions: { parse: [] } });

function hexBytes(value, size) {
  if (typeof value !== "string" || value.length !== size * 2 || !/^[0-9a-f]+$/i.test(value)) return null;
  return Uint8Array.from(value.match(/../g), (byte) => Number.parseInt(byte, 16));
}

async function readBody(request) {
  if (!request.body || Number(request.headers.get("content-length")) > MAX_BODY) return null;
  const reader = request.body.getReader();
  const data = new Uint8Array(MAX_BODY);
  let size = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) return data.subarray(0, size);
      if (size + value.length > MAX_BODY) {
        await reader.cancel();
        return null;
      }
      data.set(value, size);
      size += value.length;
    }
  } finally {
    reader.releaseLock();
  }
}

export async function verifyDiscord(request, key, body, now = Date.now()) {
  const timestamp = request.headers.get("x-signature-timestamp") ?? "";
  const signature = hexBytes(request.headers.get("x-signature-ed25519"), 64);
  const publicKey = hexBytes(key, 32);
  if (!signature || !publicKey || !/^\d{10}$/.test(timestamp) ||
      Math.abs(now - Number(timestamp) * 1000) > 5 * 60 * 1000) return false;
  const prefix = encoder.encode(timestamp);
  const payload = new Uint8Array(prefix.length + body.length);
  payload.set(prefix);
  payload.set(body, prefix.length);
  try {
    const keyObject = await crypto.subtle.importKey("raw", publicKey, "Ed25519", false, ["verify"]);
    return await crypto.subtle.verify("Ed25519", keyObject, signature, payload);
  } catch {
    return false;
  }
}

const input = (id, label, description, style, min, max) => ({
  type: 18, label, description,
  component: { type: 4, custom_id: id, style, min_length: min, max_length: max, required: true },
});
const form = () => reply(9, {
  custom_id: MODAL,
  title: "File a PUBLIC GitHub issue",
  components: [
    input("title", "Short title", "Describe the problem in a few words.", 1, 8, 100),
    input("details", "What happened?", "Include steps to reproduce, build and device. No private info, credentials or logs.", 2, 20, 1500),
    input("consent", "Consent: type PUBLIC", "Your title and details will be visible to anyone on GitHub.", 1, 6, 6),
  ],
});

function readFields(components) {
  const fields = new Map();
  if (!Array.isArray(components) || components.length !== 3) return fields;
  for (const entry of components) {
    const part = entry?.type === 18 ? entry.component :
      entry?.type === 1 && entry.components?.length === 1 ? entry.components[0] : null;
    if (part?.type !== 4 || typeof part.custom_id !== "string" || typeof part.value !== "string" ||
        fields.has(part.custom_id)) return new Map();
    fields.set(part.custom_id, part.value.trim());
  }
  return fields;
}

export function issuePayload(title, details) {
  // Plain text: no mention pings, Markdown tricks, or automatic user metadata.
  const plain = (s) => s.replaceAll("@", "＠").replaceAll("`", "＇")
    .replace(/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/g, "")
    .replace(/\r\n?/g, "\n");
  return {
    title: plain(title).replace(/\s+/gu, " ").trim(),
    body: "Submitted with consent through the Discord issue form.\n\n```text\n" + plain(details) + "\n```",
  };
}

async function patchOriginal(interaction, message, outbound) {
  // Never log the interaction token or outbound response contents.
  await outbound(`https://discord.com/api/v10/webhooks/${interaction.application_id}/${encodeURIComponent(interaction.token)}/messages/@original`, {
    method: "PATCH", redirect: "error", signal: AbortSignal.timeout(8000),
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ content: message, allowed_mentions: { parse: [] } }),
  });
}

async function processReport(interaction, env, issue, outbound = fetch) {
  let message;
  try {
    const stub = env.REPORT_GATE.get(env.REPORT_GATE.idFromName("kart-reports"));
    const reservation = await stub.fetch("https://internal/reserve", {
      method: "POST", body: interaction.id,
    });
    if (reservation.status === 409) return; // Original delivery owns the reply.
    if (reservation.status === 429) {
      message = "Too many reports were submitted recently. Please try again later.";
    } else if (!reservation.ok) {
      message = "The report isn't available right now. Nothing was sent to GitHub.";
    } else {
      const result = await outbound(`https://api.github.com/repos/${REPO}/issues`, {
        method: "POST", redirect: "error", signal: AbortSignal.timeout(8000),
        headers: {
          "Authorization": `Bearer ${env.GITHUB_ISSUES_TOKEN}`, "Accept": "application/vnd.github+json",
          "Content-Type": "application/json", "User-Agent": "SpaghettiKartTour-Discord-Reports",
        },
        body: JSON.stringify(issue),
      });
      if (result.status !== 201) {
        message = "GitHub did not confirm the issue. Check the public issue list before submitting again.";
      } else {
        const { number } = await result.json();
        message = Number.isSafeInteger(number) && number > 0
          ? `Public GitHub issue created: https://github.com/${REPO}/issues/${number}`
          : "GitHub accepted the issue. Check the public issue list for its link.";
      }
    }
  } catch {
    message = "Could not confirm the report. Check the public issue list before submitting again.";
  }
  try {
    await patchOriginal(interaction, message, outbound);
  } catch {
    // Never retry a GitHub issue POST when only the Discord reply failed.
  }
}

export async function handle(request, env, ctx, outbound = fetch) {
  if (new URL(request.url).pathname !== "/discord/interactions") return new Response(null, { status: 404 });
  if (request.method !== "POST") return new Response(null, { status: 405 });
  const data = await readBody(request);
  if (!data) return new Response(null, { status: 413 });
  if (!await verifyDiscord(request, env.DISCORD_PUBLIC_KEY, data)) return new Response(null, { status: 401 });
  let interaction;
  try { interaction = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(data)); } catch {
    return new Response(null, { status: 400 });
  }
  if (!interaction || typeof interaction !== "object") return new Response(null, { status: 400 });
  if (interaction.type === 1) return reply(1);
  if (!snowflake(env.DISCORD_APPLICATION_ID) || !snowflake(env.DISCORD_GUILD_ID) ||
      !snowflake(env.DISCORD_ISSUES_CHANNEL_ID) || interaction.application_id !== env.DISCORD_APPLICATION_ID ||
      interaction.guild_id !== env.DISCORD_GUILD_ID ||
      (interaction.channel_id ?? interaction.channel?.id) !== env.DISCORD_ISSUES_CHANNEL_ID) {
    return privateReply("Use /report in the project's #issues channel.");
  }
  if (env.REPORTS_ENABLED !== "true" || !env.GITHUB_ISSUES_TOKEN || !env.REPORT_GATE) {
    return privateReply("Public issue reporting isn't enabled yet.");
  }
  if (interaction.type === 2 && interaction.data?.name === "report") return form();
  if (interaction.type !== 5 || interaction.data?.custom_id !== MODAL || !snowflake(interaction.id) ||
      typeof interaction.token !== "string" || !/^[A-Za-z0-9+/_=.-]{10,512}$/.test(interaction.token)) {
    return privateReply("That report form is not recognised. Open a new one with /report.");
  }
  const fields = readFields(interaction.data.components);
  const title = fields.get("title") ?? "";
  const details = fields.get("details") ?? "";
  if (fields.get("consent") !== "PUBLIC" || title.length < 8 || title.length > 100 ||
      details.length < 20 || details.length > 1500) {
    return privateReply("Nothing was posted. Run /report again with a title, details, and PUBLIC consent.");
  }
  const issue = issuePayload(title, details);
  if (!issue.title) return privateReply("Nothing was posted. Please give your report a plain-text title.");
  ctx.waitUntil(processReport(interaction, env, issue, outbound));
  return reply(5, { flags: 64 });
}

export default { fetch(request, env, ctx) { return handle(request, env, ctx); } };

export class ReportGate {
  constructor(ctx) {
    this.storage = ctx.storage;
    this.sql = ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS reservations (id TEXT PRIMARY KEY, at INTEGER NOT NULL)");
  }

  async fetch(request) {
    if (new URL(request.url).pathname !== "/reserve" || request.method !== "POST") {
      return new Response(null, { status: 404 });
    }
    const id = await request.text();
    if (!snowflake(id)) return new Response(null, { status: 400 });
    const now = Date.now();
    const status = this.storage.transactionSync(() => {
      this.sql.exec("DELETE FROM reservations WHERE at <= ?", now - ONE_HOUR);
      if (this.sql.exec("SELECT id FROM reservations WHERE id = ?", id).toArray().length) return 409;
      if (this.sql.exec("SELECT count(*) AS n FROM reservations").one().n >= RATE_LIMIT) return 429;
      this.sql.exec("INSERT INTO reservations (id, at) VALUES (?, ?)", id, now);
      return 204;
    });
    // Delete the bounded, non-user-identifying reservations even if traffic stops.
    if (status === 204) await this.storage.setAlarm(now + ONE_HOUR);
    return new Response(null, { status });
  }

  async alarm() {
    const now = Date.now();
    this.sql.exec("DELETE FROM reservations WHERE at <= ?", now - ONE_HOUR);
    const { latest } = this.sql.exec("SELECT max(at) AS latest FROM reservations").one();
    if (latest !== null) await this.storage.setAlarm(latest + ONE_HOUR);
  }
}
