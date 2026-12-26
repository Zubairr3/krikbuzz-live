import { api } from '../../services/api';
import { useEffect, useRef, useState } from 'react';

export function Scoreboard({ match, matchId, connected, score, balls, onPush }) {
  const current = score?.innings?.at(-1);
  return <section className="scorecard">
    <div className="scoretop"><span><b className="pulse"/> SCOREBOARD</span><span>{matchId === 'demo' && <b className="demo-tag">SIMULATED MATCH</b>} {score?.status || 'Loading match'} · INNINGS {score?.round || 1}</span></div>
    <div className="scoremain">
      <div className="teams">
        <div><strong>{match?.teamA || 'HOME'}</strong><small>BATTERS AT THE CREASE</small></div>
        <span className="versus">VS</span>
        <div className="alignright"><strong>{match?.teamB || 'AWAY'}</strong><small>{match?.maxOvers || 20} OVERS</small></div>
      </div>
      <div className="runs">{current?.runs ?? '—'}<span>/ {current?.wickets ?? '—'}</span></div>
      <div className="scoremeta"><span><b>{current?.overs || '0.0'}</b> OVERS</span>
        <span><b>{current?.runRate?.toFixed?.(2) || '0.00'}</b> RUN RATE</span>
        <span><b>{balls.at(-1)?.commentary || 'Waiting for the next delivery…'}</b></span>
      </div>
    </div>
    <div className="scorebottom"><span>DELIVERY <b>#{score?.lastSeq || 0}</b></span>
      <span>LIVE FEED <b>{connected ? 'CONNECTED' : 'RECONNECTING'}</b></span><button onClick={onPush}>♧ WICKET ALERTS</button></div>
  </section>;
}

export function InningsRecap({ matchId, score }) {
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const inFlight = useRef(false);
  const refresh = () => {
    if (!score || inFlight.current) return;
    const innings = score.innings?.at(-1)?.innings || 1;
    inFlight.current = true;
    setLoading(true);
    setError('');
    api(`/api/matches/${matchId}/innings/${score.round}/${innings}/summary`)
      .then(setSummary)
      .catch(e => setError(e.message))
      .finally(() => { inFlight.current = false; setLoading(false); });
  };
  useEffect(() => { refresh(); }, [matchId, score?.round, score?.innings?.at(-1)?.innings, score?.lastSeq]);
  return <section className="card summary-panel"><label>INNINGS RECAP</label>
    <h2>Three moments from the scorecard.</h2>
    {loading && <p>Refreshing the latest innings summary…</p>}
    {summary ? <><p>{summary.runs}/{summary.wickets} after {summary.overs} overs · {summary.complete ? 'Innings complete' : 'Live innings'}</p>
      <ol>{summary.highlights.map((highlight, index) => <li key={index}>{highlight}</li>)}</ol></>
      : <p>{error || (!loading ? 'Loading the latest innings summary…' : '')}</p>}
    {error && <p className="recap-error" role="alert">{error}</p>}
    <button className="plain" disabled={loading} onClick={refresh}>{loading ? 'Refreshing…' : 'Refresh recap ↻'}</button>
  </section>;
}

export function BallFeed({ balls }) {
  const recent = [...balls].reverse().slice(0, 12);
  const previousSeq = useRef(null);
  const [delivery, setDelivery] = useState(null);
  useEffect(() => {
    const latest = balls.at(-1);
    if (!latest) return;
    if (previousSeq.current === null) {
      previousSeq.current = latest.seq;
      return;
    }
    if (latest.seq <= previousSeq.current) return;
    previousSeq.current = latest.seq;
    if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return;
    setDelivery(latest);
    const timer = window.setTimeout(() => setDelivery(null), 2200);
    return () => window.clearTimeout(timer);
  }, [balls]);
  return <section className="card feed"><div className="section-head"><div><label>THE ACTION</label><h2>Ball by ball</h2></div><span className="count">{balls.length} DELIVERIES</span></div>
    {delivery && <div className={`delivery-animation ${delivery.wicket ? 'wicket' : delivery.totalRuns >= 4 ? 'boundary' : ''}`} aria-live="polite">
      <span className="pitch">Bat</span><span className="travelling-ball">●</span><span className="bat-swing">🏏</span>
      <strong>{delivery.wicket ? 'W 💥' : `+${delivery.totalRuns}`}</strong>
      {(delivery.totalRuns === 4 || delivery.totalRuns === 6) && <em>{delivery.totalRuns === 6 ? '🏏 SIX!' : '🎉 FOUR!'}</em>}
    </div>}
    {recent.length ? recent.map(ball => <article className="ball" key={ball.seq}>
      <div className="ballno">{ball.overLabel}<small>#{ball.seq}</small></div>
      <div className="ballcopy"><b>{ball.batter} <span>· {ball.bowler}</span></b><p>{ball.commentary || 'Delivery recorded.'}</p></div>
      <strong className={ball.wicket ? 'wicket' : ''}>{ball.wicket ? 'W' : ball.totalRuns}</strong>
    </article>) : <div className="empty">The innings is warming up. First ball coming soon.</div>}
  </section>;
}
