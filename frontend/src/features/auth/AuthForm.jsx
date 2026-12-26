import { useState } from 'react';
import { api } from '../../services/api';

export function AuthForm({ onClose, onNotice }) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  async function submit(mode) {
    try {
      const result = await api(`/api/auth/${mode}`, { method: 'POST',
        body: JSON.stringify(mode === 'signup' ? { email, password, name } : { email, password }) });
      localStorage.setItem('kb-token', result.token);
      onNotice(`Signed in as ${result.user.name}`);
      onClose();
    } catch (e) { onNotice(e.message); }
  }
  return <section className="auth card"><div className="section-head"><h2>Welcome to the stands</h2><button onClick={onClose} aria-label="Close sign in">×</button></div>
    <div className="authgrid"><input placeholder="Your name (signup)" value={name} onChange={e => setName(e.target.value)}/>
      <input placeholder="Email" type="email" value={email} onChange={e => setEmail(e.target.value)}/>
      <input placeholder="Password · 8+ characters" type="password" value={password} onChange={e => setPassword(e.target.value)}/></div>
    <button className="green" onClick={() => submit('login')}>Log in</button>
    <button className="plain" onClick={() => submit('signup')}>Create fan account</button>
  </section>;
}
