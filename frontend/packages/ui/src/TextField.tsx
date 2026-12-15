import { useId, type InputHTMLAttributes } from 'react';

export interface TextFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: string;
  error?: string;
}

/** A labelled input with an optional hint, replaced by the error message when there is one. */
export function TextField({ label, hint, error, id, className = '', ...rest }: TextFieldProps) {
  const autoId = useId();
  const inputId = id ?? autoId;
  const messageId = `${inputId}-message`;
  const message = error ?? hint;
  return (
    <div className={`flex flex-col gap-1.5 ${className}`}>
      <label htmlFor={inputId} className="text-sm font-medium text-text-2">
        {label}
      </label>
      <input
        {...rest}
        id={inputId}
        aria-invalid={error ? true : undefined}
        aria-describedby={message ? messageId : undefined}
        className={`h-12 rounded-[10px] border bg-surface px-3.5 text-base text-text placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent ${
          error ? 'border-danger' : 'border-border'
        }`}
      />
      {message && (
        <span id={messageId} className={`text-[13px] ${error ? 'text-danger-text' : 'text-muted'}`}>
          {message}
        </span>
      )}
    </div>
  );
}
