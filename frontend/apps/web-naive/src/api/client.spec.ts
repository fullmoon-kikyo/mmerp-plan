import { afterEach, describe, expect, it, vi } from "vitest";
vi.mock("@vben/stores", () => ({ useAccessStore: () => ({ accessToken: "test-session-only" }) }));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.resetModules();
});

describe("OpenAPI client authentication and errors", () => {
  it("adds the session header and preserves server pagination", async () => {
    const fetchMock = vi.fn(
      async (_input: Request) =>
        new Response(
          JSON.stringify({ code: 0, data: { items: [], total: 31, page: 2, pageSize: 20 } }),
          { headers: { "Content-Type": "application/json" } },
        ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const { api } = await import("./client");
    const result = await api.GET("/api/technical/records", {
      params: { query: { page: 2, pageSize: 20 } },
    });
    const request = fetchMock.mock.calls[0]?.[0] as unknown as Request;
    expect(request.headers.get("Authorization")).toBe("Bearer test-session-only");
    expect(request.url).toContain("page=2");
    expect(result.data?.data?.total).toBe(31);
  });
  it("preserves permission status and request ID without treating refusal as success", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({ code: 403, message: "没有此操作权限", requestId: "test-request-id" }),
            { status: 403, headers: { "Content-Type": "application/json" } },
          ),
      ),
    );
    const { api, ApiError } = await import("./client");
    await expect(api.GET("/api/technical/records")).rejects.toMatchObject({
      status: 403,
      requestId: "test-request-id",
    });
    expect(ApiError.prototype).toBeInstanceOf(Error);
  });
});
