import test from 'node:test';
import assert from 'node:assert/strict';
import { deliveryExperience, matchContextKey, shouldAnimateDelivery } from './deliveryExperience.js';

test('delivery experience is derived only from stored ball facts', () => {
  assert.equal(deliveryExperience({ wicket: true, totalRuns: 0 }).kind, 'wicket');
  assert.equal(deliveryExperience({ wicket: false, totalRuns: 6 }).kind, 'six');
  assert.equal(deliveryExperience({ wicket: false, totalRuns: 4 }).kind, 'four');
  assert.equal(deliveryExperience({ wicket: false, totalRuns: 0 }).kind, 'dot');
  assert.equal(deliveryExperience({ wicket: false, totalRuns: 2 }).label, '+2');
});

test('duplicate and replayed deliveries do not animate', () => {
  assert.equal(shouldAnimateDelivery(10, 11, false), true);
  assert.equal(shouldAnimateDelivery(11, 11, false), false);
  assert.equal(shouldAnimateDelivery(12, 11, false), false);
  assert.equal(shouldAnimateDelivery(10, 11, true), false);
});

test('match context keys isolate matches', () => {
  assert.equal(matchContextKey('demo'), 'demo');
  assert.notEqual(matchContextKey('demo'), matchContextKey('india-pakistan'));
});
