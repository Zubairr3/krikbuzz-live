import test from 'node:test';
import assert from 'node:assert/strict';
import { clearSession, getSession, saveSession } from './session.js';

const values = new Map();
globalThis.localStorage = {
  getItem: key => values.has(key) ? values.get(key) : null,
  setItem: (key, value) => values.set(key, String(value)),
  removeItem: key => values.delete(key),
};

function tokenFor(payload) {
  const bytes = new TextEncoder().encode(JSON.stringify(payload));
  const binary = Array.from(bytes, byte => String.fromCharCode(byte)).join('');
  const encoded = btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
  return `header.${encoded}.signature`;
}

test.beforeEach(() => values.clear());

test('saves and restores the authenticated user across app reloads', () => {
  const response = { token: tokenFor({ sub: '42', email: 'fan@example.com', name: 'Zöe', role: 'FAN', exp: 4102444800 }),
    user: { id: 42, email: 'fan@example.com', name: 'Zöe', role: 'FAN' } };
  saveSession(response);
  assert.deepEqual(getSession(), response);
});

test('restores user details from a valid token if the user cache is missing', () => {
  const token = tokenFor({ sub: '42', email: 'fan@example.com', name: 'Zöe', role: 'FAN', exp: 4102444800 });
  localStorage.setItem('kb-token', token);
  assert.deepEqual(getSession(), { token, user: { id: 42, email: 'fan@example.com', name: 'Zöe', role: 'FAN' } });
});

test('clears an expired token and user cache', () => {
  localStorage.setItem('kb-token', tokenFor({ sub: '42', exp: 1 }));
  localStorage.setItem('kb-user', JSON.stringify({ id: 42, name: 'Fan' }));
  assert.equal(getSession(), null);
  assert.equal(localStorage.getItem('kb-token'), null);
  assert.equal(localStorage.getItem('kb-user'), null);
});

test('logout clears both local session values', () => {
  saveSession({ token: 'a.b.c', user: { id: 1, name: 'Fan' } });
  clearSession();
  assert.equal(getSession(), null);
});
