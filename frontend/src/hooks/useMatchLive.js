import { useEffect, useState } from 'react';
import { api, websocketBase } from '../services/api';

export function useMatchLive(matchId) {
  const [snapshot, setSnapshot] = useState({ score: null, balls: [], chat: [], leaderboard: [], next: null });
  const [error, setError] = useState('');

  useEffect(() => {
    let stopped = false;
    let ballSocket;
    let eventSocket;
    let reconnectTimer;
    let eventReconnectTimer;
    let reconnectDelay = 500;
    let eventReconnectDelay = 500;
    let lastSeq = 0;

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
        lastSeq = ballPage.balls.at(-1)?.seq || 0;
        setSnapshot({ score, balls: ballPage.balls, chat: chatPage.messages || [],
          leaderboard: leaderboard.leaderboard || [], next });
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
      ballSocket.onopen = () => { reconnectDelay = 500; };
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
          ]).then(([score, next, leaderboard]) => setSnapshot(previous => ({
            ...previous,
            score,
            next,
            ...(leaderboard ? { leaderboard: leaderboard.leaderboard || [] } : {}),
          }))).catch(() => {});
        } catch { /* Ignore malformed socket frames; replay recovers stored deliveries. */ }
      };
      ballSocket.onclose = scheduleReconnect;
    }

    function openEventSocket() {
      if (stopped) return;
      const base = websocketBase();
      eventSocket = new WebSocket(`${base}/ws/events?matchId=${matchId}`);
      eventSocket.onopen = () => { eventReconnectDelay = 500; };
      eventSocket.onmessage = event => {
        try {
          const message = JSON.parse(event.data);
          if (message.type === 'chat') setSnapshot(previous => ({
            ...previous, chat: [...previous.chat, message.data],
          }));
        } catch { /* Ignore malformed event frames. */ }
      };
      eventSocket.onclose = () => {
        if (stopped || eventReconnectTimer) return;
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
  }, [matchId]);

  return {
    ...snapshot,
    error,
    setChat: messages => setSnapshot(previous => ({ ...previous, chat: messages })),
    setLeaderboard: leaderboard => setSnapshot(previous => ({ ...previous, leaderboard })),
  };
}
