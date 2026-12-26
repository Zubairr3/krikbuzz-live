import { useState } from 'react';
import { api } from '../../services/api';

export function AskPanel({ matchId, authenticated, onSignIn }) {
  const [question, setQuestion] = useState('');
  const [answer, setAnswer] = useState('');
  async function ask() {
    if (!question.trim()) return;
    try { setAnswer((await api(`/api/matches/${matchId}/ask`, { method: 'POST', body: JSON.stringify({ question: question.trim() }) })).answer); }
    catch (error) { setAnswer(error.message); }
  }
  function speak() {
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Recognition) { setAnswer('Voice input is not supported in this browser.'); return; }
    const recognition = new Recognition();
    recognition.onresult = event => setQuestion(event.results[0][0].transcript);
    recognition.start();
  }
  return <section className="card panel"><label>YOUR CRICKET COMPANION</label><h2>Ask the match.</h2>
    <p>Answers are grounded in this match’s recorded scorecard. Try “Who is batting?” or “What is the score?”</p>
    {authenticated
      ? <div className="askrow"><input aria-label="Ask a question about this match" placeholder="Ask about this match…" value={question} onChange={event => setQuestion(event.target.value)} onKeyDown={event => event.key === 'Enter' && ask()} />
        <button className="green" onClick={ask}>Ask →</button><button onClick={speak}>🎙 Voice</button></div>
      : <div className="signin-prompt"><span>Sign in to ask about this match.</span><button className="green" onClick={onSignIn}>Sign in</button></div>}
    {answer && <blockquote aria-live="polite">{answer}</blockquote>}
  </section>;
}
