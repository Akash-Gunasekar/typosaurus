import type { ReactNode } from 'react';
import { COLOURS, type Tile } from '../types';
import { BG } from './colours';
import GoalList from './GoalList';
import ProgressBar from './ProgressBar';

interface Props {
  tile: Tile;
  editing: boolean;
  onChange: (change: (tile: Tile) => Tile) => void;
  onDelete: () => void;
  photo?: ReactNode;
}

export default function TileCard({ tile, editing, onChange, onDelete, photo }: Props) {
  return (
    <section
      aria-label={tile.title || 'Untitled tile'}
      className={`${BG[tile.colour]} ${tile.wide ? '@2xl:col-span-2' : ''} flex min-w-0 flex-col gap-4 rounded-[26px] p-6 shadow-soft transition duration-200 hover:-translate-y-0.5 hover:shadow-lg`}
    >
      <header className="flex items-center gap-2">
        {editing ? (
          <input
            className="field text-xl font-semibold"
            value={tile.title}
            aria-label="Tile name"
            onChange={(e) => onChange((t) => ({ ...t, title: e.target.value }))}
          />
        ) : (
          <h2 className="text-2xl font-semibold break-words">{tile.title}</h2>
        )}
      </header>

      <div className="flex flex-col gap-4">
        {photo}
        <GoalList
          goals={tile.goals}
          editing={editing}
          onChange={(change) => onChange((t) => ({ ...t, goals: change(t.goals) }))}
        />
        <ProgressBar goals={tile.goals} label={tile.title} />
        {editing ? (
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <span>If</span>
            <input
              className="field min-w-32 flex-1"
              value={tile.ifThen.if}
              placeholder="a bad day happens"
              aria-label="If"
              onChange={(e) => onChange((t) => ({ ...t, ifThen: { ...t.ifThen, if: e.target.value } }))}
            />
            <span>happens, I will</span>
            <input
              className="field min-w-32 flex-1"
              value={tile.ifThen.then}
              placeholder="do one tiny thing"
              aria-label="I will"
              onChange={(e) => onChange((t) => ({ ...t, ifThen: { ...t.ifThen, then: e.target.value } }))}
            />
          </div>
        ) : (
          (tile.ifThen.if || tile.ifThen.then) && (
            <p className="rounded-2xl bg-white/50 px-4 py-2 text-sm break-words">
              If {tile.ifThen.if || '___'} happens, I will {tile.ifThen.then || '___'}.
            </p>
          )
        )}
      </div>

      {editing && (
        <footer className="mt-auto flex flex-wrap items-center gap-2 border-t border-ink/10 pt-3 text-sm">
          <div className="flex gap-1" role="group" aria-label="Tile colour">
            {COLOURS.map((c) => (
              <button
                key={c}
                type="button"
                aria-label={c}
                aria-pressed={tile.colour === c}
                onClick={() => onChange((t) => ({ ...t, colour: c }))}
                className={`${BG[c]} size-7 rounded-full border-2 ${tile.colour === c ? 'border-ink' : 'border-white'}`}
              />
            ))}
          </div>
          <span className="flex-1" />
          <label className="flex items-center gap-1">
            <input
              type="checkbox"
              className="accent-ink"
              checked={tile.private}
              onChange={() => onChange((t) => ({ ...t, private: !t.private }))}
            />
            Private
          </label>
          <button type="button" className="underline" onClick={() => onChange((t) => ({ ...t, hidden: true }))}>
            Hide
          </button>
          <button type="button" className="underline" onClick={onDelete}>
            Delete
          </button>
        </footer>
      )}
    </section>
  );
}
