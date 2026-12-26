import test from 'node:test';
import assert from 'node:assert/strict';
import { pushPublicKey, pushStatusMessage } from './pushStatus.js';

test('push status is accurate for missing and invalid server configuration', () => {
  assert.equal(pushStatusMessage({ configured: false, publicKey: null }), 'Push service is not configured on the server');
  assert.equal(pushStatusMessage({ configured: true, publicKey: null }), 'Push service is not configured on the server');
  assert.equal(pushStatusMessage({ configured: true, publicKey: 'key' }), 'Push service is configured');
});

test('public key is read from the server response', () => {
  assert.equal(pushPublicKey({ configured: true, publicKey: 'server-key' }), 'server-key');
  assert.equal(pushPublicKey({ configured: false, publicKey: 'stale-key' }), null);
  assert.equal(pushPublicKey({ configured: true, publicKey: null }), null);
});
