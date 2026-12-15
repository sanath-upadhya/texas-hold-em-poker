import type { ButtonHTMLAttributes, Ref } from 'react';

type Variant = 'primary' | 'secondary' | 'danger' | 'destructive' | 'ghost';

const variants: Record<Variant, string> = {
  primary: 'bg-accent text-on-accent font-bold hover:bg-accent-hover',
  secondary: 'bg-surface-2 text-text font-semibold border border-border hover:bg-[#2c3a4d]',
  danger: 'border-2 border-danger text-danger-text font-bold hover:bg-danger/10',
  /** Filled red, for actions that can't be undone. */
  destructive: 'bg-danger-strong text-white font-bold hover:bg-danger-strong-hover',
  ghost: 'text-text-2 border border-border hover:bg-surface',
};

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  loading?: boolean;
  ref?: Ref<HTMLButtonElement>;
}

export function Button({
  variant = 'primary',
  loading = false,
  disabled,
  className = '',
  children,
  ...rest
}: ButtonProps) {
  return (
    <button
      {...rest}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      className={`inline-flex min-h-11 items-center justify-center gap-2 rounded-[10px] px-4 transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${variants[variant]} ${className}`}
    >
      {loading && (
        <span
          className="size-4 animate-spin rounded-full border-2 border-current border-t-transparent"
          aria-hidden="true"
        />
      )}
      {children}
    </button>
  );
}
