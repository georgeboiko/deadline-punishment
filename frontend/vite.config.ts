import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => {
  const { API_PORT = '8080' } = loadEnv(mode, '.', 'API_PORT')
  if (!/^\d{1,5}$/.test(API_PORT)) throw new Error('Invalid API_PORT')
  const proxy = { '/api/v1/': 'http://127.0.0.1:' + API_PORT }
  const policy = "default-src 'self'; base-uri 'none'; form-action 'none'; object-src 'none'; frame-src 'none'"
  return {
    plugins: [react(), {
      name: 'production-csp',
      apply: 'build',
      transformIndexHtml: () => [{
        tag: 'meta',
        attrs: { 'http-equiv': 'Content-Security-Policy', content: policy },
        injectTo: 'head-prepend',
      }],
    }],
    server: { proxy },
    preview: { proxy, headers: { 'X-Frame-Options': 'DENY', 'X-Content-Type-Options': 'nosniff' } },
  }
})
