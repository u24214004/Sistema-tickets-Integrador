import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
// Optional overrides to run a second copy next to the usual one (e.g. backend on 8081).
const port = Number(process.env.FRONTEND_PORT ?? 5173);
const apiTarget = process.env.API_PROXY_TARGET ?? "http://127.0.0.1:8080";
export default defineConfig({
  plugins: [react()],
  server: {
    port,
    strictPort: true,
    proxy: {
      "/api": {
        target: apiTarget,
        // The browser talks to this same server, so the call is same-origin. Dropping Origin keeps
        // the backend CORS check from rejecting it when the page is opened as 127.0.0.1 instead of
        // localhost (Vite prints the 127.0.0.1 address).
        configure: (proxy) => {
          proxy.on("proxyReq", (request) => request.removeHeader("origin"));
        },
      },
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: "./src/test/setup.ts",
    restoreMocks: true,
  },
});
