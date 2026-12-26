import { api } from '../../services/api';
import { useState } from 'react';

export function AskPanel({ matchId }) {
  const [question, setQuestion] = useState('');
  const [answer, setAnswer] = useState('');
  async function ask() {
    try { setAnswer((await api(`/api/matches/${matchId}/ask`, { method: 'POST', body: JSON.stringify({ question }) })).answer); }
    catch (e) { setAnswer(e.message); }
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
    <div className="askrow"><input placeholder="Ask about this match…" value={question} onChange={e => setQuestion(e.target.value)} onKeyDown={e => e.key === 'Enter' && ask()}/>
      <button className="green" onClick={ask}>Ask ↗</button><button onClick={speak}>🎙 Voice</button></div>
    {answer && <blockquote>{answer}</blockquote>}
  </section>;
}
