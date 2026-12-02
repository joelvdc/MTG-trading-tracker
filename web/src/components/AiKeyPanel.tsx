"use client";

import { useEffect, useState } from "react";
import { api, formatDate } from "./api";
import { AI_MODEL_KEY, AI_SERVICE_KEY } from "./DeckNotes";

/** The three daily limits, as Settings → AI key keeps them. */
interface AiLimits {
  primer: number;
  rules: number;
  upgrades: number;
}

/** The three AI features that keep a default model. */
type ModelFeature = "primer" | "rules" | "upgrades";

/** One feature's saved default model: the service and the model id it writes with. */
interface AiModelChoice {
  provider: string;
  model: string;
}

/** What GET /api/account/aikey answers. */
interface AiKeyInfo {
  usesWebsiteKey: boolean;
  websiteKeySet: boolean;
  /** The service the website's own key belongs to ("Mistral", "OpenCode Go"), or null when it has none. */
  websiteProvider: string | null;
  /** Every service the website has a key for ("Mistral", "OpenCode Go"), in the order the owner can pick between them. */
  websiteProviders: string[];
  providers: { id: string; label: string }[];
  saved: { provider: string; label: string; last4: string; savedAt: number } | null;
  unreadable: boolean;
  /** How many AI requests a day this account allows itself. */
  limits: AiLimits;
  /** The most any of them can be set to. */
  maxLimit: number;
  /** The default model each feature writes with; one that isn't there starts on its service's own default. */
  models: Partial<Record<ModelFeature, AiModelChoice>>;
  /** The services this account can pick a default model from: the website's keys for the owner, else the one its key is for. */
  modelServices: { id: string; label: string }[];
}

/** What GET /api/ai/models answers, as far as the default-model rows need it. */
interface AiModelList {
  models?: string[];
  /** What the dialog starts on: the primer's saved model when the service still lists it. */
  defaultModel?: string;
  /** The service's own default model, which is what a row of any feature falls back to. */
  serviceDefault?: string;
}

/** The three rows of the "Default models" block, in the order they are shown. */
const MODEL_FEATURES: { id: ModelFeature; label: string }[] = [
  { id: "primer", label: "Primer" },
  { id: "rules", label: "Rules" },
  { id: "upgrades", label: "Recommendations & upgrades" },
];

/** One row of the "Default models" block. */
interface ModelRow {
  /** The service the row's list comes from. */
  provider: string;
  /** The model the account saved for this feature; null while it writes with the service's own default. */
  saved: string | null;
  /** What the model select shows: the saved model, or the service's default. */
  model: string;
  /** The service's models, empty until they arrive. */
  models: string[];
  /** The service's own default model (not the primer's saved one): the row falls back to it, and saving it resets. */
  defaultModel: string | null;
  loading: boolean;
}

/** Settings → AI key: the account's own key for Write with AI (OpenCode Go, Mistral or OpenRouter), its daily limits and
 *  the model each AI feature starts on. */
