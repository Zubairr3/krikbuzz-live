import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { api } from './services/api';
import { clearSession, getSession, getToken, saveSession } from './services/session';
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
  const [session, setSession] = useState(() => getSession());
  const [accountOpen, setAccountOpen] = useState(false);
  const [notice, setNotice] = useState('');
  const [online, setOnline] = useState(() => navigator.onLine);
  const [installPrompt, setInstallPrompt] = useState(null);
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

  useEffect(() => {
    const updateOnline = () => setOnline(navigator.onLine);
    const captureInstall = event => { event.preventDefault(); setInstallPrompt(event); };
    window.addEventListener('online', updateOnline);
    window.addEventListener('offline', updateOnline);
    window.addEventListener('beforeinstallprompt', captureInstall);
    return () => {
      window.removeEventListener('online', updateOnline);
      window.removeEventListener('offline', updateOnline);
      window.removeEventListener('beforeinstallprompt', captureInstall);
    };
  }, []);

  useEffect(() => {
    const expireSession = () => {
      clearSession();
      setSession(null);
      setAccountOpen(false);
    };
    window.addEventListener('kb:unauthorized', expireSession);
    return () => window.removeEventListener('kb:unauthorized', expireSession);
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

  function requireSignIn() {
    setAccountOpen(false);
    setShowAuth(true);
    setNotice('Sign in or create a fan account to use this feature.');
  }

  function authenticate(result) {
    setSession(saveSession(result));
  }

  function logout() {
    clearSession();
    setSession(null);
    setAccountOpen(false);
    setShowAuth(false);
    setNotice('You have been signed out.');
  }

  return <div className="shell">
    <header><a className="brand" href="#top"><span className="brandmark">K</span><span>KRIK<span className="lime">BUZZ</span><small>LIVE MATCH CENTRE</small></span></a>
      <div className="header-right"><span className="live demo-live"><i/> DEMO SIMULATION</span>
        {!online && <span className="offline-status" role="status">OFFLINE · CACHED SCORE</span>}
        {installPrompt && <button className="signin" onClick={async () => { installPrompt.prompt(); await installPrompt.userChoice; setInstallPrompt(null); }}>Install app</button>}
        {session ? <div className="account-wrap">
          <button className="signin" aria-expanded={accountOpen} aria-haspopup="menu" onClick={() => setAccountOpen(value => !value)}>{session.user?.name || 'Fan account'} ▾</button>
          {accountOpen && <div className="account-menu" role="menu">
            <div className="account-identity"><b>{session.user?.name || 'Fan'}</b><small>{session.user?.email}</small></div>
            <button type="button" role="menuitem" onClick={logout}>Sign out</button>
          </div>}
        </div> : <button className="signin" onClick={() => setShowAuth(value => !value)}>Sign in</button>}
      </div>
    </header>
    <main id="top">
      <div className="eyebrow">THE GAME, AS IT HAPPENS <span>✳</span></div>
      <div className="title-row"><div><h1>Match <em>centre.</em></h1><p className="sub">Every delivery. Every conversation. One place.</p></div>
      </div>
      <div className="match-selector" aria-label="Choose simulated match">
        {matches.map(item => <button type="button" key={item.id} className={item.id === matchId ? 'match-card selected' : 'match-card'} onClick={() => setMatchId(item.id)}>
          <span className="match-category">{item.id === 'india-pakistan' ? 'FEATURED CLASSIC' : item.id.startsWith('india-') ? 'INTERNATIONAL' : item.id === 'demo' ? 'OTHER DEMO' : 'IPL DEMO'}</span>
          <b>{item.teamA} <small>vs</small> {item.teamB}</b>
          <span className="match-status">● Demo Simulation</span>
        </button>)}
      </div>
      {(notice || live.error) && <div className="notice" role="status">{notice || live.error}<button aria-label="Dismiss message" onClick={() => setNotice('')}>×</button></div>}
      {showAuth && !session && <AuthForm onClose={() => setShowAuth(false)} onAuthenticated={authenticate} onNotice={setNotice}/>}
      <Scoreboard match={match} matchId={matchId} connected={live.connected} score={live.score} balls={live.balls} onPush={enablePush}/>
      <InningsRecap matchId={matchId} score={live.score}/>
      <nav className="tabs" aria-label="Match features">{[['match', 'Ball by ball'], ['predict', 'Predictions'], ['fans', 'Fan zone'], ['ask', 'Ask the match'], ...(session?.user?.role === 'ADMIN' ? [['admin', 'Admin']] : [])].map(([key, label]) =>
        <button className={tab === key ? 'selected' : ''} aria-current={tab === key ? 'page' : undefined} onClick={() => setTab(key)} key={key}>{label}</button>)}</nav>
      {tab === 'match' && <div className="columns"><BallFeed balls={live.balls}/><aside className="card"><div className="section-head"><div><label>FAN PULSE</label><h2>Top predictors</h2></div><span>🏅</span></div>
        {live.leaderboard.length ? live.leaderboard.slice(0, 8).map(player => <div className="rank" key={player.userId}><span>{String(player.rank).padStart(2, '0')}</span><b>{player.name}</b><strong>{player.points} pts</strong></div>) : <div className="empty">Predict the next over and claim the top spot.</div>}
        <button className="green wide" onClick={() => setTab('predict')}>Make a prediction →</button></aside></div>}
      {tab === 'predict' && <PredictionsPanel matchId={matchId} next={live.next} authenticated={Boolean(session)} onSignIn={requireSignIn} onNotice={setNotice} onLeaderboard={players => live.setLeaderboard(players)}/>}
      {tab === 'fans' && <FanZone matchId={matchId} chat={live.chat} board={live.leaderboard} connected={live.chatConnected} authenticated={Boolean(session)} onSignIn={requireSignIn} onChat={messages => live.setChat(messages)} onNotice={setNotice}/>}
      {tab === 'ask' && <AskPanel matchId={matchId} authenticated={Boolean(session)} onSignIn={requireSignIn}/>}
      {tab === 'admin' && session?.user?.role === 'ADMIN' && <section className="card panel admin-panel">
        <label>ADMIN</label><h2>Simulation controls</h2>
        <p>Protected operations for the selected simulated match.</p>
        <div className="admin-actions">
          <button className="green" onClick={async () => {
            try { setNotice((await api(`/api/matches/${matchId}/simulate`, { method: 'POST' })).running ? 'Simulator is running.' : 'Simulator could not be started.'); }
            catch (error) { setNotice(error.message); }
          }}>Start/ensure simulator</button>
          <button onClick={async () => {
            try { setNotice(`Appended ${(await api(`/api/matches/${matchId}/simulate?balls=12`, { method: 'POST' })).appended} deliveries.`); }
            catch (error) { setNotice(error.message); }
          }}>Append 12 deliveries</button>
        </div>
      </section>}
    </main>
    <footer>KRIKBUZZ LIVE <span>Built for the last ball and the next one.</span></footer>
  </div>;
}

createRoot(document.getElementById('root')).render(<App/>);
