export function deliveryExperience(ball) {
  if (!ball) return null;
  if (ball.wicket) return { kind: 'wicket', runs: 0, label: 'W 💥' };
  const runs = Number(ball.totalRuns) || 0;
  if (runs === 6) return { kind: 'six', runs, label: '+6' };
  if (runs === 4) return { kind: 'four', runs, label: '+4' };
  return { kind: runs === 0 ? 'dot' : 'runs', runs, label: `+${runs}` };
}

export function shouldAnimateDelivery(previousSeq, latestSeq, reducedMotion) {
  return !reducedMotion && previousSeq != null && latestSeq > previousSeq;
}

export function matchContextKey(matchId) {
  return String(matchId || '');
}
