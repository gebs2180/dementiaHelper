/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { VitePWA } from 'vite-plugin-pwa'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    react(),
    // Installable PWA (Capacitor for the app stores comes later). The service worker caches the app shell, never /api.
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['favicon.svg'],
      manifest: {
        name: 'Trailmark Care',
        short_name: 'Trailmark Care',
        description: 'Free, checked help for families living with dementia: support groups, helplines and care services',
        theme_color: '#2f5d3a',
        background_color: '#fbf8f2',
        display: 'standalone',
        start_url: '/',
        icons: [{ src: 'favicon.svg', sizes: 'any', type: 'image/svg+xml', purpose: 'any' }],
      },
      workbox: {
        navigateFallbackDenylist: [/^\/api/],
      },
    }),
  ],
  build: {
    rolldownOptions: {
      output: {
        // React and the router change rarely: their own chunk caches across deploys of our code. Auth0 stays in the
        // lazy admin chunk, so families never download it.
        codeSplitting: {
          groups: [{ name: 'vendor', test: /node_modules[\\/](react|react-dom|react-router|scheduler)/ }],
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test/setup.ts'],
  },
  server: {
    // The Spring Boot app serves the API on 8080 in local development; API_PROXY points elsewhere.
    proxy: {
      '/api': process.env.API_PROXY ?? 'http://localhost:8080',
    },
  },
})
