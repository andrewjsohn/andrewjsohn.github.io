// Short vibrations on supporting phones (Android browsers); a no-op elsewhere.
let enabled = true;

export function setHaptics(on) {
  enabled = !!on;
}

export function buzz(ms = 8) {
  if (!enabled) return;
  try {
    navigator.vibrate?.(ms);
  } catch {
    // Some browsers throw when vibration isn't allowed yet (no user gesture): ignore.
  }
}
