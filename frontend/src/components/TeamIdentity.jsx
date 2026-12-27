const identities = {
  India: { abbr: 'IND', color: '#1d4ed8', accent: '#f97316' },
  Pakistan: { abbr: 'PAK', color: '#166534', accent: '#ecfdf5' },
  Australia: { abbr: 'AUS', color: '#eab308', accent: '#14532d' },
  England: { abbr: 'ENG', color: '#1e3a8a', accent: '#dc2626' },
  'Chennai Super Kings': { abbr: 'CSK', color: '#2563eb', accent: '#facc15' },
  'Mumbai Indians': { abbr: 'MI', color: '#1d4ed8', accent: '#38bdf8' },
  'Royal Challengers Bengaluru': { abbr: 'RCB', color: '#991b1b', accent: '#d97706' },
  'Kolkata Knight Riders': { abbr: 'KKR', color: '#4c1d95', accent: '#facc15' },
  'Blue Falcons': { abbr: 'BF', color: '#1e40af', accent: '#93c5fd' },
  'Green Lions': { abbr: 'GL', color: '#166534', accent: '#bef264' },
};

export function TeamIdentity({ name, className = '' }) {
  const identity = identities[name] || { abbr: (name || '?').split(/\s+/).map(p => p[0]).join('').slice(0, 3).toUpperCase(), color: '#64748b', accent: '#e2e8f0' };
  return <span className={`team-identity-mark ${className}`} style={{ '--team-color': identity.color, '--team-accent': identity.accent }} title={name}>
    <span aria-hidden="true">{identity.abbr}</span>
  </span>;
}

export function teamName(name) { return name || 'Team unavailable'; }
