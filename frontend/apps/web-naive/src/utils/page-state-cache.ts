/** Bounded, in-memory snapshots of cloneable UI state. Never store credentials or business rows. */
export function createPageStateCache<T>(capacity: number) {
  if (!Number.isInteger(capacity) || capacity <= 0) {
    throw new RangeError("Page state cache capacity must be a positive integer");
  }

  const entries = new Map<string, { value: T }>();
  let generation = 0;

  return {
    get(key: string): T | undefined {
      const entry = entries.get(key);
      if (!entry) return undefined;
      const snapshot = structuredClone(entry.value);
      entries.delete(key);
      entries.set(key, entry);
      return snapshot;
    },

    set(key: string, value: T, expectedGeneration: number): boolean {
      // An old page may unmount after logout. It must not refill a cleared cache.
      if (expectedGeneration !== generation) return false;
      const snapshot = structuredClone(value);
      entries.delete(key);
      entries.set(key, { value: snapshot });
      if (entries.size > capacity) {
        const oldest = entries.keys().next();
        if (!oldest.done) entries.delete(oldest.value);
      }
      return true;
    },

    delete(key: string): void {
      entries.delete(key);
    },

    clear(): void {
      entries.clear();
      generation++;
    },

    get size(): number {
      return entries.size;
    },

    get generation(): number {
      return generation;
    },
  };
}
