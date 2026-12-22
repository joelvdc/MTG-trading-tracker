"use client";

import Link from "next/link";
import type { ReactNode } from "react";

/** A small ⓘ that opens an explanation under its heading; a click elsewhere closes it (MenuCloser). */
export function Info({ children }: { children: ReactNode }) {
  return (
    <details className="menu info">
      <summary aria-label="About this" title="About this">
        ⓘ
      </summary>
      <div className="menu-items info-text" role="note">
        {children}
      </div>
    </details>
  );
}

/** The top of every page: a link back to the page above it, the title (with an ⓘ when there is more to say) and the page's buttons. */
export function PageHead({ title, back, info, children }: { title: string; back?: { href: string; label: string }; info?: ReactNode; children?: ReactNode }) {
  return (
    <header className="page-head">
      {back && (
        <Link className="page-back small" href={back.href}>
          ← {back.label}
        </Link>
      )}
      <div className="head-row">
        <h1>{title}</h1>
        {info && <Info>{info}</Info>}
        {children && <div className="page-actions">{children}</div>}
      </div>
    </header>
  );
}

/** A card's heading with its explanation behind an ⓘ. */
export function SectionHead({ title, info }: { title: string; info: ReactNode }) {
  return (
    <div className="head-row section-row">
      <h2 className="section-head">{title}</h2>
      <Info>{info}</Info>
    </div>
  );
}
