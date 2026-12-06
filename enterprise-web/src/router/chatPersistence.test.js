import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import assert from 'node:assert/strict'

test('chat survives main and admin navigation but is discarded on login', () => {
  const app = readFileSync(new URL('../App.vue', import.meta.url), 'utf8')
  const layout = readFileSync(new URL('../layouts/MainLayout.vue', import.meta.url), 'utf8')
  assert.match(app, /<keep-alive\s+v-if="\$route\.path !== '\/login'"\s+include="MainLayout">/i)
  assert.match(layout, /<keep-alive\s+include="Chat">/i)
})
