import { useEffect } from 'react';
import BoardScreen from './components/BoardScreen';
import { useVision } from './useVision';

export default function App() {
  const { data, error, updateBoard, updateSettings, addPhoto } = useVision();

  // A file dropped beside a photo box would otherwise replace the whole page.
  useEffect(() => {
    const stop = (e: DragEvent) => e.preventDefault();
    window.addEventListener('dragover', stop);
    window.addEventListener('drop', stop);
    return () => {
      window.removeEventListener('dragover', stop);
      window.removeEventListener('drop', stop);
    };
  }, []);

  const alert = error && (
    <p role="alert" className="mb-4 rounded-2xl bg-blush px-4 py-3 font-semibold">
      {error}
    </p>
  );

  if (!data) return <main className="p-10 text-center">{alert || 'Opening your board…'}</main>;

  const editing = data.settings.mode === 'edit';

  return (
    <main className="mx-auto max-w-5xl px-4 py-6 sm:px-8 sm:py-10">
      {alert}
      <div className="mb-6 flex justify-end">
        <button type="button" className="btn" onClick={() => updateSettings({ mode: editing ? 'view' : 'edit' })}>
          {editing ? 'View mode' : 'Edit mode'}
        </button>
      </div>
      <BoardScreen board={data.board} editing={editing} onChange={updateBoard} addPhoto={addPhoto} />
    </main>
  );
}
