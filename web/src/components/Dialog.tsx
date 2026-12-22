"use client";

import { useEffect, useRef, type ReactNode } from "react";
import { Info } from "./PageHead";

/**
 * A centered modal that closes with Esc or a click on the dark background. With [full], it takes (nearly) the whole
 * screen, like Archidekt's and Moxfield's card views; with [wide], it is a bit wider than usual (the Filter and Sort
 * windows), so rows like the colour tick boxes fit on one line.
 */
export function Dialog({
  title,
  info,
  onClose,
  children,
  full = false,
  wide = false,
}: {
  title: string;
  /** An explanation behind an ⓘ next to the title. */
  info?: ReactNode;
  onClose: () => void;
  children: React.ReactNode;
  full?: boolean;
  wide?: boolean;
}) {
  const box = useRef<HTMLDivElement>(null);
  const close = useRef(onClose);
  close.current = onClose;

  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null;
    box.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      // A control inside the dialog (an open drop-down, a set search) may have handled this Escape itself.
      if (e.key !== "Escape" || e.defaultPrevented) return;
      // With dialogs stacked (a card page over the recommendations window), only the top one closes.
      const backdrops = document.querySelectorAll(".backdrop");
      if (backdrops.length > 0 && backdrops[backdrops.length - 1] !== box.current?.closest(".backdrop")) return;
      close.current();
    };
    document.addEventListener("keydown", onKey);
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", onKey);
      document.body.style.overflow = "";
      previous?.focus?.();
    };
  }, []);

  return (
    <div className="backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div
        className={full ? "dialog full" : wide ? "dialog wide" : "dialog"}
        role="dialog"
        aria-modal="true"
        aria-label={title}
        ref={box}
        tabIndex={-1}
      >
        {info ? (
          <div className="head-row">
            <h2>{title}</h2>
            <Info>{info}</Info>
          </div>
        ) : (
          <h2>{title}</h2>
        )}
        {children}
      </div>
    </div>
  );
}
