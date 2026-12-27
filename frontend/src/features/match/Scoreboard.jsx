import { api } from '../../services/api';
import { useEffect, useRef, useState } from 'react';
import { TeamIdentity } from '../../components/TeamIdentity';

export function Scoreboard({ match, matchId, connected, score, balls, onPush }) {
  const current = score?.innings?.at(-1);
  const roundBalls = balls.filter(ball => ball.round === (score?.round || ball.round));
  const currentInnings = current?.innings || 1;
  const inningsBalls = roundBalls.filter(ball => ball.innings === currentInnings);
  const battingTeam = currentInnings === 1 ? match?.teamA : match?.teamB;
  const roster = currentInnings === 1 ? (match?.teamARoster || []) : (match?.teamBRoster || []);
  const bowlingRoster = currentInnings === 1 ? (match?.teamBRoster || []) : (match?.teamARoster || []);
  const crease = deriveCrease(roster, inningsBalls);
  const battingStats = batterStats(inningsBalls);
  const bowlingStats = bowlerStats(inningsBalls);
  const striker = crease ? battingStats.get(crease.striker) : null;
  const nonStriker = crease ? battingStats.get(crease.nonStriker) : null;
  const currentBowler = inningsBalls.at(-1)?.bowler;
  const bowler = bowlingStats.get(currentBowler);
  const target = currentInnings === 2
    ? (roundBalls.filter(ball => ball.innings === 1).reduce((sum, ball) => sum + (ball.totalRuns || 0), 0) + 1)
    : null;
  const requiredRuns = target ? Math.max(0, target - (current?.runs || 0)) : null;
  const legalBallsRemaining = target ? Math.max(0, (match?.maxOvers || 5) * 6 - (current?.legalBalls ?? inningsBalls.filter(ball => ball.legal).length)) : null;
  const requiredRate = requiredRuns != null && legalBallsRemaining ? (requiredRuns * 6 / legalBallsRemaining).toFixed(2) : null;
  return <section className="scorecard">
    <div className="scoretop"><span><b className="pulse"/> SCOREBOARD</span><span><b className="demo-tag">DEMO · INNINGS {currentInnings}</b></span></div>
    <div className="scoremain">
      <div className="teams">
        <div className="team-identity"><TeamIdentity name={match?.teamA}/><strong>{match?.teamA || 'Team unavailable'}</strong></div>
        <span className="versus">VS</span>
        <div className="team-identity alignright"><TeamIdentity name={match?.teamB}/><strong>{match?.teamB || 'Team unavailable'}</strong></div>
      </div>
      <div className="runs">{current?.runs ?? '—'}<span>/ {current?.wickets ?? '—'}</span></div>
      <div className="scoremeta"><span><b>{current?.overs || '0.0'}</b> OVERS</span>
        <span><b>{current?.runRate?.toFixed?.(2) || '0.00'}</b> RUN RATE</span>
        {target && <span><b>{requiredRuns}</b> NEED · RRR {requiredRate || '—'} · TARGET {target}</span>}
        <span><b>{battingTeam || 'Unknown team'}</b> BATTING · DEMO SIMULATION</span>
      </div>
      {crease && inningsBalls.length > 0 ? <div className="player-cards">
        <div className="player-card batting"><label>BATTING</label>
          <PlayerLine name={crease.striker} stats={striker} striker />
          <PlayerLine name={crease.nonStriker} stats={nonStriker} />
        </div>
        <div className="player-card bowling"><label>BOWLING</label>
          {bowler ? <><b>{currentBowler}</b><small>{oversFromBalls(bowler.balls)} OVERS · {bowler.runs} RUNS · {bowler.wickets} WKT · {economy(bowler.runs, bowler.balls)} ECON</small></>
            : <small>Bowling statistics unavailable</small>}
        </div>
      </div> : <p className="player-data-fallback">Crease and player statistics are unavailable until recorded deliveries establish them.</p>}
    </div>
    <div className="scorebottom"><span>DELIVERY <b>#{score?.lastSeq || 0}</b></span>
      <span>LIVE FEED <b>{connected ? 'CONNECTED' : 'RECONNECTING'}</b></span><button onClick={onPush}>♧ WICKET ALERTS</button></div>
  </section>;
}

