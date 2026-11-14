import { listIcons } from '@vben/icons';

/** The intranet picker offers only icons bundled and registered locally. */
export async function fetchIconsData(prefix: string): Promise<string[]> {
  return listIcons('', prefix);
}
