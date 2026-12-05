import { useMutation } from '@tanstack/react-query';
import { useEffect, useId, useRef, useState } from 'react';
import { useServices } from '../../app/services';
import type { PrivateTableResponse } from '../../core/api/types';
import { inviteLink, inviteMessage } from '../../core/privateTables/invite';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { InviteByUsername } from './InviteByUsername';

/**
 * At a private table: the invite link and code to send friends, with Copy and (where the device
 * has one) the share sheet. The host also gets New link and Close table.
 */
export function InviteDialog({
  table,
  onClose,
}: {
  table: PrivateTableResponse;
  onClose: () => void;
}) {
  const { api, queryClient } = useServices();
  const titleId = useId();
  const closeRef = useRef<HTMLButtonElement>(null);
  const [copied, setCopied] = useState(false);
  const [confirmClose, setConfirmClose] = useState(false);
  const link = inviteLink(window.location.origin, table.inviteCode);
  const message = inviteMessage(table.name, link, table.inviteCode);
  const canShare = typeof navigator.share === 'function';

  useEffect(() => {
    closeRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  useEffect(() => {
    if (!copied) return;
    const timer = setTimeout(() => setCopied(false), 2500);
    return () => clearTimeout(timer);
  }, [copied]);

  const update = (next: PrivateTableResponse) => {
    queryClient.setQueryData(['private-table', table.id], next);
    void queryClient.invalidateQueries({ queryKey: ['private-tables'] });
  };
  const newLink = useMutation({
    mutationFn: () => api.newInviteCode(table.id),
    onSuccess: (next) => {
      update(next);
      setCopied(false);
    },
  });
  const close = useMutation({
    mutationFn: () => api.closePrivateTable(table.id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['private-table', table.id] });
      void queryClient.invalidateQueries({ queryKey: ['private-tables'] });
      onClose();
    },
  });

  async function copy() {
    try {
      await navigator.clipboard.writeText(message);
      setCopied(true);
    } catch {
      // No clipboard (an old browser or no permission): select the link to copy by hand.
      document.getElementById(`${titleId}-link`)?.focus();
    }
  }

  async function share() {
    try {
      await navigator.share({ title: table.name, text: message });
    } catch {
      // Cancelled, or the share sheet failed: nothing to do.
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/60 p-4 sm:items-center">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className="flex max-h-full w-full max-w-md flex-col gap-4 overflow-y-auto rounded-2xl border border-border bg-surface p-5 shadow-[0_20px_40px_rgba(0,0,0,.5)]"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="flex flex-col gap-1">
            <h2 id={titleId} className="text-lg font-semibold">
              Invite friends
            </h2>
            <p className="text-sm text-text-2">
              Anyone with this link can join while the table is open.
            </p>
          </div>
          <button
            ref={closeRef}
            type="button"
            aria-label="Close"
            onClick={onClose}
            className="grid size-11 shrink-0 place-items-center rounded-[10px] text-text-2 hover:bg-surface-2"
          >
            <svg
              viewBox="0 0 24 24"
              className="size-5"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              aria-hidden="true"
            >
              <path d="M6 6l12 12M18 6L6 18" />
            </svg>
          </button>
        </div>

        <div className="flex gap-2">
          <input
            id={`${titleId}-link`}
            readOnly
            value={link}
            aria-label="Invite link"
            onFocus={(e) => e.currentTarget.select()}
            className="h-11 min-w-0 flex-1 rounded-[10px] border border-border bg-bg px-3 text-[14px] text-text-2"
          />
          <Button onClick={() => void copy()}>{copied ? 'Copied' : 'Copy invite'}</Button>
        </div>
        <p role="status" className="sr-only">
          {copied ? 'Invite copied' : ''}
        </p>

        <div className="flex items-center justify-between gap-3 rounded-xl border border-border bg-surface-2 px-4 py-3">
          <div className="flex flex-col">
            <span className="text-[12px] font-semibold uppercase tracking-[.08em] text-muted">
              Or share the code
            </span>
            <span
              className="font-mono text-2xl font-bold tracking-[.25em]"
              aria-label={`Invite code ${table.inviteCode.split('').join(' ')}`}
            >
              {table.inviteCode}
            </span>
          </div>
          {canShare && (
            <Button variant="secondary" onClick={() => void share()}>
              Share…
            </Button>
          )}
        </div>

        {table.host && !table.closing && <InviteByUsername tableId={table.id} />}

        {table.host && (
          <div className="flex flex-col gap-3 border-t border-border pt-4">
            <span className="text-[12px] font-semibold uppercase tracking-[.08em] text-muted">
              Host
            </span>
            {(newLink.error ?? close.error) && (
              <Alert tone="error">{(newLink.error ?? close.error)?.message}</Alert>
            )}
            {confirmClose ? (
              <div className="flex flex-col gap-3 rounded-xl border border-danger/60 bg-danger/10 p-3">
                <p className="text-sm text-text">
                  Close {table.name}?{' '}
                  {table.players > 0
                    ? "Any hand in progress plays out, then everyone's chips go back to their balance."
                    : 'Nobody is sitting there, so it closes now.'}
                </p>
                <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
                  <Button variant="secondary" onClick={() => setConfirmClose(false)}>
                    Keep it open
                  </Button>
                  <Button
                    variant="destructive"
                    loading={close.isPending}
                    onClick={() => close.mutate()}
                  >
                    Close table
                  </Button>
                </div>
              </div>
            ) : (
              <>
                <div className="flex flex-wrap gap-2">
                  <Button
                    variant="secondary"
                    loading={newLink.isPending}
                    onClick={() => newLink.mutate()}
                  >
                    New link
                  </Button>
                  {!table.closing && (
                    <Button variant="destructive" onClick={() => setConfirmClose(true)}>
                      Close table
                    </Button>
                  )}
                </div>
                <p className="text-[12px] text-muted">
                  {newLink.isSuccess
                    ? 'New link ready. The old one no longer works.'
                    : 'A new link stops the old one working; players who already joined stay.'}
                </p>
              </>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

/** The header button that opens the invite. */
export function InviteButton({ onClick }: { onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label="Invite friends"
      title="Invite friends"
      className="inline-flex h-11 min-w-11 items-center justify-center gap-1.5 rounded-[10px] bg-accent px-3 text-[14px] font-bold text-on-accent hover:bg-accent-hover"
    >
      <svg
        viewBox="0 0 24 24"
        className="size-5"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        aria-hidden="true"
      >
        <circle cx="9" cy="8" r="4" />
        <path d="M2 21a7 7 0 0 1 14 0M19 8v6M16 11h6" />
      </svg>
      <span className="hidden sm:inline">Invite</span>
    </button>
  );
}