export function AiKeyPanel() {
  const [info, setInfo] = useState<AiKeyInfo | null>(null);
  const [provider, setProvider] = useState("");
  const [key, setKey] = useState("");
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  /** The "Default models" rows; null until the panel has read the account's choices. */
  const [rows, setRows] = useState<Record<ModelFeature, ModelRow> | null>(null);

  /** One feature's row as it starts: the model it has saved, or its first service's list. */
  function startRow(data: AiKeyInfo, feature: ModelFeature): ModelRow {
    const saved = data.models[feature] ?? null;
    // A choice saved for a service this account can't use any more (it replaced its key) is not shown.
    const known = saved !== null && data.modelServices.some((s) => s.id === saved.provider) ? saved : null;
    return {
      provider: known?.provider ?? data.modelServices[0]?.id ?? "",
      saved: known?.model ?? null,
      model: known?.model ?? "",
      models: [],
      defaultModel: null,
      // The row waits for its list: a saved model only counts as no-longer-offered once the list is there.
      loading: true,
    };
  }

  /** Fills one row from its service's list; an answer for a service the row no longer shows is dropped. */
  async function loadRow(feature: ModelFeature, service: string): Promise<void> {
    const r = await api<AiModelList>(`/api/ai/models?provider=${encodeURIComponent(service)}`);
    const models = r.ok ? (r.data.models ?? []) : [];
    // The row's default is the service's own, never the primer's saved model the dialog starts on.
    const serviceDefault = r.ok ? (r.data.serviceDefault ?? r.data.defaultModel ?? null) : null;
    setRows((cur) => {
      if (cur === null || cur[feature].provider !== service) return cur;
      const row = cur[feature];
      return { ...cur, [feature]: { ...row, models, defaultModel: serviceDefault, model: row.model || serviceDefault || models[0] || "", loading: false } };
    });
  }

  // Always read fresh: the panel has no kept answer to show first.
  async function load(): Promise<void> {
    const r = await api<AiKeyInfo>("/api/account/aikey");
    if (!r.ok) return setError(r.data.error ?? "Could not read your AI key.");
    setInfo(r.data);
    setProvider(r.data.saved?.provider ?? r.data.providers[0]?.id ?? "");
    const started = Object.fromEntries(MODEL_FEATURES.map((f) => [f.id, startRow(r.data, f.id)])) as Record<ModelFeature, ModelRow>;
    setRows(started);
    // The lists come after, so the block is there at once and each row fills in when its service answers.
    for (const f of MODEL_FEATURES) if (started[f.id].provider !== "") void loadRow(f.id, started[f.id].provider);
  }
  useEffect(() => {
    void load();
  }, []);

  async function save() {
    setBusy(true);
    setError(null);
    setNote(null);
    const r = await api<{ note?: string }>("/api/account/aikey", { action: "save", provider, key: key.trim() });
    setBusy(false);
    if (!r.ok) return setError(r.data.error ?? "That didn't work.");
    setKey("");
    setNote(r.data.note ?? "Saved.");
    void load();
  }

  async function remove() {
    if (!window.confirm("Remove your AI key from this website?")) return;
    setBusy(true);
    setError(null);
    setNote(null);
    const r = await api<{ note?: string }>("/api/account/aikey", { action: "remove" });
    setBusy(false);
    if (!r.ok) return setError(r.data.error ?? "That didn't work.");
    setNote(r.data.note ?? "Removed.");
    void load();
  }

  /** One of the three limits as it is typed: a whole number from 0 to the most allowed. */
  function setLimit(name: keyof AiLimits, value: string) {
    const most = info?.maxLimit ?? 1000;
    const n = Math.max(0, Math.min(most, Math.round(Number(value) || 0)));
    setInfo((i) => (i === null ? i : { ...i, limits: { ...i.limits, [name]: n } }));
  }

  async function saveLimits() {
    if (info === null) return;
    setBusy(true);
    setError(null);
    setNote(null);
    const r = await api<{ note?: string }>("/api/account/aikey", { action: "limits", ...info.limits });
    setBusy(false);
    if (!r.ok) return setError(r.data.error ?? "That didn't work.");
    setNote(r.data.note ?? "Saved.");
    void load();
  }

  /** A different service for one row: its list is read again, and nothing is kept until Save. */
  async function pickService(feature: ModelFeature, service: string) {
    setRows((cur) => (cur === null ? cur : { ...cur, [feature]: { provider: service, saved: null, model: "", models: [], defaultModel: null, loading: true } }));
    await loadRow(feature, service);
  }

  function pickModel(feature: ModelFeature, model: string) {
    setRows((cur) => (cur === null ? cur : { ...cur, [feature]: { ...cur[feature], model } }));
  }

  /** Keeps one row's model (or, with [reset] or the service's own default left in place, forgets it). */
  async function saveModel(feature: ModelFeature, reset: boolean) {
    const row = rows?.[feature];
    if (!row) return;
    setBusy(true);
    setError(null);
    setNote(null);
    const r = await api<{ note?: string }>(
      "/api/account/aikey",
      reset || row.model === "" || row.model === row.defaultModel
        ? { action: "models", feature, reset: true }
        : { action: "models", feature, provider: row.provider, model: row.model },
    );
    setBusy(false);
    if (!r.ok) return setError(r.data.error ?? "That didn't work.");
    // The deck page's dialog starts on the primer's saved model, but it remembers the model and service picked there:
    // forgetting both is what makes it start on this one (it remembers them again as soon as a primer is written).
    if (feature === "primer") {
      try {
        localStorage.removeItem(AI_MODEL_KEY);
        localStorage.removeItem(AI_SERVICE_KEY);
      } catch {
        // Nothing was remembered, or the browser won't say: the dialog keeps what it had.
      }
    }
    setNote(r.data.note ?? "Saved.");
    void load();
  }

  return (
    <section className="card stack">
      <h2 className="section-head">AI key</h2>
      {info === null ? (
        <p className="muted small">Loading…</p>
      ) : (
        <>
          {info.usesWebsiteKey ? (
            <p className="muted small">
              {info.websiteKeySet
                ? info.websiteProviders.length > 1
                  ? `Your account uses the website's own keys (${info.websiteProviders.join(" and ")}). Choose one when you write a primer.`
                  : `Your account uses the website's own ${info.websiteProvider} key.`
                : "The website's own key isn't set up."}
            </p>
          ) : (
            <>
              <p className="muted small">
                Write with AI uses your own key from OpenCode Go, Mistral or OpenRouter, and that service bills you for what you use. When you write a primer, the
                deck&apos;s name, cards, card notes, scores, combos and your current primer text go to the service you pick. Your key is stored encrypted and is never
                shown again.
              </p>
              {info.unreadable && <div className="bar warn">Your saved key can&apos;t be read any more. Please add it again.</div>}
              {info.saved && (
                <p className="small">
                  {info.saved.label} key ending in {info.saved.last4}, saved {formatDate(info.saved.savedAt)}.
                </p>
              )}
              <label className="stack tight">
                <span className="small">Service</span>
                <select value={provider} onChange={(e) => setProvider(e.target.value)} disabled={busy}>
                  {info.providers.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="stack tight">
                <span className="small">{info.saved ? "New API key" : "API key"}</span>
                <input
                  type="password"
                  autoComplete="off"
                  spellCheck={false}
                  value={key}
                  onChange={(e) => setKey(e.target.value)}
                  placeholder="Paste your key here"
                />
              </label>
              <div className="controls">
                <button className="btn primary" disabled={busy || !key.trim()} onClick={save}>
                  {busy ? "Checking…" : info.saved ? "Replace key" : "Save"}
                </button>
                {info.saved && (
                  <button className="btn" disabled={busy} onClick={remove}>
                    Remove
                  </button>
                )}
              </div>
            </>
          )}
          <h3 className="mini-head">Daily limits</h3>
          <div className="form-grid">
            <label className="field">
              <span>Primers</span>
              <input type="number" min={0} max={info.maxLimit} value={info.limits.primer} disabled={busy} onChange={(e) => setLimit("primer", e.target.value)} />
            </label>
            <label className="field">
              <span>Rules questions</span>
              <input type="number" min={0} max={info.maxLimit} value={info.limits.rules} disabled={busy} onChange={(e) => setLimit("rules", e.target.value)} />
            </label>
            <label className="field">
              <span>Upgrades and recommendations</span>
              <input type="number" min={0} max={info.maxLimit} value={info.limits.upgrades} disabled={busy} onChange={(e) => setLimit("upgrades", e.target.value)} />
            </label>
          </div>
          <div className="controls">
            <button className="btn" disabled={busy} onClick={saveLimits}>
              Save limits
            </button>
          </div>
          {info.modelServices.length > 0 && rows !== null && (
            <>
              <h3 className="mini-head">Default models</h3>
              {MODEL_FEATURES.map((f) => {
                const row = rows[f.id];
                // A saved model the service no longer lists is still shown (first), so the row can be reset.
                const gone = row.saved !== null && !row.loading && !row.models.includes(row.saved);
                const shown = row.model || row.defaultModel || "";
                const listed = row.models.length > 0 ? row.models : row.defaultModel ? [row.defaultModel] : [];
                const options = shown !== "" && !listed.includes(shown) ? [shown, ...listed] : listed;
                return (
                  <div key={f.id} className="stack tight">
                    <span className="small">{f.label}</span>
                    <div className="controls">
                      {info.modelServices.length > 1 && (
                        <select value={row.provider} disabled={busy} onChange={(e) => void pickService(f.id, e.target.value)}>
                          {info.modelServices.map((s) => (
                            <option key={s.id} value={s.id}>
                              {s.label}
                            </option>
                          ))}
                        </select>
                      )}
                      <select value={shown} disabled={busy || row.loading || options.length === 0} onChange={(e) => pickModel(f.id, e.target.value)}>
                        {options.map((m) => (
                          <option key={m} value={m}>
                            {m === row.defaultModel && row.saved === null ? `${m} (default)` : m}
                          </option>
                        ))}
                      </select>
                      <button className="btn small-btn" disabled={busy || row.loading} onClick={() => void saveModel(f.id, false)}>
                        Save
                      </button>
                      <button className="btn small-btn" disabled={busy || row.loading || row.saved === null} onClick={() => void saveModel(f.id, true)}>
                        Reset
                      </button>
                    </div>
                    {gone && <span className="small warn-text">{row.saved} (no longer offered)</span>}
                  </div>
                );
              })}
            </>
          )}
        </>
      )}
      {error && <div className="bar error">{error}</div>}
      {note && <div className="bar">{note}</div>}
    </section>
  );
}
