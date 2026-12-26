import { api } from './api';
import { getToken } from './session';
import { pushPublicKey, pushStatusMessage } from './pushStatus.js';

function decodeApplicationKey(value) {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  return Uint8Array.from(atob(base64 + '='.repeat((4 - base64.length % 4) % 4)), c => c.charCodeAt(0));
}

function encodeKey(value) {
  return btoa(String.fromCharCode(...new Uint8Array(value)))
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export async function enableWicketPush() {
  if (!('serviceWorker' in navigator) || !('PushManager' in window)) {
    throw new Error('Background push is not supported in this browser');
  }
  if (!getToken()) throw new Error('Sign in before enabling background wicket alerts');
  if (await Notification.requestPermission() !== 'granted') {
    throw new Error('Notification permission was not granted');
  }
  const status = await api('/api/push/vapid');
  const publicKey = pushPublicKey(status);
  if (!publicKey) throw new Error(pushStatusMessage(status));
  const registration = await navigator.serviceWorker.ready;
  const subscription = await registration.pushManager.getSubscription()
    || await registration.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: decodeApplicationKey(publicKey),
    });
  await api('/api/push/subscriptions', {
    method: 'POST',
    body: JSON.stringify({
      endpoint: subscription.endpoint,
      p256dh: encodeKey(subscription.getKey('p256dh')),
      auth: encodeKey(subscription.getKey('auth')),
    }),
  });
}
