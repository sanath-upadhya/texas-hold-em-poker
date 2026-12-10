import { describe, expect, it } from 'vitest';
import { changesLine, deployBy, duration, stepName } from './deploy';
import type { DeployResponse } from '../api/types';

describe('deploy words', () => {
  it('says how long a deploy took', () => {
    expect(duration('2026-12-10T08:00:00Z', '2026-12-10T08:00:45Z')).toBe('45 s');
    expect(duration('2026-12-10T08:00:00Z', '2026-12-10T08:04:52Z')).toBe('4 min 52 s');
    expect(duration('2026-12-10T08:00:00Z', '2026-12-10T09:03:00Z')).toBe('1 h 3 min');
  });

  it('names the command line for deploys run on the server', () => {
    expect(deployBy({ requestedBy: null } as DeployResponse)).toBe('Command line');
    expect(deployBy({ requestedBy: 'sanath' } as DeployResponse)).toBe('sanath');
  });

  it('counts changes and names steps', () => {
    expect(changesLine(1)).toBe('1 change since the live version');
    expect(changesLine(3)).toBe('3 changes since the live version');
    expect(stepName(['Pull', 'Back up'], 2)).toBe('Back up');
    expect(stepName(['Pull'], null)).toBeNull();
  });
});
