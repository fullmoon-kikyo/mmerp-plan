export type AuthMode = 'system' | 'technical';
let current: AuthMode = 'technical';
export function getAuthMode(): AuthMode {
  if (typeof window === 'undefined') return current;
  try {
    const stored = window.localStorage.getItem('mmerp-auth-mode');
    return stored === 'system' || stored === 'technical' ? stored : current;
  }
  catch { return current; }
}
export function setAuthMode(mode: AuthMode) {
  current = mode;
  if (typeof window !== 'undefined') {
    try { window.localStorage.setItem('mmerp-auth-mode', mode); } catch { /* In-memory mode still works. */ }
  }
}
