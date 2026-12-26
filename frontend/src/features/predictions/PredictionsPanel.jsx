import { useEffect, useRef, useState } from 'react';
import { api } from '../../services/api';

export function PredictionsPanel({ matchId, next, authenticated, onSignIn, onNotice, onLeaderboard }) {
  const [bucket, setBucket] = useState('6-10');
  const [locked, setLocked] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const submitLock = useRef(false);
  useEffect(() => {
    setLocked(null);
    if (!authenticated) return;
    api(`/api/matches/${matchId}/predictions/mine`)
      .then(result => setLocked(result.predictions?.find(item =>
        next && item.round === next.round && item.innings === next.innings && item.over === next.over) || null))
      .catch(() => {});
  }, [matchId, authenticated, next?.round, next?.innings, next?.over]);
  async function predict() {
    if (submitLock.current || locked) return;
    submitLock.current = true;
    setSubmitting(true);
    try {
      const saved = await api(`/api/matches/${matchId}/predictions`, { method: 'POST', body: JSON.stringify({ ...next, bucket }) });
      setLocked(saved);
      onNotice('Prediction locked for this over.');
      onLeaderboard((await api(`/api/matches/${matchId}/leaderboard`)).leaderboard);
    } catch (error) { onNotice(error.message); }
    finally { submitLock.current = false; setSubmitting(false); }
  }
  return <section className="card panel"><label>CALL THE OVER</label><h2>How many runs next over?</h2>
    <p>Pick a range before the first ball is bowled. The call locks when the over begins.</p>
    {locked && <div className="prediction-confirmation" role="status"><b>Prediction locked</b><span>{locked.bucket || bucket} runs · over {Number(locked.over) + 1}</span></div>}
    <div className="choices">{['0-5', '6-10', '11+'].map(value => <button disabled={Boolean(locked)} className={bucket === value ? 'choice active' : 'choice'} key={value} onClick={() => setBucket(value)}>{value}<small>RUNS</small></button>)}</div>
    {authenticated
      ? <button className="green" disabled={!next || Boolean(locked) || submitting} onClick={predict}>{locked ? 'Call locked' : submitting ? 'Locking…' : 'Lock my call →'}</button>
      : <div className="signin-prompt"><span>Sign in to lock a prediction and earn points.</span><button className="green" onClick={onSignIn}>Sign in</button></div>}
  </section>;
}
