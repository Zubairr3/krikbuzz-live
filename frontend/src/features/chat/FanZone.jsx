
import { useState } from 'react';
import { api } from '../../services/api';

export function FanZone({ matchId, chat, board, connected, authenticated, onSignIn, onChat, onNotice }) {
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [rateLimitNotice, setRateLimitNotice] = useState('');

  async function send() {
    const messageText = text.trim();

    if (!messageText || sending) return;

    setSending(true);
    setRateLimitNotice('');

    try {
      await api(`/api/matches/${matchId}/chat`, {
        method: 'POST',
        body: JSON.stringify({ text: messageText })
      });

      setText('');

      try {
        const response = await api(`/api/matches/${matchId}/chat?limit=50`);
        onChat(response.messages);
      } catch (refreshError) {
        onNotice?.('Message sent, but the chat could not be refreshed.');
      }

    } catch (error) {
      if (error.status === 429) {
        const seconds = Number(error.retryAfter);
        const waitMessage = Number.isFinite(seconds) && seconds > 0
          ? `Please wait ${seconds} seconds before sending another message.`
          : 'Please wait a few seconds before sending another message.';

        const notice = `Message limit reached! You can send only 5 messages in 10 seconds. ${waitMessage}`;

        setRateLimitNotice(notice);
        onNotice?.(notice);
      } else {
        onNotice?.(error.message || 'Unable to send your message. Please try again.');
      }
    } finally {
      setSending(false);
    }
  }

  return (
    <div className="columns">
      <section className="card">
        <div className="section-head">
          <div>
            <label>THE STANDS</label>
            <h2>Fan chat</h2>
          </div>
          <span>{connected ? '● LIVE' : '◌ RECONNECTING'}</span>
        </div>

        <div className="messages" aria-live="polite">
          {chat.map((message, index) => (
            <div className="message" key={message.id || index}>
              <b>{message.name || 'Fan'}</b>
              <p>{message.text}</p>
            </div>
          ))}
        </div>

        {rateLimitNotice && (
          <div
            className="chat-rate-limit"
            role="alert"
            aria-live="assertive"
          >
            {rateLimitNotice}
          </div>
        )}

        {authenticated ? (
          <div className="send">
            <input
              aria-label="Chat message"
              maxLength="280"
              placeholder="Keep it cricket…"
              value={text}
              onChange={event => {
                setText(event.target.value);
                setRateLimitNotice('');
              }}
              onKeyDown={event => {
                if (event.key === 'Enter') {
                  event.preventDefault();
                  send();
                }
              }}
            />

            <button
              className="green"
              disabled={sending || !text.trim()}
              onClick={send}
            >
              {sending ? 'Sending…' : 'Send'}
            </button>
          </div>
        ) : (
          <div className="signin-prompt">
            <span>Sign in to join the conversation.</span>
            <button className="green" onClick={onSignIn}>
              Sign in
            </button>
          </div>
        )}

        <small>5 messages per 10 seconds · Be kind to fellow fans</small>
      </section>

      <section className="card">
        <label>LEADERBOARD</label>
        <h2>Standings</h2>

        {board.map(player => (
          <div className="rank" key={player.userId}>
            <span>{player.rank}</span>
            <b>{player.name}</b>
            <strong>{player.points} pts</strong>
          </div>
        ))}
      </section>
    </div>
  );
}