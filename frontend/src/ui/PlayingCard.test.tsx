import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { PlayingCard } from './PlayingCard';

describe('PlayingCard', () => {
  it('names the card for screen readers', () => {
    render(<PlayingCard code="Td" />);
    expect(screen.getByRole('img', { name: 'Ten of diamonds' })).toBeInTheDocument();
  });

  it('uses four colors only when asked', () => {
    const { rerender } = render(<PlayingCard code="Qd" />);
    expect(screen.getByRole('img')).toHaveClass('text-suit-red');
    rerender(<PlayingCard code="Qd" fourColor />);
    expect(screen.getByRole('img')).toHaveClass('text-suit-blue');
  });

  it('renders a card back without a code', () => {
    render(<PlayingCard faceDown />);
    expect(screen.getByRole('img', { name: 'Face-down card' })).toBeInTheDocument();
  });
});
