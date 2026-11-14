import type { addCollection as AddCollection, addIcon as AddIcon } from '@iconify/vue/offline';

import { addCollection as registerCollection, addIcon as registerIcon, Icon } from '@iconify/vue/offline';

import builtins from './offline-icons.json';

const names = new Set<string>();

function addIcon(...args: Parameters<typeof AddIcon>) {
  registerIcon(...args);
  names.add(args[0]);
}

function addCollection(...args: Parameters<typeof AddCollection>) {
  registerCollection(...args);
  const [data, prefix] = args;
  const namespace = typeof prefix === 'string' ? prefix : prefix === false ? '' : `${data.prefix}:`;
  for (const name of [...Object.keys(data.icons), ...Object.keys(data.aliases ?? {})]) {
    names.add(`${namespace}${name}`);
  }
}

// Keep the template picker API, listing only resources shipped with this app.
function listIcons(provider = '', prefix = '') {
  if (provider) return [];
  return [...names].filter((name) => !prefix || name.startsWith(`${prefix}:`)).sort();
}

for (const [name, data] of Object.entries(builtins)) addIcon(name, data);

export { addCollection, addIcon, Icon as IconifyIcon, listIcons };
