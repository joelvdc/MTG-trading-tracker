"use client";

import { useEffect, useState } from "react";
import { api } from "./api";

/**
 * What GET /api/account/aikey says about the AI a page may use (the rest of the answer is the Settings panel's): whose
 * key it runs on, and how many uses of each AI feature are left today.
 */
export interface AiKeyInfo {
  /** The owner's account writes with the website's own key, another account with the one it saved. */
  usesWebsiteKey: boolean;
  /** Whether the website has a key of its own. */
  websiteKeySet: boolean;
  /** The account's saved key, as its service and last four characters (never the key itself); null when it has none. */
  saved: { provider: string; label: string; last4: string; savedAt: number } | null;
  left: { primer: number; rules: number; upgrades: number };
}

/** Whether this account can use the AI at all: the website's key for the owner's account, its own key for any other. */
export function aiReady(info: AiKeyInfo | null): boolean {
  return info !== null && (info.usesWebsiteKey ? info.websiteKeySet : info.saved !== null);
}

/** The account's AI as far as this page may use it now; null while it is being read (or when it can't be). */
export function useAiKey(): AiKeyInfo | null {
  const [info, setInfo] = useState<AiKeyInfo | null>(null);
  useEffect(() => {
    let live = true;
    void api<AiKeyInfo>("/api/account/aikey").then((r) => {
      if (live && r.ok && r.data.left) setInfo(r.data);
    });
    return () => {
      live = false;
    };
  }, []);
  return info;
}
