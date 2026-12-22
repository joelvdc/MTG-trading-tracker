"use client";

import { PageHead } from "@/components/PageHead";
import Link from "next/link";
import { useEffect, useState } from "react";
import { aiReady, useAiKey } from "@/components/AiStatus";
import { api } from "@/components/api";
import { TopBar } from "@/components/Nav";
import { RulesChatDialog } from "@/components/RulesChat";

/**
 * The rules chat on a page of its own (since 2026-12-02): the same chat every card window opens, without a card to
 * start from, so the cards are added in the chat itself. The account needs the AI (Settings → AI key) and a rules
 * question left today.
 */
export default function RulesPage() {
  const [folder, setFolder] = useState("");
  const ai = useAiKey();

  useEffect(() => {
    void api<{ loggedIn: boolean; folder?: string }>("/api/session").then((r) => {
      if (!r.data.loggedIn) return window.location.replace("/login");
      setFolder(r.data.folder ?? "");
    });
  }, []);

  return (
    <>
      <TopBar page="rules" folder={folder} />
      <main className="page">
        <PageHead title="Rules chat" />
        {ai === null ? (
          <p className="muted center">Loading…</p>
        ) : !aiReady(ai) ? (
          <p className="muted">
            AI isn&apos;t set up. <Link href="/settings">Settings → AI key</Link>.
          </p>
        ) : (
          <div className="rules-page">
            <RulesChatDialog inline />
          </div>
        )}
      </main>
    </>
  );
}
