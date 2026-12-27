import { useState } from 'react';
import { api } from '../../services/api';

export function AskPanel({ matchId, authenticated, onSignIn }) {
  const [question, setQuestion] = useState('');
  const [answer, setAnswer] = useState('');
  const [voiceState, setVoiceState] = useState('idle');
  const [voiceError, setVoiceError] = useState('');
  const [recognition, setRecognition] = useState(null);
  async function ask() {
    if (!question.trim()) return;
    try { setAnswer((await api(`/api/matches/${matchId}/ask`, { method: 'POST', body: JSON.stringify({ question: question.trim() }) })).answer); }
    catch (error) { setAnswer(error.message); }
  }
  function speak() {
    if (voiceState === 'listening') {
      recognition?.stop();
      return;
    }
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Recognition) { setVoiceError('Voice input is not supported in this browser.'); setVoiceState('unsupported'); return; }
    const instance = new Recognition();
    instance.continuous = false;
    instance.interimResults = false;
    instance.onstart = () => { setVoiceState('listening'); setVoiceError(''); };
    instance.onend = () => setVoiceState('idle');
    instance.onerror = event => {
      setVoiceState('idle');
      if (event.error === 'no-speech') {
        setVoiceError('No speech was detected. Try again, or type your question below.');
        return;
      }
      setVoiceError(event.error === 'not-allowed' || event.error === 'service-not-allowed'
        ? 'Microphone permission was denied. Allow microphone access and try again.'
        : event.error === 'audio-capture'
          ? 'No microphone was available. Check your device and retry, or type your question.'
          : `Voice recognition could not complete (${event.error || 'unknown error'}). You can retry or type your question.`);
    };
    instance.onresult = event => setQuestion(event.results[0][0].transcript);
    setRecognition(instance);
    try { instance.start(); }
    catch { setVoiceError('Voice recognition could not start.'); setVoiceState('idle'); }
  }
  return <section className="card panel"><label>YOUR CRICKET COMPANION</label><h2>Ask the match.</h2>
    <p>Answers are grounded in this match’s recorded scorecard. Try “Who is batting?” or “What is the score?”</p>
    {authenticated
      ? <div className="askrow"><input aria-label="Ask a question about this match" placeholder="Ask about this match…" value={question} onChange={event => setQuestion(event.target.value)} onKeyDown={event => event.key === 'Enter' && ask()} />
        <button className="green" onClick={ask}>Ask →</button>
        <button className={voiceState === 'listening' ? 'voice-button listening' : 'voice-button'} aria-pressed={voiceState === 'listening'} onClick={speak}>
          <span aria-hidden="true">🎙</span> {voiceState === 'listening' ? 'Listening… Stop' : 'Voice'}
        </button></div>
      : <div className="signin-prompt"><span>Sign in to ask about this match.</span><button className="green" onClick={onSignIn}>Sign in</button></div>}
    {voiceError && <p className="voice-error" role="alert">{voiceError}</p>}
    {answer && <blockquote aria-live="polite">{answer}</blockquote>}
  </section>;
}
