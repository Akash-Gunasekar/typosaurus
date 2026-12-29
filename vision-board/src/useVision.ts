import { useCallback, useEffect, useRef, useState } from 'react';
import * as db from './db';
import { defaultBoard, newId } from './model';
import type { Board, Review, Settings, Snapshot } from './types';

export interface Data {
  board: Board;
  settings: Settings;
  reviews: Review[];
  snapshots: Snapshot[];
}

const DEFAULT_SETTINGS: Settings = { privacyOn: false, mode: 'edit' };

/** All app data, loaded from the browser and saved again after every change. */
export function useVision() {
  const [data, setData] = useState<Data>();
  const [error, setError] = useState<string>();
  const latest = useRef<Data>(undefined);
  const queue = useRef<Promise<unknown>>(Promise.resolve());
  const channel = useRef<BroadcastChannel>(undefined);

  const show = useCallback((next: Data) => {
    latest.current = next;
    setData(next);
  }, []);

  const load = useCallback(async () => {
    const saved = await db.loadData();
    show({
      board: saved.board ?? defaultBoard(),
      settings: saved.settings ?? DEFAULT_SETTINGS,
      reviews: saved.reviews,
      snapshots: saved.snapshots,
    });
    // Save the starting board at once, so its ids stay the same after a refresh.
    if (!saved.board) await db.saveBoard(latest.current!.board);
  }, [show]);

  const fail = useCallback((what: string) => (e: unknown) => {
    console.error(e);
    setError(`${what} ${e instanceof Error ? e.message : ''}`);
  }, []);

  useEffect(() => {
    // Reload when another tab saves, so an old tab cannot overwrite new work.
    channel.current = new BroadcastChannel('vision-board');
    channel.current.onmessage = () => void load().catch(fail('Could not reload your board.'));
    void db
      .removeUnusedPhotos()
      .then(load)
      .catch(fail('Could not open your saved board.'));
    void navigator.storage?.persist?.();
    return () => channel.current?.close();
  }, [load, fail]);

  /** Runs writes one after another, in the order they were made. */
  const write = useCallback(
    (job: () => Promise<unknown>) => {
      queue.current = queue.current
        .then(job)
        .then(() => {
          setError(undefined);
          channel.current?.postMessage('saved');
        })
        .catch(fail('Your last change was not saved.'));
      return queue.current;
    },
    [fail],
  );

  const updateBoard = useCallback(
    (change: (board: Board) => Board) => {
      const current = latest.current!;
      const board = change(current.board);
      show({ ...current, board });
      void write(() => db.saveBoard(board));
    },
    [show, write],
  );

  const updateSettings = useCallback(
    (part: Partial<Settings>) => {
      const current = latest.current!;
      const settings = { ...current.settings, ...part };
      show({ ...current, settings });
      void write(() => db.saveSettings(settings));
    },
    [show, write],
  );

  const addPhoto = useCallback(async (blob: Blob) => {
    const id = newId();
    await db.savePhoto({ id, blob });
    return id;
  }, []);

  return { data, error, updateBoard, updateSettings, addPhoto };
}
