"use client";

import { PageHead } from "@/components/PageHead";
import { useCallback, useEffect, useState } from "react";
import { AccountPanel } from "@/components/AccountPanel";
import { AppSettingsPanel, BackupsPanel } from "@/components/AppSettingsPanel";
import { TopBar } from "@/components/Nav";
import { RecSettingsPanel } from "@/components/RecTiles";
import { SharedLinksPanel } from "@/components/SharePanel";
import { EmailPanel } from "@/components/EmailPanel";
import { AiKeyPanel } from "@/components/AiKeyPanel";
import { ConnectorPanel } from "@/components/ConnectorPanel";
import { ThemePanel } from "@/components/ThemePanel";
import { TwoFactorPanel } from "@/components/TwoFactorPanel";
import { api, peek } from "@/components/api";

interface Session {
  loggedIn: boolean;
  folder?: string;
}

/** Settings for a website account: the app's synced settings, the backups, and the account (Nextcloud only as a backup). */
export default function SettingsPage() {
  const [session, setSession] = useState<Session | null>(null);
  const goLogin = useCallback(() => window.location.replace("/login"), []);

  useEffect(() => {
    // Seen before while the website was open: show that at once; the fresh answer replaces it below.
    const k = peek<Session>("/api/session");
    if (k?.data.loggedIn) setSession((cur) => cur ?? k.data);
    api<Session>("/api/session").then((r) => {
      if (!r.data.loggedIn) return goLogin();
      setSession(r.data);
    });
  }, [goLogin]);

  async function logout() {
    await api("/api/logout", {});
    goLogin();
  }

  if (!session) return <main className="page center muted">Loading…</main>;

  return (
    <>
      <TopBar page="settings" folder={session.folder} />
      <main className="page">
        <PageHead title="Settings" />
        <div className="settings-grid">
          <ThemePanel />
          <AppSettingsPanel />
          <RecSettingsPanel />
          <EmailPanel />
          <AiKeyPanel />
          <ConnectorPanel />
          <SharedLinksPanel />
          <BackupsPanel />
          <TwoFactorPanel />
          <AccountPanel onLogout={logout} />
        </div>
      </main>
    </>
  );
}
