import {defineConfig} from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  root: 'src/web',
  plugins: [react()],
  build: {outDir: '../../dist', emptyOutDir: true, chunkSizeWarningLimit: 2000},
  server: {
    host: true,
    proxy: {'/api': 'http://localhost:8787', '/media': 'http://localhost:8787'},
  },
});
