import { useState } from 'react';
import { api } from '../../services/api';

export function FanZone({ matchId, chat, board, connected, authenticated, onSignIn, onChat, onNotice }) {
  const [text, setText] = useState('');
  async function send() {
    if (!text.trim()) return;
    try {
      await api(`/api/matches/${matchId}/chat`, { method: 'POST', body: JSON.stringify({ text }) });
      setText('');
      onChat((await api(`/api/matches/${matchId}/chat?limit=50`)).messages);
    } catch (error) { onNotice(error.message); }
  }
  return <div className="columns"><section className="card"><div className="section-head"><div><label>THE STANDS</label><h2>Fan chat</h2></div><span>{connected ? '● LIVE' : '◌ RECONNECTING'}</span></div>
    <div className="messages" aria-live="polite">{chat.map((message, index) => <div className="message" key={message.id || index}><b>{message.name || 'Fan'}</b><p>{message.text}</p></div>)}</div>
    {authenticated
      ? <div className="send"><input aria-label="Chat message" maxLength="280" placeholder="Keep it cricket…" value={text} onChange={event => setText(event.target.value)} onKeyDown={event => event.key === 'Enter' && send()} /><button className="green" onClick={send}>Send</button></div>
      : <div className="signin-prompt"><span>Sign in to join the conversation.</span><button className="green" onClick={onSignIn}>Sign in</button></div>}
    <small>5 messages per 10 seconds · Be kind to fellow fans</small></section>
    <section className="card"><label>LEADERBOARD</label><h2>Standings</h2>{board.map(player => <div className="rank" key={player.userId}><span>{player.rank}</span><b>{player.name}</b><strong>{player.points} pts</strong></div>)}</section>
  </div>;
}
