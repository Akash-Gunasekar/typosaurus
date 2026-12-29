import { newTile, updateTile } from '../model';
import { COLOURS, type Board } from '../types';
import AutoText from './AutoText';
import PhotoSlot from './PhotoSlot';
import TileCard from './TileCard';

interface Props {
  board: Board;
  editing: boolean;
  onChange: (change: (board: Board) => Board) => void;
  addPhoto: (blob: Blob) => Promise<string>;
}

export default function BoardScreen({ board, editing, onChange, addPhoto }: Props) {
  const visible = board.tiles.filter((t) => !t.hidden);
  const hidden = board.tiles.filter((t) => t.hidden);

  const strip = (label: string, key: 'sayNoTo' | 'becoming') => (
    <label className="block min-w-0">
      <span className="mb-1 block font-semibold">{label}</span>
      {editing ? (
        <AutoText
          className="bg-white/15! text-white placeholder:text-white/50"
          value={board[key]}
          placeholder="___"
          onChange={(e) => onChange((b) => ({ ...b, [key]: e.target.value }))}
        />
      ) : (
        <span className="block break-words">{board[key] || '___'}</span>
      )}
    </label>
  );

  return (
    <div className="@container space-y-5">
      <div className="text-center">
        <h1 className="text-3xl font-semibold sm:text-5xl">2027, softly but surely</h1>
        <div className="mx-auto mt-3 flex max-w-sm items-center justify-center gap-2 text-lg">
          <span className="shrink-0">Word of the year:</span>
          {editing ? (
            <input
              className="field bg-white! text-center font-semibold"
              value={board.wordOfYear}
              placeholder="your word"
              aria-label="Word of the year"
              onChange={(e) => onChange((b) => ({ ...b, wordOfYear: e.target.value }))}
            />
          ) : (
            <strong className="font-semibold break-all">{board.wordOfYear || '___'}</strong>
          )}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-5 @2xl:grid-cols-2">
        {visible.map((tile) => (
          <TileCard
            key={tile.id}
            tile={tile}
            editing={editing}
            onChange={(change) => onChange((b) => updateTile(b, tile.id, change))}
            photo={
              <PhotoSlot
                photo={tile.photo}
                aspect={tile.wide ? 5 / 2 : 4 / 3}
                editing={editing}
                label={`${tile.title} photo`}
                addPhoto={addPhoto}
                onChange={(change) => onChange((b) => updateTile(b, tile.id, (t) => ({ ...t, photo: change(t.photo) })))}
              />
            }
            onDelete={() => {
              if (window.confirm(`Delete the "${tile.title}" tile and its goals?`)) {
                onChange((b) => ({ ...b, tiles: b.tiles.filter((t) => t.id !== tile.id) }));
              }
            }}
          />
        ))}
      </div>

      {editing && (
        <div className="flex flex-wrap items-center justify-center gap-2">
          <button
            type="button"
            className="btn"
            onClick={() =>
              onChange((b) => ({
                ...b,
                tiles: [...b.tiles, newTile('New tile', COLOURS[b.tiles.length % COLOURS.length])],
              }))
            }
          >
            + Add tile
          </button>
          {hidden.map((tile) => (
            <button
              key={tile.id}
              type="button"
              className="btn font-normal"
              onClick={() => onChange((b) => updateTile(b, tile.id, (t) => ({ ...t, hidden: false })))}
            >
              Show “{tile.title}”
            </button>
          ))}
        </div>
      )}

      <div className="grid gap-4 rounded-[26px] bg-ink p-6 text-white shadow-soft @2xl:grid-cols-2">
        {strip('This year I say no to:', 'sayNoTo')}
        {strip('The person I am becoming:', 'becoming')}
      </div>
    </div>
  );
}
