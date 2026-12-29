import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import Cropper from 'react-easy-crop';
import type { Crop } from '../types';

interface Props {
  url: string;
  aspect: number;
  initial?: Crop;
  onDone: (crop: Crop) => void;
  onCancel: () => void;
}

export default function CropDialog({ url, aspect, initial, onDone, onCancel }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const [area, setArea] = useState<Crop>();

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal();
  }, []);

  return createPortal(
    <dialog
      ref={ref}
      aria-label="Crop photo"
      onCancel={(e) => {
        e.preventDefault();
        onCancel();
      }}
      className="m-auto w-[min(92vw,34rem)] rounded-[26px] bg-page p-5 text-ink shadow-soft backdrop:bg-ink/60"
    >
      <div className="relative h-[50vh] overflow-hidden rounded-2xl bg-ink">
        <Cropper
          image={url}
          crop={position}
          zoom={zoom}
          aspect={aspect}
          maxZoom={5}
          initialCroppedAreaPercentages={initial}
          onCropChange={setPosition}
          onZoomChange={setZoom}
          onCropComplete={setArea}
        />
      </div>
      <label className="mt-3 flex items-center gap-3">
        Zoom
        <input
          type="range"
          className="flex-1 accent-ink"
          min={1}
          max={5}
          step={0.05}
          value={zoom}
          onChange={(e) => setZoom(Number(e.target.value))}
        />
      </label>
      <div className="mt-4 flex justify-end gap-2">
        <button type="button" className="btn" onClick={onCancel}>
          Cancel
        </button>
        <button type="button" className="btn bg-ink! text-white" disabled={!area} onClick={() => area && onDone(area)}>
          Use photo
        </button>
      </div>
    </dialog>,
    document.body,
  );
}
