export function pushStatusMessage(status) {
  if (!status?.configured || !status?.publicKey) {
    return 'Push service is not configured on the server';
  }
  return 'Push service is configured';
}

export function pushPublicKey(status) {
  if (!status?.configured || typeof status.publicKey !== 'string' || status.publicKey.length === 0) {
    return null;
  }
  return status.publicKey;
}
