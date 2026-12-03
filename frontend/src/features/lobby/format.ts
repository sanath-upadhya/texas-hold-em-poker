const chips = new Intl.NumberFormat('en-US');

export function formatChips(amount: number): string {
  return chips.format(amount);
}
