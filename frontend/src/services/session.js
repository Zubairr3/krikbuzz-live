const TOKEN_KEY = 'kb-token';
const USER_KEY = 'kb-user';

export function getToken() {
  try {
    return localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
}

export function getSession() {
  const token = getToken();
  if (!token) return null;
  try {
    const storedUser = JSON.parse(localStorage.getItem(USER_KEY) || 'null');
    const part = token.split('.')[1];
    if (!part) throw new Error('Invalid token');
    const binary = atob(part.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(part.length / 4) * 4, '='));
    const bytes = Uint8Array.from(binary, character => character.charCodeAt(0));
    const payload = JSON.parse(new TextDecoder().decode(bytes));
    if (payload.exp && payload.exp * 1000 <= Date.now()) {
      clearSession();
      return null;
    }
    return { token, user: storedUser || { id: Number(payload.sub), email: payload.email, name: payload.name, role: payload.role } };
  } catch {
    clearSession();
    return null;
  }
}

export function saveSession(authResponse) {
  if (!authResponse?.token || !authResponse?.user) throw new Error('The server returned an incomplete sign-in response.');
  localStorage.setItem(TOKEN_KEY, authResponse.token);
  localStorage.setItem(USER_KEY, JSON.stringify(authResponse.user));
  return { token: authResponse.token, user: authResponse.user };
}

export function clearSession() {
  try {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  } catch {
    // App state can still clear if browser storage is unavailable.
  }
}
