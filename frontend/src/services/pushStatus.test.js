import test from 'node:test';
import assert from 'node:assert/strict';
import { pushStatusMessage } from './pushStatus.js';

test('push status is accurate for missing and invalid server configuration', () => {
  assert.equal(pushStatusMessage({ configured: false, publicKey: null }), 'Push service is not configured on the server');
  assert.equal(pushStatusMessage({ configured: true, publicKey: null }), 'Push service is not configured on the server');
  assert.equal(pushStatusMessage({ configured: true, publicKey: 'key' }), 'Push service is configured');
});
