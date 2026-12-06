import { afterEach, expect, it, vi } from 'vitest';
afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });

it('keeps formal and technical modes explicit when storage is unavailable', async () => {
  const mode = await import('./auth-mode');
  expect(mode.getAuthMode()).toBe('technical');
  mode.setAuthMode('system'); expect(mode.getAuthMode()).toBe('system');
  mode.setAuthMode('technical'); expect(mode.getAuthMode()).toBe('technical');
});
it('restores the formal route mode after module reload without storing credentials', async () => {
  const values = new Map<string, string>();
  vi.stubGlobal('window', { localStorage: { getItem: (key: string) => values.get(key), setItem: (key: string, value: string) => values.set(key, value) } });
  (await import('./auth-mode')).setAuthMode('system');vi.resetModules();
  expect((await import('./auth-mode')).getAuthMode()).toBe('system');
  expect([...values.entries()]).toEqual([['mmerp-auth-mode', 'system']]);
});
it('recognizes another tab selecting technical mode instead of retaining a stale formal value', async () => {
  let stored = 'system';
  vi.stubGlobal('window', { localStorage: { getItem: () => stored, setItem: (_key: string, value: string) => { stored = value; } } });
  const mode = await import('./auth-mode');mode.setAuthMode('system');stored = 'technical';
  expect(mode.getAuthMode()).toBe('technical');
});
it('falls back to memory when browser storage throws', async () => {
  vi.stubGlobal('window', { localStorage: { getItem: () => { throw new Error('blocked'); }, setItem: () => { throw new Error('blocked'); } } });
  const mode = await import('./auth-mode');mode.setAuthMode('system');expect(mode.getAuthMode()).toBe('system');
});
