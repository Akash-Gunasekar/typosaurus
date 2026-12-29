import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import type { Board, Photo, Review, Settings, Snapshot } from './types';

interface Schema extends DBSchema {
  kv: { key: 'board' | 'settings'; value: Board | Settings };
  photos: { key: string; value: Photo };
  reviews: { key: string; value: Review };
  snapshots: { key: string; value: Snapshot };
}

export interface AppData {
  board?: Board;
  settings?: Settings;
  reviews: Review[];
  snapshots: Snapshot[];
}

const NAME = 'vision-board';
let connection: Promise<IDBPDatabase<Schema>> | undefined;

function db(): Promise<IDBPDatabase<Schema>> {
  connection ??= openDB<Schema>(NAME, 1, {
    upgrade(database) {
      database.createObjectStore('kv');
      database.createObjectStore('photos', { keyPath: 'id' });
      database.createObjectStore('reviews', { keyPath: 'month' });
      database.createObjectStore('snapshots', { keyPath: 'month' });
    },
  });
  return connection;
}

export async function closeDb(): Promise<void> {
  if (!connection) return;
  (await connection).close();
  connection = undefined;
}

export async function loadData(): Promise<AppData> {
  const tx = (await db()).transaction(['kv', 'reviews', 'snapshots']);
  const [board, settings, reviews, snapshots] = await Promise.all([
    tx.objectStore('kv').get('board'),
    tx.objectStore('kv').get('settings'),
    tx.objectStore('reviews').getAll(),
    tx.objectStore('snapshots').getAll(),
  ]);
  return { board: board as Board | undefined, settings: settings as Settings | undefined, reviews, snapshots };
}

export async function saveBoard(board: Board): Promise<void> {
  await (await db()).put('kv', board, 'board');
}

export async function saveSettings(settings: Settings): Promise<void> {
  await (await db()).put('kv', settings, 'settings');
}

export async function savePhoto(photo: Photo): Promise<void> {
  await (await db()).put('photos', photo);
}

export async function getPhoto(id: string): Promise<Photo | undefined> {
  return (await db()).get('photos', id);
}

export function photoIds({ board, reviews, snapshots }: AppData): Set<string> {
  const ids = new Set<string>();
  for (const b of [board, ...snapshots.map((s) => s.board)]) {
    for (const tile of b?.tiles ?? []) if (tile.photo) ids.add(tile.photo.photoId);
  }
  for (const review of reviews) if (review.proof) ids.add(review.proof.photoId);
  return ids;
}

/** Deletes photos that the board, the reviews and the snapshots no longer use. */
export async function removeUnusedPhotos(): Promise<void> {
  const used = photoIds(await loadData());
  const tx = (await db()).transaction('photos', 'readwrite');
  for (const id of await tx.store.getAllKeys()) if (!used.has(id)) await tx.store.delete(id);
  await tx.done;
}
