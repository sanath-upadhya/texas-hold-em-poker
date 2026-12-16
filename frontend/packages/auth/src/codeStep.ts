// Shared by the two code pages (sign-up and password reset).

export const CODE_LENGTH = 6;

export type Message = { tone: 'error' | 'success'; text: string } | null;

export const NEW_CODE_SENT: Message = {
  tone: 'success',
  text: 'We sent a new code. The previous code no longer works.',
};

export function incorrectCode(remaining: number): string {
  return `Incorrect code. ${remaining} ${remaining === 1 ? 'attempt' : 'attempts'} left.`;
}

export const START_AGAIN_CLASS =
  'inline-flex h-12 items-center justify-center rounded-[10px] bg-accent font-bold text-on-accent hover:bg-accent-hover';
