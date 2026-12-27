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
import { KrikbuzzMark } from './components/KrikbuzzMark';
import { TeamIdentity } from './components/TeamIdentity';
import { applyTheme, initialTheme } from './services/theme';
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
  const [theme, setTheme] = useState(initialTheme);
  const [backendUnavailable, setBackendUnavailable] = useState(null);
  const [retrying, setRetrying] = useState(false);
  const live = useMatchLive(matchId, backendUnavailable === false);
  const match = matches.find(item => item.id === matchId);

  useEffect(() => applyTheme(theme), [theme]);

  async function loadMatches() {
    setRetrying(true);
    try {
      const items = await api('/api/matches');
      setMatches(items);
      setBackendUnavailable(false);
      setNotice('');
      if (items.length && !items.some(item => item.id === matchId)) setMatchId(items[0].id);
    } catch (error) {
      setBackendUnavailable(true);
      setNotice('');
    } finally { setRetrying(false); }
  }

  useEffect(() => {
    loadMatches();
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
    <header><a className="brand" href="#top"><KrikbuzzMark className="brandmark"/><span>KRIK<span className="lime">BUZZ</span><small>LIVE MATCH CENTRE</small></span></a>
      <div className="header-right"><span className="live demo-live"><i/> DEMO SIMULATION</span>
        <button className="theme-toggle" type="button" aria-label={`Switch to ${theme === 'light' ? 'dark' : 'light'} mode`} onClick={() => setTheme(value => value === 'light' ? 'dark' : 'light')}>{theme === 'light' ? '☾' : '☀'}</button>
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
      {backendUnavailable === true && <section className="backend-state" role="alert">
        <div><b>Backend connection unavailable</b><p>Live match data cannot be loaded. Start Spring Boot to use the real application; no preview or mock score is being shown.</p></div>
        <button className="green" disabled={retrying} onClick={loadMatches}>{retrying ? 'Retrying…' : 'Retry connection'}</button>
      </section>}
      <div className="eyebrow">THE GAME, AS IT HAPPENS <span>✳</span></div>
      <div className="title-row"><div><h1>Match <em>centre.</em></h1><p className="sub">Every delivery. Every conversation. One place.</p></div>
      </div>
      <div className="match-selector" aria-label="Select a match">
        <label htmlFor="match-select">SELECT A MATCH</label>
        <select id="match-select" value={matchId} onChange={event => setMatchId(event.target.value)}>
          <option value="" disabled>Choose a match</option>
          {matches.map(item => <option key={item.id} value={item.id}>
            {item.id === 'csk-mi' ? 'CSK vs MI' : item.id === 'rcb-kkr' ? 'RCB vs KKR' : `${item.teamA} vs ${item.teamB}`} — {item.id === 'demo' ? 'Original demo · DEMO SIMULATION' : item.id.startsWith('india-') ? 'International · DEMO SIMULATION' : 'IPL · DEMO SIMULATION'}
          </option>)}
        </select>
        {match && <div className="selected-match-context"><div className="selected-teams"><TeamIdentity name={match.teamA}/><b>{match.teamA}</b><span className="versus">vs</span><b>{match.teamB}</b><TeamIdentity name={match.teamB}/></div><span>{match.id === 'demo' ? 'Original demo' : match.id.startsWith('india-') ? 'International simulation' : 'IPL simulation'} · DEMO SIMULATION</span></div>}
      </div>
      {(notice || live.error) && <div className="notice" role="status">{notice || live.error}<button aria-label="Dismiss message" onClick={() => setNotice('')}>×</button></div>}
      {showAuth && !session && <AuthForm onClose={() => setShowAuth(false)} onAuthenticated={authenticate} onNotice={setNotice}/>}
      {backendUnavailable === false && <Scoreboard match={match} matchId={matchId} connected={live.connected} score={live.score} balls={live.balls} onPush={enablePush}/>}
      {backendUnavailable === false && <>
      <InningsRecap matchId={matchId} score={live.score}/>
      <nav className="tabs" aria-label="Match features">{[['match', 'Ball by ball'], ['predict', 'Predictions'], ['fans', 'Fan zone'], ['ask', 'Ask the match'], ...(session?.user?.role === 'ADMIN' ? [['admin', 'Admin']] : [])].map(([key, label]) =>
        <button className={tab === key ? 'selected' : ''} aria-current={tab === key ? 'page' : undefined} onClick={() => setTab(key)} key={key}>{label}</button>)}</nav>
      {tab === 'match' && <div className="columns"><BallFeed matchId={matchId} balls={live.balls}/><aside className="card"><div className="section-head"><div><label>FAN PULSE</label><h2>Top predictors</h2></div><span>🏅</span></div>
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
      </>}
    </main>
    <footer>KRIKBUZZ LIVE <span>Built for the last ball and the next one.</span></footer>
  </div>;
}

createRoot(document.getElementById('root')).render(<App/>);
