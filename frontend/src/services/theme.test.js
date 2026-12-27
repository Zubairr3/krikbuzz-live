import test from 'node:test';
import assert from 'node:assert/strict';
import { applyTheme, initialTheme } from './theme.js';

test('saved theme is used before system preference', () => {
  const values = new Map([['kb-theme', 'dark']]);
  globalThis.localStorage = { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
  globalThis.window = { matchMedia: () => ({ matches: false }) };
  assert.equal(initialTheme(), 'dark');
});

test('light is the default when no theme is saved', () => {
  globalThis.localStorage = { getItem: () => null, setItem: () => {} };
  globalThis.window = { matchMedia: () => ({ matches: true }) };
  assert.equal(initialTheme(), 'light');
});

test('applyTheme updates document and persists selection', () => {
  let stored;
  globalThis.localStorage = { setItem: (_key, value) => { stored = value; }, getItem: () => null };
  globalThis.document = { documentElement: { dataset: {}, style: {} } };
  applyTheme('dark');
  assert.equal(globalThis.document.documentElement.dataset.theme, 'dark');
  assert.equal(globalThis.document.documentElement.style.colorScheme, 'dark');
  assert.equal(stored, 'dark');
});
