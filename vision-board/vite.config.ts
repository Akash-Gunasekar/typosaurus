import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  // The browser keeps your data per address, so the port must never change.
  server: { port: 5173, strictPort: true },
  preview: { port: 5173, strictPort: true },
});
