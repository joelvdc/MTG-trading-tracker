"use client";

import { useEffect, useState } from "react";
import { api } from "./api";

interface ConnectorInfo {
  on: boolean;
  createdAt?: number;
  uses?: number;
  lastUsed?: number | null;
}

const date = (ms: number) => new Date(ms).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });

/** Settings → Claude connector: a secret address that lets Claude read (never change) the collection, decks and wishlist. */
export function ConnectorPanel() {
  const [info, setInfo] = useState<ConnectorInfo | null>(null);
  const [url, setUrl] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function load() {
    api<ConnectorInfo>("/api/account/connector").then((r) => {
      if (!r.ok) return setError(r.data.error ?? "Could not read this setting.");
      setInfo(r.data);
    });
  }
  useEffect(load, []);

  async function act(action: "new" | "remove") {
    if (action === "new" && info?.on && !window.confirm("Make a new address? The old one stops working.")) return;
    if (action === "remove" && !window.confirm("Remove the address? Claude can no longer read your cards.")) return;
    setBusy(true);
    setError(null);
    setCopied(false);
    const r = await api<{ url?: string }>("/api/account/connector", { action });
    setBusy(false);
    if (!r.ok) return setError(r.data.error ?? "That didn't work.");
    setUrl(action === "new" ? (r.data.url ?? null) : null);
    load();
  }

  async function copy() {
    if (!url) return;
    await navigator.clipboard.writeText(url);
    setCopied(true);
  }

  return (
    <section className="card stack">
      <h2 className="section-head">Claude connector</h2>
      {!info && !error && <p className="muted small">Loading…</p>}
      {url && (
        <div className="stack tight">
          <code className="connector-url">{url}</code>
          <div className="controls">
            <button className="btn primary" onClick={copy}>
              {copied ? "✓ Copied" : "Copy address"}
            </button>
            <span className="muted small">Shown once. Keep it secret.</span>
          </div>
        </div>
      )}
      {info?.on && !url && (
        <p className="small">
          Made {date(info.createdAt ?? 0)} · used {info.uses ?? 0} time{info.uses === 1 ? "" : "s"}
          {info.lastUsed ? ` · last ${date(info.lastUsed)}` : ""}
        </p>
      )}
      {info && (
        <div className="controls">
          <button className={info.on ? "btn" : "btn primary"} disabled={busy} onClick={() => act("new")}>
            {info.on ? "New address" : "Make an address"}
          </button>
          {info.on && (
            <button className="btn" disabled={busy} onClick={() => act("remove")}>
              Remove
            </button>
          )}
        </div>
      )}
      {error && <div className="bar error">{error}</div>}
    </section>
  );
}
