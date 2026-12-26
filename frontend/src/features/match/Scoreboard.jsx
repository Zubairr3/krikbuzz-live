import { api } from '../../services/api';
import { useEffect, useState } from 'react';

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
  const refresh = () => {
    if (!score) return;
    const innings = score.innings?.at(-1)?.innings || 1;
    api(`/api/matches/${matchId}/innings/${score.round}/${innings}/summary`)
      .then(setSummary).catch(e => setError(e.message));
  };
  useEffect(() => { refresh(); }, [matchId, score?.round, score?.innings?.at(-1)?.innings, score?.lastSeq]);
  return <section className="card summary-panel"><label>INNINGS RECAP</label>
    <h2>Three moments from the scorecard.</h2>
    {summary ? <><p>{summary.runs}/{summary.wickets} after {summary.overs} overs · {summary.complete ? 'Innings complete' : 'Live innings'}</p>
      <ol>{summary.highlights.map((highlight, index) => <li key={index}>{highlight}</li>)}</ol></>
      : <p>{error || 'Loading the latest innings summary…'}</p>}
    <button className="plain" onClick={refresh}>Refresh recap ↻</button>
  </section>;
}

export function BallFeed({ balls }) {
  const recent = [...balls].reverse().slice(0, 12);
  return <section className="card feed"><div className="section-head"><div><label>THE ACTION</label><h2>Ball by ball</h2></div><span className="count">{balls.length} DELIVERIES</span></div>
    {recent.length ? recent.map(ball => <article className="ball" key={ball.seq}>
      <div className="ballno">{ball.overLabel}<small>#{ball.seq}</small></div>
      <div className="ballcopy"><b>{ball.batter} <span>· {ball.bowler}</span></b><p>{ball.commentary || 'Delivery recorded.'}</p></div>
      <strong className={ball.wicket ? 'wicket' : ''}>{ball.wicket ? 'W' : ball.totalRuns}</strong>
    </article>) : <div className="empty">The innings is warming up. First ball coming soon.</div>}
  </section>;
}
