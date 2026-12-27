import { useEffect, useState } from 'react';
import { api, websocketBase } from '../services/api';

export function useMatchLive(matchId, enabled = true) {
  const [snapshot, setSnapshot] = useState({ score: null, balls: [], chat: [], leaderboard: [], next: null, connected: false, chatConnected: false });
  const [error, setError] = useState('');

  useEffect(() => {
    let stopped = false;
    if (!enabled) {
      setSnapshot({ score: null, balls: [], chat: [], leaderboard: [], next: null, connected: false, chatConnected: false });
      setError('');
      return () => { stopped = true; };
    }
    setSnapshot({ score: null, balls: [], chat: [], leaderboard: [], next: null, connected: false, chatConnected: false });
    setError('');
    let ballSocket;
    let eventSocket;
    let reconnectTimer;
    let eventReconnectTimer;
    let reconnectDelay = 500;
    let eventReconnectDelay = 500;
    let lastSeq = 0;
    let lastChatId = 0;
    let chatReplayCursor = 0;
    let chatReplayPromise;
    let snapshotScore;
    const knownChatIds = new Set();

    function appendChat(messages) {
      const fresh = messages.filter(message => !knownChatIds.has(message.id));
      if (!fresh.length) return;
      fresh.forEach(message => knownChatIds.add(message.id));
      lastChatId = Math.max(lastChatId, ...fresh.map(message => Number(message.id) || 0));
      setSnapshot(previous => {
        return { ...previous, chat: [...previous.chat, ...fresh].sort((a, b) => a.id - b.id) };
      });
    }

    async function replayChat() {
      if (stopped) return;
      if (chatReplayPromise) return chatReplayPromise;
      const replay = (async () => {
        try {
          while (!stopped) {
            const page = await api(`/api/matches/${matchId}/chat?since=${chatReplayCursor}&limit=200`);
            const messages = page.messages || [];
            appendChat(messages);
            if (messages.length) chatReplayCursor = Math.max(chatReplayCursor,
              ...messages.map(message => Number(message.id) || 0));
            if (messages.length < 200) break;
          }
        } catch { /* Live events continue; a later reconnect retries stored chat replay. */ }
      })();
      chatReplayPromise = replay;
      try { await replay; }
      finally { if (chatReplayPromise === replay) chatReplayPromise = undefined; }
    }

    async function connect() {
      try {
        const [score, ballPage, chatPage, leaderboard, next] = await Promise.all([
          api(`/api/matches/${matchId}/scoreboard`),
          api(`/api/matches/${matchId}/balls?since=0`),
          api(`/api/matches/${matchId}/chat?limit=50`),
          api(`/api/matches/${matchId}/leaderboard`),
          api(`/api/matches/${matchId}/predictions/next`),
        ]);
        if (stopped) return;
        const currentRound = score.round || 1;
        const currentInnings = score.innings?.at(-1)?.innings || 1;
        const matchBalls = (ballPage.balls || []).filter(ball =>
          ball.round === currentRound && ball.innings === currentInnings);
        snapshotScore = score;
        lastSeq = matchBalls.at(-1)?.seq || 0;
        lastChatId = Math.max(0, ...(chatPage.messages || []).map(message => Number(message.id) || 0));
        chatReplayCursor = lastChatId;
        (chatPage.messages || []).forEach(message => knownChatIds.add(message.id));
        setSnapshot({ score, balls: matchBalls, chat: chatPage.messages || [],
          leaderboard: leaderboard.leaderboard || [], next, connected: false, chatConnected: false });
        setError('');
      } catch (e) {
        if (!stopped) setError(e.message);
      }
      if (stopped) return;

      openSockets();
    }

    function scheduleReconnect() {
      if (stopped || reconnectTimer) return;
      reconnectTimer = window.setTimeout(() => {
        reconnectTimer = undefined;
        openBallSocket();
      }, reconnectDelay);
      reconnectDelay = Math.min(reconnectDelay * 2, 8000);
    }

    function openSockets() {
      openBallSocket();
      openEventSocket();
    }

    function openBallSocket() {
      if (stopped) return;
      const base = websocketBase();
      ballSocket = new WebSocket(`${base}/ws?matchId=${matchId}&since=${lastSeq}`);
      ballSocket.onopen = () => {
        reconnectDelay = 500;
        setSnapshot(previous => ({ ...previous, connected: true }));
      };
      ballSocket.onmessage = event => {
        try {
          const ball = JSON.parse(event.data);
          if (ball.type !== 'ball' || ball.seq <= lastSeq) return;
          lastSeq = ball.seq;
          setSnapshot(previous => ({ ...previous, balls: [...previous.balls, ball] }));
          if (ball.wicket && 'Notification' in window && Notification.permission === 'granted') {
            new Notification('Wicket!', { body: `${ball.batter} — ${ball.commentary || 'A wicket has fallen.'}` });
          }
          const refreshLeaderboard = (ball.legal && ball.ballInOver === 6) || ball.wicket;
          Promise.all([
            api(`/api/matches/${matchId}/scoreboard`),
            api(`/api/matches/${matchId}/predictions/next`),
            refreshLeaderboard ? api(`/api/matches/${matchId}/leaderboard`) : Promise.resolve(null),
          ]).then(([score, next, leaderboard]) => {
            snapshotScore = score;
            const round = score.round || 1;
            const innings = score.innings?.at(-1)?.innings || 1;
            setSnapshot(previous => {
              const balls = previous.balls.filter(item => item.round === round && item.innings === innings);
              return {
                ...previous,
                balls,
                score,
                next,
                ...(leaderboard ? { leaderboard: leaderboard.leaderboard || [] } : {}),
              };
            });
          }).catch(() => {});
        } catch { /* Ignore malformed socket frames; replay recovers stored deliveries. */ }
      };
      ballSocket.onclose = () => {
        setSnapshot(previous => ({ ...previous, connected: false }));
        scheduleReconnect();
      };
    }

    function openEventSocket() {
      if (stopped) return;
      const base = websocketBase();
      eventSocket = new WebSocket(`${base}/ws/events?matchId=${matchId}`);
      eventSocket.onopen = () => {
        if (stopped) return;
        eventReconnectDelay = 500;
        setSnapshot(previous => ({ ...previous, chatConnected: true }));
        replayChat();
      };
      eventSocket.onmessage = event => {
        try {
          const message = JSON.parse(event.data);
          if (message.type === 'chat' && message.data) appendChat([message.data]);
        } catch { /* Ignore malformed event frames. */ }
      };
      eventSocket.onclose = () => {
        if (stopped) return;
        setSnapshot(previous => ({ ...previous, chatConnected: false }));
        if (eventReconnectTimer) return;
        eventReconnectTimer = window.setTimeout(() => {
          eventReconnectTimer = undefined;
          openEventSocket();
        }, eventReconnectDelay);
        eventReconnectDelay = Math.min(eventReconnectDelay * 2, 8000);
      };
    }

    connect();
    return () => {
      stopped = true;
      window.clearTimeout(reconnectTimer);
      window.clearTimeout(eventReconnectTimer);
      ballSocket?.close();
      eventSocket?.close();
    };
  }, [matchId, enabled]);

  return {
    ...snapshot,
    error,
    setChat: messages => setSnapshot(previous => ({ ...previous, chat: messages })),
    setLeaderboard: leaderboard => setSnapshot(previous => ({ ...previous, leaderboard })),
  };
}
