// Runs once when a copy of the website starts: counts the bytes each address sends (lib/bytesout.ts, 2026-12-04).
export async function register() {
  if (process.env.NEXT_RUNTIME === "nodejs") {
    const { installByteCounter } = await import("./lib/bytesout");
    installByteCounter();
  }
}
