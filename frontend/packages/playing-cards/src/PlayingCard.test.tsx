import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { PlayingCard } from './PlayingCard.tsx';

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

  it('draws artwork on court cards and aces but not on number cards', () => {
    const { container, rerender } = render(<PlayingCard code="Kh" />);
    expect(container.querySelector('svg')).toBeInTheDocument();
    rerender(<PlayingCard code="As" size="sm" />);
    expect(container.querySelector('svg')).toBeInTheDocument();
    rerender(<PlayingCard code="9c" />);
    expect(container.querySelector('svg')).not.toBeInTheDocument();
  });

  it('keeps the smallest court cards plain apart from a rim', () => {
    const { container } = render(<PlayingCard code="Qd" size="xs" />);
    expect(container.querySelector('svg')).not.toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Queen of diamonds' })).toHaveTextContent('Q');
  });

  it('renders a card back without a code', () => {
    render(<PlayingCard faceDown />);
    expect(screen.getByRole('img', { name: 'Face-down card' })).toBeInTheDocument();
  });
});
