import { ROLE_NAMES } from '../../core/admin/admin';
import type { AccountStatus, Role } from '../../core/api/types';

/** A pill for staff roles; plain text for players. */
export function RoleBadge({ role }: { role: Role }) {
  if (role === 'PLAYER') return <span className="text-[13px] text-text-2">Player</span>;
  return (
    <span className="whitespace-nowrap rounded-full border border-accent/40 bg-accent/10 px-2 py-0.5 text-[12px] font-semibold text-accent">
      {ROLE_NAMES[role]}
    </span>
  );
}

/** A red pill for locked accounts; plain green text for active ones. */
export function StatusBadge({ status }: { status: AccountStatus }) {
  if (status === 'ACTIVE') return <span className="text-[13px] text-success">Active</span>;
  return (
    <span className="whitespace-nowrap rounded-full border border-danger/50 bg-danger/10 px-2 py-0.5 text-[12px] font-semibold text-danger-text">
      Locked
    </span>
  );
}
