import { useState } from 'react';
import { api } from '../../services/api';

export function AuthForm({ onClose, onAuthenticated, onNotice }) {
  const [mode, setMode] = useState('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(event) {
    event.preventDefault();
    if (busy) return;
    setError('');
    setBusy(true);
    try {
      const normalizedEmail = email.trim();
      const result = await api(`/api/auth/${mode}`, {
        method: 'POST',
        body: JSON.stringify(mode === 'signup'
          ? { email: normalizedEmail, password, name: name.trim() }
          : { email: normalizedEmail, password }),
      });
      onAuthenticated(result);
      onNotice(mode === 'signup' ? `Account created. Welcome, ${result.user.name}.` : `Welcome back, ${result.user.name}.`);
      onClose();
    } catch (failure) {
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }

  return <section className="auth card" aria-labelledby="auth-title">
    <div className="section-head">
      <h2 id="auth-title">Welcome to the stands</h2>
      <button type="button" onClick={onClose} aria-label="Close sign in">×</button>
    </div>
    <div className="auth-tabs" role="tablist" aria-label="Account access">
      <button type="button" role="tab" aria-selected={mode === 'login'} className={mode === 'login' ? 'active' : ''}
        onClick={() => { setMode('login'); setError(''); }}>Log in</button>
      <button type="button" role="tab" aria-selected={mode === 'signup'} className={mode === 'signup' ? 'active' : ''}
        onClick={() => { setMode('signup'); setError(''); }}>Create account</button>
    </div>
    <form onSubmit={submit}>
      <div className="authgrid">
        {mode === 'signup' && <label className="auth-field">Name
          <input autoComplete="name" required maxLength="60" value={name} onChange={event => setName(event.target.value)} />
        </label>}
        <label className="auth-field">Email
          <input autoComplete="email" required maxLength="254" placeholder="you@example.com" type="email" value={email} onChange={event => setEmail(event.target.value)} />
        </label>
        <label className="auth-field">Password
          <input autoComplete={mode === 'signup' ? 'new-password' : 'current-password'} required
            minLength={mode === 'signup' ? 8 : 1} maxLength="72"
            placeholder={mode === 'signup' ? 'At least 8 characters' : 'Your password'} type="password"
            value={password} onChange={event => setPassword(event.target.value)} />
        </label>
      </div>
      {error && <p className="auth-error" role="alert">{error}</p>}
      <button className="green" type="submit" disabled={busy}>{busy ? 'Please wait…' : mode === 'signup' ? 'Create fan account' : 'Log in'}</button>
    </form>
  </section>;
}
