import type { GraphCommit } from '../api/types';

export const LANE_COLORS = ['#2dd4bf', '#a78bfa', '#f59e0b', '#f472b6', '#38bdf8', '#a3e635', '#fb7185'];

export interface LaidOutCommit {
  commit: GraphCommit;
  lane: number;
  /** 0 = newest (top of the graph) */
  row: number;
}

export interface GraphLayout {
  rows: LaidOutCommit[];
  laneCount: number;
  byHash: Map<string, LaidOutCommit>;
}

/** All parents of a commit: the main parent first, then the second parent of a merge commit. */
export function parentHashes(commit: GraphCommit): string[] {
  const parents: string[] = [];
  if (commit.parentHash) parents.push(commit.parentHash);
  if (commit.secondParentHash && !parents.includes(commit.secondParentHash)) parents.push(commit.secondParentHash);
  return parents;
}

/**
 * Orders commits children-before-parents (newest first among independent commits) and assigns lanes the way
 * `git log --graph` does. Row 0 is drawn at the top, so history grows upwards.
 */
export function layoutGraph(commits: GraphCommit[]): GraphLayout {
  const byHash = new Map(commits.map((c) => [c.hash, c]));
  const pendingChildren = new Map<string, number>();
  for (const c of commits) {
    for (const parent of parentHashes(c)) {
      if (byHash.has(parent)) {
        pendingChildren.set(parent, (pendingChildren.get(parent) ?? 0) + 1);
      }
    }
  }
  const newestFirst = (a: GraphCommit, b: GraphCommit) =>
    new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime();

  const ready = commits.filter((c) => !pendingChildren.get(c.hash));
  const order: GraphCommit[] = [];
  const emitted = new Set<string>();
  while (ready.length > 0) {
    ready.sort(newestFirst);
    const c = ready.shift()!;
    order.push(c);
    emitted.add(c.hash);
    for (const parent of parentHashes(c)) {
      if (byHash.has(parent)) {
        const left = (pendingChildren.get(parent) ?? 1) - 1;
        pendingChildren.set(parent, left);
        if (left === 0) ready.push(byHash.get(parent)!);
      }
    }
  }
  for (const c of [...commits].sort(newestFirst)) {
    if (!emitted.has(c.hash)) order.push(c);
  }

  const lanes: (string | null)[] = [];
  const rows: LaidOutCommit[] = [];
  order.forEach((c, row) => {
    let lane = lanes.indexOf(c.hash);
    if (lane === -1) {
      lane = lanes.indexOf(null);
      if (lane === -1) {
        lane = lanes.length;
        lanes.push(null);
      }
    }
    for (let j = 0; j < lanes.length; j++) {
      if (j !== lane && lanes[j] === c.hash) lanes[j] = null;
    }
    const parents = parentHashes(c).filter((parent) => byHash.has(parent));
    lanes[lane] = parents[0] ?? null;
    for (let k = 1; k < parents.length; k++) {
      const parent = parents[k];
      if (lanes.includes(parent)) continue;
      let other = lanes.indexOf(null);
      if (other === -1) {
        other = lanes.length;
        lanes.push(null);
      }
      lanes[other] = parent;
    }
    rows.push({ commit: c, lane, row });
  });

  const laneCount = rows.reduce((m, r) => Math.max(m, r.lane + 1), 1);
  return { rows, laneCount, byHash: new Map(rows.map((r) => [r.commit.hash, r])) };
}

/** Hashes of `head` and all its ancestors. */
export function ancestorsOf(commits: Map<string, GraphCommit>, head: string | null): Set<string> {
  const result = new Set<string>();
  if (!head) return result;
  const pending = [head];
  while (pending.length > 0) {
    const current = pending.pop()!;
    if (result.has(current)) continue;
    result.add(current);
    const commit = commits.get(current);
    if (commit) {
      for (const parent of parentHashes(commit)) {
        if (!result.has(parent)) pending.push(parent);
      }
    }
  }
  return result;
}
