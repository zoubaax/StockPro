import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import tailwindcss from '@tailwindcss/vite'
import { fileURLToPath } from 'node:url'

const project = fileURLToPath(new URL('../', import.meta.url))

export default defineConfig(({ command, mode }) => {
  const plugins = [react(), tailwindcss()]
  // Packaged assets resolve under the WAR's context, including non-root deployments.
  if (command === 'build') return { plugins, publicDir: false, base: './' }

  const { STOCKPRO_APP_URL } = loadEnv(mode, project, 'STOCKPRO_APP_URL')
  if (!STOCKPRO_APP_URL) throw new Error('Set STOCKPRO_APP_URL in the project .env')
  const backend = new URL(STOCKPRO_APP_URL)
  const base = backend.pathname.replace(/\/?$/, '/')
  const proxy = Object.fromEntries(['notifications/live', 'api/', 'login', 'logout', 'uploads'].map(route => [
    base + route, { target: backend.origin, changeOrigin: true, ws: route === "notifications/live" },
  ]))
  return { plugins, base, server: { proxy } }
})
