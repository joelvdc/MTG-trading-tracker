// Amounts are kept in euros and shown in the app's chosen currency (Currency.kt).
import { FALLBACK_RATES, type PriceFile } from "./prices";

export const CURRENCIES = ["EUR", "DKK", "USD"] as const;
export type Currency = (typeof CURRENCIES)[number];
export const CURRENCY_SIGN: Record<Currency, string> = { EUR: "€", DKK: "kr.", USD: "$" };

export function currency(key: string | undefined): Currency {
  return (CURRENCIES as readonly string[]).includes(key ?? "") ? (key as Currency) : "EUR";
}

/** How many of [c] one euro buys; null while unknown. */
export function rate(c: Currency, rates: PriceFile["rates"] | null): number | null {
  if (c === "EUR") return 1;
  return rates?.perEuro[c] ?? FALLBACK_RATES.perEuro[c] ?? null;
}

/** A number as the website shows it, written the Danish way: "1.234", "3,5" (with [decimals] always shown). */
export function num(n: number, decimals = 0): string {
  return n.toLocaleString("da-DK", { minimumFractionDigits: decimals, maximumFractionDigits: decimals });
}

/**
 * An amount as typed in a box: "3,75", "3.75", "1.234,50" and "1.234" (a thousands dot, as shown). NaN when it isn't a
 * number.
 */
export function parseAmount(text: string): number {
  const t = text.trim().replace(/\s/g, "");
  if (t === "") return NaN;
  if (t.includes(",")) return Number(t.replace(/\./g, "").replace(",", "."));
  return Number(/^[1-9]\d{0,2}(\.\d{3})+$/.test(t) ? t.replace(/\./g, "") : t);
}

/** An amount for a box to start with: "3,75"; no decimals it doesn't have. */
export const amountText = (n: number) => String(Math.round(n * 100) / 100).replace(".", ",");

/** "€1,50", "1.234,50 kr.", "$1,62". */
export function format(amount: number, c: Currency): string {
  const n = num(amount, 2);
  if (c === "DKK") return `${n} kr.`;
  return (c === "USD" ? "$" : "€") + n;
}

/** An amount typed in [c] (an alert level), in euros; null while the rate is unknown. */
export function toEur(amount: number, c: string | null, rates: PriceFile["rates"] | null): number | null {
  const r = rate(currency(c ?? "EUR"), rates);
  return r ? amount / r : null;
}
