import { api } from '../../services/api';
import { useState } from 'react';

export function PredictionsPanel({ matchId, next, onNotice, onLeaderboard }) {
  const [bucket, setBucket] = useState('6-10');
  async function predict() {
    try {
      await api(`/api/matches/${matchId}/predictions`, { method: 'POST',
        body: JSON.stringify({ ...next, bucket }) });
      onNotice('Prediction locked for this over.');
      onLeaderboard((await api(`/api/matches/${matchId}/leaderboard`)).leaderboard);
    } catch (e) { onNotice(e.message); }
  }
  return <section className="card panel"><label>CALL THE OVER</label><h2>How many runs next over?</h2>
    <p>Pick a range before the first ball is bowled. The call locks when the over begins.</p>
    <div className="choices">{['0-5', '6-10', '11+'].map(value => <button className={bucket === value ? 'choice active' : 'choice'} key={value} onClick={() => setBucket(value)}>{value}<small>RUNS</small></button>)}</div>
    <button className="green" disabled={!next} onClick={predict}>Lock my call ↗</button>
  </section>;
}
