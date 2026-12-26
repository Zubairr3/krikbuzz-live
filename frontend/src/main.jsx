import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { api, getToken } from './services/api';
import { enableWicketPush } from './services/push';
import { useMatchLive } from './hooks/useMatchLive';
import { AuthForm } from './features/auth/AuthForm';
import { AskPanel } from './features/ask/AskPanel';
import { FanZone } from './features/chat/FanZone';
import { BallFeed, InningsRecap, Scoreboard } from './features/match/Scoreboard';
import { PredictionsPanel } from './features/predictions/PredictionsPanel';
import './style.css';

function App() {
  const [matches, setMatches] = useState([]);
  const [matchId, setMatchId] = useState('demo');
  const [tab, setTab] = useState('match');
  const [showAuth, setShowAuth] = useState(false);
  const [notice, setNotice] = useState('');
  const live = useMatchLive(matchId);
  const match = matches.find(item => item.id === matchId);

  useEffect(() => {
    api('/api/matches').then(items => {
      setMatches(items);
      if (items.length && !items.some(item => item.id === matchId)) setMatchId(items[0].id);
    }).catch(error => setNotice(error.message));
  }, []);

  useEffect(() => {
    if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});
  }, []);

  async function enablePush() {
    try {
      if (!getToken()) {
        setNotice('Sign in before enabling background wicket alerts.');
        setShowAuth(true);
        return;
      }
      await enableWicketPush();
      setNotice('Background wicket alerts enabled.');
    } catch (error) { setNotice(error.message); }
  }

  return <div className="shell">
    <header><a className="brand" href="#top"><span className="brandmark">K</span><span>KRIK<span className="lime">BUZZ</span><small>LIVE MATCH CENTRE</small></span></a>
      <div className="header-right"><span className="live"><i/> MATCH LIVE</span><button className="signin" onClick={() => setShowAuth(value => !value)}>{getToken() ? 'Fan account' : 'Sign in'}</button></div>
    </header>
    <main id="top">
      <div className="eyebrow">THE GAME, AS IT HAPPENS <span>✳</span></div>
      <div className="title-row"><div><h1>Match <em>centre.</em></h1><p className="sub">Every delivery. Every conversation. One place.</p></div>
        <select aria-label="Choose match" value={matchId} onChange={event => setMatchId(event.target.value)}>{matches.map(item => <option key={item.id} value={item.id}>{item.title || `${item.teamA} v ${item.teamB}`}</option>)}</select>
      </div>
      {(notice || live.error) && <div className="notice" role="status">{notice || live.error}<button aria-label="Dismiss message" onClick={() => setNotice('')}>×</button></div>}
      {showAuth && <AuthForm onClose={() => setShowAuth(false)} onNotice={setNotice}/>}
      <Scoreboard match={match} score={live.score} balls={live.balls} onPush={enablePush}/>
      <InningsRecap matchId={matchId} score={live.score}/>
      <nav className="tabs" aria-label="Match features">{[['match', 'Ball by ball'], ['predict', 'Predictions'], ['fans', 'Fan zone'], ['ask', 'Ask the match']].map(([key, label]) =>
        <button className={tab === key ? 'selected' : ''} aria-current={tab === key ? 'page' : undefined} onClick={() => setTab(key)} key={key}>{label}</button>)}</nav>
      {tab === 'match' && <div className="columns"><BallFeed balls={live.balls}/><aside className="card"><div className="section-head"><div><label>FAN PULSE</label><h2>Top predictors</h2></div><span>🏅</span></div>
        {live.leaderboard.length ? live.leaderboard.slice(0, 8).map(player => <div className="rank" key={player.userId}><span>{String(player.rank).padStart(2, '0')}</span><b>{player.name}</b><strong>{player.points} pts</strong></div>) : <div className="empty">Predict the next over and claim the top spot.</div>}
        <button className="green wide" onClick={() => setTab('predict')}>Make a prediction →</button></aside></div>}
      {tab === 'predict' && <PredictionsPanel matchId={matchId} next={live.next} onNotice={setNotice} onLeaderboard={players => live.setLeaderboard(players)}/>}
      {tab === 'fans' && <FanZone matchId={matchId} chat={live.chat} board={live.leaderboard} onChat={messages => live.setChat(messages)} onNotice={setNotice}/>}
      {tab === 'ask' && <AskPanel matchId={matchId}/>}
    </main>
    <footer>KRIKBUZZ LIVE <span>Built for the last ball and the next one.</span></footer>
  </div>;
}

createRoot(document.getElementById('root')).render(<App/>);
