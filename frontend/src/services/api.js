
import { getToken } from './session';

const API_BASE = import.meta.env.VITE_API_URL || '';

export async function api(path, options = {}) {
  const token = getToken();

  const headers = {
    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...options.headers,
  };

  let response;

  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...options,
      headers,
    });
  } catch {
    throw new Error(
      'Unable to reach the server. Check that the backend is running and try again.'
    );
  }

  if (!response.ok) {
    if (response.status === 401 && typeof window !== 'undefined') {
      window.dispatchEvent(new Event('kb:unauthorized'));
    }

    let message = 'The server could not complete this request.';

    if (response.status === 404) {
      message = 'The requested match or resource was not found.';
    }

    if (response.status === 429) {
      message = 'Message limit reached. Please wait before sending another message.';
    }

    if (response.status === 500) {
      message = 'The server encountered an unexpected problem.';
    }

    if (response.status === 503) {
      message = 'The service is temporarily unavailable.';
    }

    try {
      const data = await response.json();

      const serverMessage = data.message || data.error;

      if (
        serverMessage &&
        !/^Request failed \(\d+\)$/.test(serverMessage)
      ) {
        message = serverMessage;
      }

      if (data.fields && typeof data.fields === 'object') {
        const details = Object.entries(data.fields)
          .map(([field, detail]) => `${field}: ${detail}`)
          .join('. ');

        if (details) {
          message = `${message}. ${details}`;
        }
      }
    } catch {
      // Keep the default status-specific message.
    }

    const error = new Error(message);
    error.status = response.status;
    error.retryAfter = response.headers.get('Retry-After');

    throw error;
  }

  if (response.status === 204) return null;

  return response.json();
}

export function websocketBase() {
  const origin = API_BASE
    ? new URL(API_BASE).origin
    : window.location.origin;

  return origin.replace(/^http/, 'ws');
}