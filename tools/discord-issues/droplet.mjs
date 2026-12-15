import { createServer } from "node:http";
import { Readable } from "node:stream";
import { pathToFileURL } from "node:url";
import { DatabaseSync } from "node:sqlite";
import { handle, ReportGate } from "./worker.mjs";

export function localGate(path) {
  const db = new DatabaseSync(path);
  db.exec("PRAGMA busy_timeout=1000; PRAGMA journal_mode=WAL");
  let timer;
  const storage = {
    sql: { exec(source, ...args) {
      const s = db.prepare(source);
      if (source.startsWith("SELECT")) return { toArray: () => s.all(...args), one: () => s.get(...args) };
      s.run(...args);
    } },
    transactionSync(fn) {
      db.exec("BEGIN IMMEDIATE");
      try {
        const result = fn();
        db.exec("COMMIT");
        return result;
      } catch (err) {
        db.exec("ROLLBACK");
        throw err;
      }
    },
    async setAlarm(at) {
      clearTimeout(timer);
      timer = setTimeout(() => gate.alarm().catch(() => console.error("Unable to expire report rate entries.")),
        Math.max(1, at - Date.now()));
      timer.unref();
    },
  };
  const gate = new ReportGate({ storage });
  void gate.alarm().catch(() => console.error("Unable to initialise report rate expiry."));
  return {
    binding: { idFromName: (name) => name, get: () => ({ fetch: (url, init) => gate.fetch(new Request(url, init)) }) },
    close() { clearTimeout(timer); db.close(); },
  };
}

export function reportServer(env, outbound = fetch) {
  return createServer({ requestTimeout: 8000, headersTimeout: 5000, maxHeaderSize: 8192 }, async (incoming, outgoing) => {
    if (incoming.url === "/healthz" && incoming.method === "GET") {
      outgoing.writeHead(200, { "Content-Type": "text/plain", "Cache-Control": "no-store" }).end("ok\n");
      return;
    }
    if (incoming.url !== "/discord/interactions" || incoming.method !== "POST") {
      outgoing.writeHead(incoming.url === "/discord/interactions" ? 405 : 404).end();
      return;
    }
    if (!incoming.headers["x-signature-ed25519"] || !incoming.headers["x-signature-timestamp"]) {
      outgoing.writeHead(401, { Connection: "close" }).end();
      return;
    }
    if (Number(incoming.headers["content-length"]) > 32768) {
      outgoing.writeHead(413, { Connection: "close" }).end();
      return;
    }
    incoming.setTimeout(6500, () => incoming.destroy());
    try {
      const request = new Request("http://localhost/discord/interactions", {
        method: "POST", headers: incoming.headers, body: Readable.toWeb(incoming), duplex: "half",
      });
      const ctx = { waitUntil(promise) { void promise.catch(() => console.error("Report work did not complete.")); } };
      const answer = await handle(request, env, ctx, outbound);
      outgoing.writeHead(answer.status, Object.fromEntries(answer.headers));
      outgoing.end(Buffer.from(await answer.arrayBuffer()));
    } catch {
      if (!outgoing.headersSent) outgoing.writeHead(500);
      outgoing.end();
    }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const env = process.env;
  if (!/^[a-f0-9]{64}$/i.test(env.DISCORD_PUBLIC_KEY ?? "")) {
    console.error("Set DISCORD_PUBLIC_KEY to the application's 64-character public key.");
    process.exit(1);
  }
  if (env.REPORTS_ENABLED === "true" &&
      (!env.GITHUB_ISSUES_TOKEN || [env.DISCORD_APPLICATION_ID, env.DISCORD_GUILD_ID, env.DISCORD_ISSUES_CHANNEL_ID].some(
        (id) => !/^\d{16,22}$/.test(id ?? "")))) {
    console.error("Set the GitHub token and all three Discord IDs before enabling reports.");
    process.exit(1);
  }
  const port = Number(env.REPORT_PORT ?? 8765);
  if (!Number.isInteger(port) || port < 1024 || port > 65535) process.exit(1);
  const gate = localGate(env.REPORT_DB ?? "/data/reservations.sqlite");
  const server = reportServer({ ...env, REPORT_GATE: gate.binding });
  server.listen(port, env.REPORT_BIND ?? "127.0.0.1", () => console.log("SKT report server ready."));
  for (const signal of ["SIGTERM", "SIGINT"]) {
    process.once(signal, () => server.close(() => gate.close()));
  }
}
