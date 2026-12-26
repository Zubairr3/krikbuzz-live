const API_BASE = import.meta.env.VITE_API_URL || '';

export function getToken() {
  return localStorage.getItem('kb-token');
}

export async function api(path, options = {}) {
  const token = getToken();
  const headers = {
    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...options.headers,
  };
  const response = await fetch(`${API_BASE}${path}`, { ...options, headers });
  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try {
      const data = await response.json();
      message = data.message || data.error || message;
    } catch { /* Keep the status message when the server has no JSON body. */ }
    throw new Error(message);
  }
  if (response.status === 204) return null;
  return response.json();
}

export function websocketBase() {
  const origin = API_BASE ? new URL(API_BASE).origin : window.location.origin;
  return origin.replace(/^http/, 'ws');
}
