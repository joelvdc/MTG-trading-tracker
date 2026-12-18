"use client";

// The AI model picker every AI feature shows beside its button (since app 1.127): the service (the owner's account only,
// when the website has more than one key), the model and the thinking level. It starts on what the feature last wrote
// with: the website remembers each feature's last model and thinking level for the account (lib/airouteshared.ts), so
// a choice made on a phone shows here too. The Thinking select offers only the levels the chosen model has (the
// answer's levels, or the website's own knowledge of the model), and the picked level is shown and sent fitted to them.
import { useEffect, useRef, useState } from "react";
import { DEFAULT_MODEL, effortLevels, fitEffort, isReasoningEffort, REASONING_EFFORT, REASONING_EFFORT_LABELS, type ReasoningEffort } from "@/lib/aiprimershared";
import { api } from "./api";

/** The features that keep their own last model and thinking level. */
export type AiPickerFeature = "primer" | "rules" | "upgrades";

/** What GET /api/ai/models answers. */
interface AiModelList {
  configured: boolean;
  models: string[];
  defaultModel: string;
  needsKey: boolean;
  /** The service this list belongs to ("mistral", "opencode-go"). */
  service?: string;
  /** Every service the owner's account can switch between; empty for any other account. */
  services: { id: string; label: string }[];
  /** The thinking level the feature last wrote with, when the website knows one. */
  effort?: ReasoningEffort;
  /** Each model's own thinking levels, when the website lists them; a model without an entry has low, medium and high. */
  levels?: Record<string, ReasoningEffort[]>;
}

/** A picker's state: the list, the chosen model and thinking level, and what a request sends for them. */
export interface AiModelPickerState {
  /** Null while the list is on its way. */
  list: AiModelList | null;
  /** The model a request writes with. */
  model: string;
  /** The thinking level a request writes with: the picked one fitted to the model's levels (a model without Medium sends Low). */
  effort: ReasoningEffort;
  /** The thinking levels the chosen model has; the Thinking select lists these. */
  levels: ReasoningEffort[];
  /** A new service's list is on its way: the picker and the feature's button wait for it. */
  switching: boolean;
  /** Why the list couldn't be read, when it couldn't; the default model is all it offers then. */
  error: string | null;
  pickModel: (model: string) => void;
  pickEffort: (effort: ReasoningEffort) => void;
  pickService: (service: string) => Promise<void>;
  /** What a request adds to its body: the model, the thinking level, and the service when the account has more than one. */
  fields: () => { model: string; effort: ReasoningEffort; provider?: string };
}

/** The answer's [levels] as model to thinking levels: unknown levels and empty lists are dropped; undefined when nothing valid is left. */
function readLevels(raw: unknown): Record<string, ReasoningEffort[]> | undefined {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return undefined;
  const out: Record<string, ReasoningEffort[]> = {};
  for (const [model, value] of Object.entries(raw)) {
    if (!Array.isArray(value)) continue;
    const levels = value.filter(isReasoningEffort);
    if (levels.length > 0) out[model] = levels;
  }
  return Object.keys(out).length > 0 ? out : undefined;
}

