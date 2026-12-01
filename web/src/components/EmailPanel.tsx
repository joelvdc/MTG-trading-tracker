"use client";

import { useEffect, useRef, useState } from "react";
import { api, formatDate, peek, remember } from "./api";

// The same order as lib/weekly.ts DAY_NAMES (that file is server-side).
const DAY_NAMES = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];

interface Settings {
  address: string;
  confirmed: boolean;
  enabled: boolean;
  day: number;
  lastSent: number | null;
}

/** Settings → Email: the account's own email (also for password resets) and, below it, the weekly email. */
export function EmailPanel() {
  const [loaded, setLoaded] = useState<{ settings: Settings | null; mailReady: boolean } | null>(null);
  const [address, setAddress] = useState("");
  const [day, setDay] = useState(0);
  const [enabled, setEnabled] = useState(true);
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  // Whether an answer has been put on screen already (the kept one is then no longer used).
  const shown = useRef(false);

  function load() {
    // Seen before while the website was open: show that at once; the fresh answer replaces it below.
    const k = peek<{ settings: Settings | null; mailReady: boolean }>("/api/account/email");
    if (k && !shown.current) {
      shown.current = true;
      setLoaded(k.data);
      if (k.data.settings) {
        setAddress(k.data.settings.address);
        setDay(k.data.settings.day);
        setEnabled(k.data.settings.enabled);
      }
    }
    api<{ settings: Settings | null; mailReady: boolean }>("/api/account/email").then((r) => {
      if (!r.ok) return setError(r.data.error ?? "Could not read the email settings.");
      shown.current = true;
      setLoaded(r.data);
      if (r.data.settings) {
        setAddress(r.data.settings.address);
        setDay(r.data.settings.day);
        setEnabled(r.data.settings.enabled);
      }
    });
  }
  useEffect(load, []);

  // What's on screen (after edits too) is what the next visit shows first.
  useEffect(() => {
    if (loaded) remember("/api/account/email", loaded);
  }, [loaded]);

  async function act(body: object) {
    setBusy(true);
    setError(null);
    setNote(null);
    const r = await api<{ note?: string }>("/api/account/email", body);
    setBusy(false);
    if (!r.ok) setError(r.data.error ?? "That didn't work.");
    else {
      setNote(r.data.note ?? "Saved.");
      setPassword("");
    }
    load();
  }

  const s = loaded?.settings ?? null;
  // The address is where password-reset links go, so a new one is saved with the account's password. Nothing is asked
  // before the settings have loaded (an account with no settings row does count as a new address).
  const newAddress = !!loaded && (!s || s.address.toLowerCase() !== address.trim().toLowerCase());
  const changed = !s || s.address !== address.trim() || s.day !== day || s.enabled !== enabled;
  return (
    <section className="card stack">
      <h2 className="section-head">Email</h2>
      {loaded && !loaded.mailReady && <div className="bar warn">Sending email isn&apos;t set up on the website yet.</div>}
      {error && <div className="bar error">{error}</div>}
      {note && <div className="bar">{note}</div>}
      <label className="stack tight">
        <span className="small">Your email</span>
        <input type="email" value={address} onChange={(e) => setAddress(e.target.value)} placeholder="you@example.com" autoComplete="email" />
      </label>
      {newAddress && (
        <label className="stack tight">
          <span className="small">Current password</span>
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" />
        </label>
      )}
      <h3 className="mini-head">Weekly email</h3>
      <label className="stack tight">
        <span className="small">Day</span>
        <select value={day} onChange={(e) => setDay(Number(e.target.value))}>
          {DAY_NAMES.map((n, i) => (
            <option key={n} value={i}>
              {n}
            </option>
          ))}
        </select>
      </label>
      <label className="check small">
        <input type="checkbox" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} />
        <span>Send the weekly email</span>
      </label>
      {s && (
        <p className="muted small">
          {s.confirmed ? "Address confirmed." : "Address not confirmed."}
          {s.lastSent ? ` Last sent ${formatDate(s.lastSent)}.` : ""}
        </p>
      )}
      <div className="controls">
        <button
          className="btn primary"
          disabled={busy || !address.trim() || !changed || (newAddress && !password)}
          onClick={() => act({ action: "save", address: address.trim(), day, enabled, ...(newAddress ? { password } : {}) })}
        >
          Save
        </button>
        {s && !s.confirmed && (
          <button className="btn" disabled={busy} onClick={() => act({ action: "save", address: s.address, day: s.day, enabled: s.enabled })}>
            Send confirmation again
          </button>
        )}
        {s?.confirmed && (
          <button className="btn" disabled={busy || !loaded?.mailReady} onClick={() => act({ action: "test" })}>
            Send a test email
          </button>
        )}
      </div>
    </section>
  );
}
