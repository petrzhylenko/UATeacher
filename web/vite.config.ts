/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// The dev proxy sends each API family to its own backend connector (D-30): the student app to 127.0.0.1:8080, the
// parent console to 127.0.0.1:8081. The SPA serves both; /student/* are the student's pages.
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/api/student': 'http://127.0.0.1:8080',
      '/api': 'http://127.0.0.1:8081',
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
});
