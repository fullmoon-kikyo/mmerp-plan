import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { Window } from "happy-dom";
import { expect, it } from "vitest";

it("does not fetch CSS or iframe resources with default sandbox settings", async () => {
  let requests = 0;
  const server = createServer((_request, response) => {
    requests++;
    response.end("controlled local fixture");
  });
  await new Promise<void>((resolve, reject) => {
    server.once("error", reject);
    server.listen(0, "127.0.0.1", resolve);
  });
  const port = (server.address() as AddressInfo).port;
  const sandbox = new Window({ url: `http://127.0.0.1:${port}/` });
  try {
    expect(sandbox.happyDOM.settings.enableCSSFileLoading).toBe(false);
    expect(sandbox.happyDOM.settings.enableIframePageLoading).toBe(false);
    sandbox.document.head.innerHTML = '<link rel="stylesheet" href="/untrusted.css">';
    sandbox.document.body.innerHTML = '<iframe src="/untrusted-frame"></iframe>';
    await sandbox.happyDOM.whenAsyncComplete();
    expect(requests).toBe(0);
  } finally {
    await sandbox.happyDOM.close();
    await new Promise<void>((resolve, reject) => {
      server.close((error) => (error ? reject(error) : resolve()));
    });
  }
});