/** The list for [feature], starting on its last model and thinking level; ?provider= switches the owner's account to another service. */
export function useAiModels(feature: AiPickerFeature): AiModelPickerState {
  const [list, setList] = useState<AiModelList | null>(null);
  const [model, setModel] = useState(DEFAULT_MODEL);
  const [effort, setEffort] = useState<ReasoningEffort>(REASONING_EFFORT[feature]);
  const [switching, setSwitching] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Which list load is the current one: an answer that comes late (after another service was picked, or after the
  // picker went away) is dropped instead of replacing the list on screen.
  const loadId = useRef(0);

  /** Loads the list of [service] (the feature's last service when null); null when it failed or came too late. */
  async function load(service: string | null, keepEffort = false): Promise<AiModelList | null> {
    const id = ++loadId.current;
    const query = new URLSearchParams({ feature });
    if (service) query.set("provider", service);
    const r = await api<Partial<AiModelList>>(`/api/ai/models?${query.toString()}`);
    if (id !== loadId.current) return null;
    if (!r.ok) {
      setError(r.data.error ?? "Could not load the AI models.");
      return null;
    }
    const next: AiModelList = {
      configured: r.data.configured === true,
      models: r.data.models ?? [],
      defaultModel: r.data.defaultModel ?? DEFAULT_MODEL,
      needsKey: r.data.needsKey === true,
      service: r.data.service,
      services: r.data.services ?? [],
      effort: isReasoningEffort(r.data.effort) ? r.data.effort : undefined,
      levels: readLevels(r.data.levels),
    };
    setList(next);
    // The list is ordered with the feature's last model first; the answer's defaultModel is that one.
    setModel(next.defaultModel);
    // The thinking level isn't a service's own, so switching services keeps the one picked here.
    if (!keepEffort) setEffort(next.effort ?? REASONING_EFFORT[feature]);
    // An ok answer can still say the list couldn't be read (the default model is all it has).
    setError(r.data.error ?? null);
    return next;
  }

  useEffect(() => {
    let live = true;
    void load(null).then((next) => {
      if (next || !live) return;
      // The default model still works if only the list is missing; an AI that isn't set up says so when asked.
      setList({ configured: true, models: [DEFAULT_MODEL], defaultModel: DEFAULT_MODEL, needsKey: false, services: [] });
    });
    return () => {
      live = false;
      loadId.current += 1;
    };
    // Once, when the picker first shows.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [feature]);

  async function pickService(service: string) {
    setSwitching(true);
    await load(service, true);
    setSwitching(false);
  }

  const options = list === null ? [] : list.models.length > 0 ? list.models : [list.defaultModel];
  const chosen = options.includes(model) ? model : (list?.defaultModel ?? DEFAULT_MODEL);
  // The chosen model's own thinking levels, or what the website knows of the model when the list doesn't say.
  const levels = list?.levels?.[chosen] ?? effortLevels(chosen, feature);
  // The picked level stays in the React state, so switching to a model without it and back shows it again; what the
  // select shows and a request sends is the picked level fitted to the model's levels.
  const shown = fitEffort(effort, levels);
  return {
    list,
    model: chosen,
    effort: shown,
    levels,
    switching,
    error,
    pickModel: setModel,
    pickEffort: setEffort,
    pickService,
    fields: () => ({ model: chosen, effort: shown, ...(list && list.services.length > 1 && list.service ? { provider: list.service } : {}) }),
  };
}

/** The service (only with more than one), model and thinking-level selects, labelled; disabled while [busy] or a list is loading. */
export function AiModelPicker({ state, busy = false }: { state: AiModelPickerState; busy?: boolean }) {
  const list = state.list;
  if (list === null || list.needsKey || !list.configured) return null;
  const options = list.models.length > 0 ? list.models : [list.defaultModel];
  return (
    <>
      {list.services.length > 1 && (
        <label className="primer-ai-field small">
          <span className="muted">Service</span>
          <select value={list.service} onChange={(e) => void state.pickService(e.target.value)} disabled={busy || state.switching} aria-label="AI service">
            {list.services.map((s) => (
              <option key={s.id} value={s.id}>
                {s.label}
              </option>
            ))}
          </select>
        </label>
      )}
      <label className="primer-ai-field small">
        <span className="muted">Model</span>
        <select value={state.model} onChange={(e) => state.pickModel(e.target.value)} disabled={busy || state.switching} aria-label="AI model">
          {options.map((m) => (
            <option key={m} value={m}>
              {m}
            </option>
          ))}
        </select>
      </label>
      <label className="primer-ai-field small">
        <span className="muted">Thinking</span>
        <select value={state.effort} onChange={(e) => state.pickEffort(e.target.value as ReasoningEffort)} disabled={busy || state.switching} aria-label="AI thinking level">
          {state.levels.map((level) => (
            <option key={level} value={level}>
              {REASONING_EFFORT_LABELS[level]}
            </option>
          ))}
        </select>
      </label>
    </>
  );
}
