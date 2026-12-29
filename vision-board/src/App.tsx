import { useState } from 'react';
import BoardScreen from './components/BoardScreen';
import { defaultBoard } from './model';

export default function App() {
  const [board, setBoard] = useState(defaultBoard);
  const [editing, setEditing] = useState(true);

  return (
    <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-10">
      <div className="mb-6 flex justify-end">
        <button type="button" className="btn" onClick={() => setEditing((e) => !e)}>
          {editing ? 'View mode' : 'Edit mode'}
        </button>
      </div>
      <BoardScreen board={board} editing={editing} onChange={setBoard} />
    </main>
  );
}
