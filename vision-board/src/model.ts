import type { Board, Colour, Goal, Tile } from './types';

export const newId = (): string =>
  globalThis.crypto?.randomUUID?.() ?? `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;

const goal = (text: string): Goal => ({ id: newId(), text, done: false });

export function newTile(title: string, colour: Colour, goals: string[] = [], extra: Partial<Tile> = {}): Tile {
  return {
    id: newId(),
    title,
    colour,
    wide: false,
    hidden: false,
    private: false,
    goals: goals.map(goal),
    ifThen: { if: '', then: '' },
    ...extra,
  };
}

export function defaultBoard(): Board {
  return {
    wordOfYear: '',
    sayNoTo: '',
    becoming: '',
    tiles: [
      newTile(
        'Career',
        'lavender',
        ['AI engineer role that fits me', '3 agent projects I can demo', '1 useful post every 2 weeks'],
        { wide: true, private: true },
      ),
      newTile('Level up', 'mint', ['Agents', 'Evals', 'Automation QA']),
      newTile('Body & mind', 'peach', ['Walk', 'Sleep', 'Screen-free hour']),
      newTile('Money', 'butter', ['Safety cushion of ₹[amount]'], { private: true }),
      newTile('Joy', 'blush', ['One adventure every season']),
    ],
  };
}

export function progress(goals: Goal[]): { done: number; total: number; percent: number } {
  const done = goals.filter((g) => g.done).length;
  const total = goals.length;
  return { done, total, percent: total ? Math.round((done / total) * 100) : 0 };
}

/** Returns a copy of the list with the item moved by `step` places, if it can. */
export function move<T>(list: T[], index: number, step: -1 | 1): T[] {
  const to = index + step;
  if (index < 0 || to < 0 || to >= list.length) return list;
  const copy = [...list];
  [copy[index], copy[to]] = [copy[to], copy[index]];
  return copy;
}

export function updateTile(board: Board, id: string, change: (tile: Tile) => Tile): Board {
  return { ...board, tiles: board.tiles.map((t) => (t.id === id ? change(t) : t)) };
}
