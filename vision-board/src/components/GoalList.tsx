import { useState, type CSSProperties } from 'react';
import { move, newId } from '../model';
import type { Goal } from '../types';
import AutoText from './AutoText';

const PETALS = [
  [-18, -16],
  [2, -24],
  [20, -12],
  [16, 14],
  [-16, 12],
];

interface Props {
  goals: Goal[];
  editing: boolean;
  onChange: (change: (goals: Goal[]) => Goal[]) => void;
}

export default function GoalList({ goals, editing, onChange }: Props) {
  const [draft, setDraft] = useState('');
  const [celebrating, setCelebrating] = useState<string>();

  const patch = (id: string, part: Partial<Goal>) =>
    onChange((list) => list.map((g) => (g.id === id ? { ...g, ...part } : g)));

  const toggle = (g: Goal) => {
    setCelebrating(g.done ? undefined : g.id);
    patch(g.id, { done: !g.done });
  };

  const add = () => {
    const text = draft.trim();
    if (!text) return;
    onChange((list) => [...list, { id: newId(), text, done: false }]);
    setDraft('');
  };

  return (
    <div className="space-y-2">
      <ul className="space-y-1.5">
        {goals.map((g, i) => (
          <li key={g.id} className="flex items-start gap-2">
            <span className="relative mt-1 grid size-6 shrink-0 place-items-center">
              <input
                type="checkbox"
                checked={g.done}
                onChange={() => toggle(g)}
                aria-label={`Done: ${g.text}`}
                className={`size-5 cursor-pointer accent-ink ${celebrating === g.id ? 'animate-pop' : ''}`}
              />
              {celebrating === g.id && (
                <span className="petals pointer-events-none absolute inset-0 grid place-items-center" aria-hidden>
                  {PETALS.map(([x, y]) => (
                    <span
                      key={`${x},${y}`}
                      className="animate-petal col-start-1 row-start-1 text-xs"
                      style={{ '--dx': `${x}px`, '--dy': `${y}px` } as CSSProperties}
                    >
                      🌸
                    </span>
                  ))}
                </span>
              )}
            </span>
            <div className="flex min-w-0 flex-1 flex-wrap items-start gap-1">
              {editing ? (
                <>
                  <AutoText
                    value={g.text}
                    aria-label="Goal"
                    className={`min-w-40 flex-1 ${g.done ? 'line-through opacity-60' : ''}`}
                    onChange={(e) => patch(g.id, { text: e.target.value.replace(/\n/g, ' ') })}
                  />
                  <div className="ml-auto flex gap-1">
                    <button
                      type="button"
                      className="icon-btn"
                      disabled={i === 0}
                      aria-label={`Move up: ${g.text}`}
                      onClick={() => onChange((list) => move(list, i, -1))}
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      className="icon-btn"
                      disabled={i === goals.length - 1}
                      aria-label={`Move down: ${g.text}`}
                      onClick={() => onChange((list) => move(list, i, 1))}
                    >
                      ↓
                    </button>
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label={`Delete: ${g.text}`}
                      onClick={() => onChange((list) => list.filter((other) => other.id !== g.id))}
                    >
                      ✕
                    </button>
                  </div>
                </>
              ) : (
                <p className={`py-0.5 break-words ${g.done ? 'line-through opacity-60' : ''}`}>{g.text}</p>
              )}
            </div>
          </li>
        ))}
      </ul>
      {editing && (
        <form
          className="flex gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            add();
          }}
        >
          <input className="field" value={draft} placeholder="Add a goal…" onChange={(e) => setDraft(e.target.value)} />
          <button type="submit" className="btn py-1" disabled={!draft.trim()}>
            Add
          </button>
        </form>
      )}
    </div>
  );
}
