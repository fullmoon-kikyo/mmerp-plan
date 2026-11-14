import { afterEach, expect, it, vi } from 'vitest';
import { createApp, h, nextTick } from 'vue';
import type { App } from 'vue';

import { addCollection, addIcon, IconifyIcon, listIcons } from '../../packages/@core/base/icons/src/offline';
import { createIconifyIcon } from '../../packages/@core/base/icons/src/create-icon';

let app: App | undefined;
afterEach(() => { app?.unmount(); document.body.innerHTML = ''; vi.unstubAllGlobals(); });

it('renders the shipped route icon and never fetches an unknown icon', async () => {
  const fetch = vi.fn(); vi.stubGlobal('fetch', fetch);
  const target = document.createElement('div'); document.body.append(target);
  app = createApp({ render: () => h('div', [h(IconifyIcon, { icon: 'lucide:clipboard-check' }), h(IconifyIcon, { icon: 'missing:offline-fixture' })]) });
  app.mount(target); await nextTick();
  await new Promise((resolve) => setTimeout(resolve, 30));
  expect(target.querySelectorAll('svg')).toHaveLength(1);
  expect(target.querySelector('svg path')).not.toBeNull();
  expect(fetch).not.toHaveBeenCalled();
});

it('keeps registered SVG factories and the local picker inventory working', async () => {
  addIcon('svg:offline-fixture', { body: '<path d="M1 1h3v3H1z"/>', width: 8, height: 8 });
  const target = document.createElement('div'); document.body.append(target);
  app = createApp(createIconifyIcon('svg:offline-fixture')); app.mount(target); await nextTick();
  expect(target.querySelector('svg')?.getAttribute('viewBox')).toBe('0 0 8 8');
  expect(listIcons('', 'svg')).toContain('svg:offline-fixture');
  expect(listIcons('', 'lucide')).toContain('lucide:clipboard-check');
  expect(listIcons('external-provider')).toEqual([]);
});

it('renders local collection aliases without requesting a provider', async () => {
  addCollection({ prefix: 'offline-test', width: 16, height: 16, icons: { base: { body: '<path d="M2 2h8v8H2z"/>' } }, aliases: { copy: { parent: 'base' } } });
  const target = document.createElement('div'); document.body.append(target);
  app = createApp({ render: () => h(IconifyIcon, { icon: 'offline-test:copy' }) }); app.mount(target); await nextTick();
  expect(target.querySelector('svg path')).not.toBeNull();
  expect(listIcons('', 'offline-test')).toEqual(['offline-test:base', 'offline-test:copy']);
});
