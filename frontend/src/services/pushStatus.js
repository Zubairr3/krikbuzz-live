export function pushStatusMessage(status) {
  if (!status?.configured || !status?.publicKey) {
    return 'Push service is not configured on the server';
  }
  return 'Push service is configured';
}
