import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// In dev, /api is proxied to the Spring Boot backend so the browser sees a single origin (no CORS).
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // ws: true forwards the /api/ws WebSocket upgrade as well.
    proxy: { "/api": { target: process.env.VITE_API_TARGET ?? "http://localhost:8081", changeOrigin: true, ws: true } },
  },
});
