import { useEffect, useState } from 'react';
import { prepareImage } from '../images';
import type { PhotoRef } from '../types';
import CropDialog from './CropDialog';
import CroppedPhoto, { usePhotoUrl } from './Photo';

interface Props {
  photo?: PhotoRef;
  aspect: number;
  editing: boolean;
  /** Used in button names, e.g. "Career photo". */
  label: string;
  addPhoto: (blob: Blob) => Promise<string>;
  onChange: (change: (photo: PhotoRef | undefined) => PhotoRef | undefined) => void;
}

/** One photo: click or drop to add, then crop, replace, remove and describe it. */
export default function PhotoSlot({ photo, aspect, editing, label, addPhoto, onChange }: Props) {
  const [chosen, setChosen] = useState<{ blob: Blob; url: string }>();
  const [adjusting, setAdjusting] = useState(false);
  const [over, setOver] = useState(false);
  const [message, setMessage] = useState('');
  const savedUrl = usePhotoUrl(photo?.photoId);

  useEffect(() => () => void (chosen && URL.revokeObjectURL(chosen.url)), [chosen]);

  const choose = async (file: File | undefined) => {
    if (!file) return;
    setMessage('');
    try {
      const blob = await prepareImage(file);
      setChosen({ blob, url: URL.createObjectURL(blob) });
    } catch (e) {
      setMessage((e as Error).message);
    }
  };

  if (!editing) return photo ? <CroppedPhoto photo={photo} aspect={aspect} /> : null;

  const picker = (
    <input
      type="file"
      accept="image/*"
      className="sr-only"
      aria-label={`${photo ? 'Replace' : 'Add'} ${label}`}
      onChange={(e) => {
        void choose(e.target.files?.[0]);
        e.target.value = '';
      }}
    />
  );

  return (
    <div
      className={`rounded-2xl ${over ? 'ring-4 ring-ink/40' : ''}`}
      onDragOver={(e) => {
        e.preventDefault();
        setOver(true);
      }}
      onDragLeave={() => setOver(false)}
      onDrop={(e) => {
        e.preventDefault();
        setOver(false);
        void choose(e.dataTransfer.files[0]);
      }}
    >
      {photo ? (
        <div className="space-y-2">
          <CroppedPhoto photo={photo} aspect={aspect} />
          <div className="flex flex-wrap gap-2 text-sm">
            <label className="btn cursor-pointer py-1 font-normal focus-within:outline-2">
              Replace
              {picker}
            </label>
            <button type="button" className="btn py-1 font-normal" disabled={!savedUrl} onClick={() => setAdjusting(true)}>
              Crop
            </button>
            <button type="button" className="btn py-1 font-normal" onClick={() => onChange(() => undefined)}>
              Remove photo
            </button>
          </div>
          <input
            className="field text-sm"
            value={photo.alt}
            aria-label={`Alt text for ${label}`}
            placeholder="Describe this photo (alt text)"
            onChange={(e) => onChange((p) => p && { ...p, alt: e.target.value })}
          />
        </div>
      ) : (
        <label className="flex min-h-28 cursor-pointer items-center justify-center rounded-2xl border-2 border-dashed border-ink/30 bg-white/30 p-4 text-center transition hover:bg-white/60 focus-within:outline-2">
          📷 Click or drop a photo
          {picker}
        </label>
      )}
      {message && (
        <p role="alert" className="mt-2 text-sm">
          {message}
        </p>
      )}

      {chosen && (
        <CropDialog
          url={chosen.url}
          aspect={aspect}
          onCancel={() => setChosen(undefined)}
          onDone={(crop) => {
            const { blob } = chosen;
            setChosen(undefined);
            addPhoto(blob)
              .then((photoId) => onChange((p) => ({ photoId, crop, alt: p?.alt ?? '' })))
              .catch(() => setMessage('The photo could not be saved. Your browser may be out of space.'));
          }}
        />
      )}
      {adjusting && photo && savedUrl && (
        <CropDialog
          url={savedUrl}
          aspect={aspect}
          initial={photo.crop}
          onCancel={() => setAdjusting(false)}
          onDone={(crop) => {
            setAdjusting(false);
            onChange((p) => p && { ...p, crop });
          }}
        />
      )}
    </div>
  );
}
