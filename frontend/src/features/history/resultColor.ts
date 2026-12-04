/** Green for chips won, red for chips lost, grey for neither. */
export function resultColor(n: number) {
  return n > 0 ? 'text-success' : n < 0 ? 'text-danger-text' : 'text-muted';
}