function initials(name) {
  return (name || '').split(/\s+/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase();
}

function oversFromBalls(balls) {
  return `${Math.floor((balls || 0) / 6)}.${(balls || 0) % 6}`;
}

function economy(runs, balls) {
  return balls ? (runs * 6 / balls).toFixed(2) : '0.00';
}

function PlayerLine({ name, stats, striker }) {
  const runs = stats?.runs ?? null;
  const balls = stats?.balls ?? null;
  const fours = stats?.fours ?? null;
  const sixes = stats?.sixes ?? null;
  const sr = runs != null && balls ? (runs * 100 / balls).toFixed(1) : '—';
  return <div className="player-line"><b>{striker ? '◆ ' : ''}{name || 'Unavailable'}</b>
    <span>{runs == null ? '—' : runs} R · {balls == null ? '—' : balls} B · {fours == null ? '—' : fours}×4 · {sixes == null ? '—' : sixes}×6 · {sr} SR</span></div>;
}

function batterStats(balls) {
  const stats = new Map();
  balls.forEach(ball => {
    const s = stats.get(ball.batter) || { runs: 0, balls: 0, fours: 0, sixes: 0 };
    s.runs += ball.runs || 0;
    if (ball.legal) s.balls++;
    if (ball.runs === 4) s.fours++;
    if (ball.runs === 6) s.sixes++;
    stats.set(ball.batter, s);
  });
  return stats;
}

function bowlerStats(balls) {
  const stats = new Map();
  balls.forEach(ball => {
    const s = stats.get(ball.bowler) || { balls: 0, runs: 0, wickets: 0 };
    if (ball.legal) s.balls++;
    s.runs += ball.totalRuns || 0;
    if (ball.wicket && ball.wicketType !== 'run out') s.wickets++;
    stats.set(ball.bowler, s);
  });
  return stats;
}

function deriveCrease(roster, balls) {
  if (!roster.length || !balls.length) return null;
  let striker = 0;
  let nonStriker = 1;
  let next = 2;
  balls.forEach(ball => {
    if (ball.wicket) {
      if (next < 11) striker = next++;
    } else {
      const ran = (ball.runs || 0) + ((ball.extraType === 'BYE' || ball.extraType === 'LEG_BYE') ? (ball.extras || 0) : 0);
      if (ran % 2 === 1) [striker, nonStriker] = [nonStriker, striker];
    }
    if (ball.legal && ball.ballInOver === 6) [striker, nonStriker] = [nonStriker, striker];
  });
  return { striker: roster[striker] || null, nonStriker: roster[nonStriker] || null };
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

export function BallFeed({ matchId, balls }) {
  const recent = [...balls].reverse().slice(0, 12);
  const previousSeq = useRef(null);
  const previousMatch = useRef(matchId);
  const [delivery, setDelivery] = useState(null);
  useEffect(() => {
    if (previousMatch.current !== matchId) {
      previousMatch.current = matchId;
      previousSeq.current = null;
      setDelivery(null);
    }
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
  }, [matchId, balls]);
  return <section className="card feed"><div className="section-head"><div><label>THE ACTION</label><h2>Ball by ball</h2></div><span className="count">{balls.length} DELIVERIES</span></div>
    {delivery && <div className={`delivery-animation ${delivery.wicket ? 'wicket' : delivery.totalRuns >= 4 ? 'boundary' : ''}`} aria-live="polite">
      <span className="pitch">Bat</span><span className="travelling-ball">●</span><span className="bat-swing">🏏</span>
      <strong>{delivery.wicket ? 'W 💥' : `+${delivery.totalRuns}`}</strong>
      {(delivery.totalRuns === 4 || delivery.totalRuns === 6) && <em>{delivery.totalRuns === 6 ? '🏏 SIX!' : '🎉 FOUR!'}</em>}
    </div>}
    {recent.length ? <><div className="delivery-timeline" aria-label="Recent deliveries">{recent.slice().reverse().map(ball =>
      <span key={ball.seq} className={`delivery-chip ${deliveryClass(ball)}`} title={`${ball.overLabel} · ${ball.batter} v ${ball.bowler}`}>{deliveryLabel(ball)}</span>)}</div>
      {recent.map(ball => <article className="ball" key={ball.seq}>
        <div className="ballno">{ball.overLabel}<small>#{ball.seq}</small></div>
        <div className="ballcopy"><b>{ball.batter} <span>· {ball.bowler}</span></b><p>{ball.commentary || deliveryDescription(ball)}</p></div>
        <strong className={ball.wicket ? 'wicket' : ''}>{deliveryLabel(ball)}</strong>
      </article>)}</> : <div className="empty">The innings is warming up. First ball coming soon.</div>}
  </section>;
}

function deliveryLabel(ball) {
  if (ball.wicket) return 'W';
  if (ball.extraType === 'WIDE') return 'Wd';
  if (ball.extraType === 'NO_BALL') return 'Nb';
  return String(ball.runs ?? ball.totalRuns ?? 0);
}

function deliveryClass(ball) {
  if (ball.wicket) return 'wicket';
  if (ball.extraType === 'WIDE' || ball.extraType === 'NO_BALL') return 'extra';
  if ((ball.runs || 0) >= 6) return 'six';
  if ((ball.runs || 0) >= 4) return 'four';
  if ((ball.runs || 0) === 0) return 'dot';
  return 'run';
}

function deliveryDescription(ball) {
  if (ball.wicket) return `WICKET! ${ball.batter} is dismissed${ball.wicketType ? ` (${ball.wicketType})` : ''}.`;
  if (ball.extraType === 'WIDE') return `Wide ball — ${ball.extras || ball.totalRuns || 1} extra run${(ball.extras || ball.totalRuns || 1) === 1 ? '' : 's'}.`;
  if (ball.extraType === 'NO_BALL') return `No ball — ${ball.totalRuns || ball.runs || 1} run${(ball.totalRuns || ball.runs || 1) === 1 ? '' : 's'} recorded.`;
  if ((ball.runs || 0) === 0) return `${ball.batter} defends the delivery.`;
  return `${ball.batter} scores ${ball.runs} run${ball.runs === 1 ? '' : 's'}.`;
}
