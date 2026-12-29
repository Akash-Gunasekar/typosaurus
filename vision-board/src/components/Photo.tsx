import { useEffect, useState } from 'react';
import { getPhoto } from '../db';
import type { PhotoRef } from '../types';

export function usePhotoUrl(id: string | undefined): string | undefined {
  const [loaded, setLoaded] = useState<{ id: string; url: string }>();

  useEffect(() => {
    if (!id) return;
    let url: string | undefined;
    let gone = false;
    void getPhoto(id).then((photo) => {
      if (!photo || gone) return;
      url = URL.createObjectURL(photo.blob);
      setLoaded({ id, url });
    });
    return () => {
      gone = true;
      if (url) URL.revokeObjectURL(url);
    };
  }, [id]);

  return loaded && loaded.id === id ? loaded.url : undefined;
}

/** Shows the chosen crop of a photo. `aspect` is width divided by height. */
export default function CroppedPhoto({ photo, aspect }: { photo: PhotoRef; aspect: number }) {
  const url = usePhotoUrl(photo.photoId);
  const { x, y, width, height } = photo.crop;
  return (
    <div className="relative w-full overflow-hidden rounded-2xl bg-white/50" style={{ aspectRatio: aspect }}>
      {url && (
        <img
          src={url}
          alt={photo.alt}
          draggable={false}
          className="absolute max-w-none"
          style={{
            width: `${10000 / width}%`,
            height: `${10000 / height}%`,
            left: `${(-x * 100) / width}%`,
            top: `${(-y * 100) / height}%`,
          }}
        />
      )}
    </div>
  );
}
