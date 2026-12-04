/**
 * Where each seat goes around an oval table, in percent of the table's box. The viewer's seat
 * (or seat 0 when watching) is at the bottom, and seats follow clockwise, the order of play.
 */
export function seatPositions(
  maxSeats: number,
  bottomSeat: number,
  radius = { x: 44, y: 42 },
): { seat: number; x: number; y: number; angle: number }[] {
  return Array.from({ length: maxSeats }, (_, seat) => {
    const step = (seat - bottomSeat + maxSeats) % maxSeats;
    const angle = Math.PI / 2 + (step * 2 * Math.PI) / maxSeats;
    return {
      seat,
      angle,
      x: round(50 + radius.x * Math.cos(angle)),
      y: round(50 + radius.y * Math.sin(angle)),
    };
  });
}

function round(n: number) {
  return Math.round(n * 100) / 100;
}
