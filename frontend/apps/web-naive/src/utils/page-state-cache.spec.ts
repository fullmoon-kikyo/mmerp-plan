import { describe, expect, it } from "vitest";

import { createPageStateCache } from "./page-state-cache";

describe("page state cache", () => {
  it("keeps recently visited pages and evicts the least recently used page", () => {
    const cache = createPageStateCache<{ page: number }>(2);
    const generation = cache.generation;
    cache.set("materials", { page: 2 }, generation);
    cache.set("records", { page: 3 }, generation);

    expect(cache.get("materials")).toEqual({ page: 2 });
    expect(cache.get("missing")).toBeUndefined();
    cache.set("resources", { page: 1 }, generation);

    expect(cache.size).toBe(2);
    expect(cache.get("records")).toBeUndefined();
    expect(cache.get("materials")).toEqual({ page: 2 });
    expect(cache.get("resources")).toEqual({ page: 1 });
  });

  it("updates an existing page without growing the cache and makes it recent", () => {
    const cache = createPageStateCache<number>(2);
    const generation = cache.generation;
    cache.set("first", 1, generation);
    cache.set("second", 2, generation);
    cache.set("first", 10, generation);
    expect(cache.size).toBe(2);

    cache.set("third", 3, generation);
    expect(cache.get("second")).toBeUndefined();
    expect(cache.get("first")).toBe(10);
    expect(cache.get("third")).toBe(3);
  });

  it("isolates stored snapshots from mutations to both inputs and returned values", () => {
    const cache = createPageStateCache<{
      query: string;
      scroll: { left: number; top: number };
      columns: string[];
    }>(1);
    const snapshot = { query: "steel", scroll: { left: 20, top: 48 }, columns: ["title"] };
    cache.set("records", snapshot, cache.generation);
    snapshot.query = "changed outside";
    snapshot.scroll.top = 999;
    snapshot.columns.push("description");

    const restored = cache.get("records")!;
    expect(restored).toEqual({ query: "steel", scroll: { left: 20, top: 48 }, columns: ["title"] });
    restored.scroll.left = 999;
    restored.columns.length = 0;
    expect(cache.get("records")).toEqual({
      query: "steel", scroll: { left: 20, top: 48 }, columns: ["title"],
    });
  });

  it("rejects stale page writes after clearing without overwriting or promoting new state", () => {
    const cache = createPageStateCache<number>(2);
    const oldGeneration = cache.generation;
    cache.set("previous user", 1, oldGeneration);
    cache.clear();

    expect(cache.size).toBe(0);
    expect(cache.generation).toBe(oldGeneration + 1);
    expect(cache.get("previous user")).toBeUndefined();
    expect(cache.set("previous user", 2, oldGeneration)).toBe(false);
    expect(cache.size).toBe(0);

    const currentGeneration = cache.generation;
    expect(cache.set("first", 10, currentGeneration)).toBe(true);
    cache.set("second", 20, currentGeneration);
    expect(cache.set("first", 999, oldGeneration)).toBe(false);
    cache.set("third", 30, currentGeneration);
    expect(cache.get("first")).toBeUndefined();
    expect(cache.get("second")).toBe(20);
    expect(cache.get("third")).toBe(30);
  });

  it("removes a page without invalidating other active pages or their generation", () => {
    const cache = createPageStateCache<number>(2);
    const generation = cache.generation;
    cache.set("first", 1, generation);
    cache.set("second", 2, generation);
    cache.delete("first");
    cache.delete("missing");

    expect(cache.size).toBe(1);
    expect(cache.generation).toBe(generation);
    expect(cache.get("first")).toBeUndefined();
    expect(cache.get("second")).toBe(2);
    expect(cache.set("third", 3, generation)).toBe(true);
    expect(cache.size).toBe(2);
  });

  it.each([0, -1, 1.5, Number.NaN, Number.POSITIVE_INFINITY, Number.NEGATIVE_INFINITY])(
    "rejects invalid capacity %s",
    (capacity) => {
      expect(() => createPageStateCache(capacity)).toThrow(RangeError);
    },
  );
});
