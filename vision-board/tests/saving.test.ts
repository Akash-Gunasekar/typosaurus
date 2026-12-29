import 'fake-indexeddb/auto';
import { IDBFactory } from 'fake-indexeddb';
import { beforeEach, describe, expect, it } from 'vitest';
import * as db from '../src/db';
import { defaultBoard, move, progress } from '../src/model';

beforeEach(async () => {
  await db.closeDb();
  globalThis.indexedDB = new IDBFactory();
});

const photo = (id: string) => ({ id, blob: new Blob([id], { type: 'image/jpeg' }) });
const crop = { x: 0, y: 0, width: 100, height: 100 };

describe('saving', () => {
  it('starts empty', async () => {
    expect(await db.loadData()).toEqual({ board: undefined, settings: undefined, reviews: [], snapshots: [] });
  });

  it('keeps the board, settings and photos after the app is closed', async () => {
    const board = defaultBoard();
    board.wordOfYear = 'Steady';
    board.tiles[0].goals[0].done = true;
    board.tiles[1].photo = { photoId: 'p1', crop, alt: 'A desk' };
    await db.saveBoard(board);
    await db.saveSettings({ privacyOn: true, mode: 'view' });
    await db.savePhoto(photo('p1'));

    await db.closeDb();

    const saved = await db.loadData();
    expect(saved.board).toEqual(board);
    expect(saved.settings).toEqual({ privacyOn: true, mode: 'view' });
    const stored = await db.getPhoto('p1');
    expect(stored?.blob.type).toBe('image/jpeg');
    expect(await stored?.blob.text()).toBe('p1');
  });

  it('removes only photos that nothing uses', async () => {
    const board = defaultBoard();
    board.tiles[0].photo = { photoId: 'used', crop, alt: '' };
    await db.saveBoard(board);
    await db.savePhoto(photo('used'));
    await db.savePhoto(photo('unused'));

    await db.removeUnusedPhotos();

    expect(await db.getPhoto('used')).toBeDefined();
    expect(await db.getPhoto('unused')).toBeUndefined();
  });
});

describe('goals', () => {
  it('counts progress', () => {
    expect(progress([])).toEqual({ done: 0, total: 0, percent: 0 });
    expect(progress([{ id: '1', text: '', done: true }, { id: '2', text: '', done: false }]).percent).toBe(50);
  });

  it('reorders without going past either end', () => {
    expect(move([1, 2, 3], 0, 1)).toEqual([2, 1, 3]);
    expect(move([1, 2, 3], 0, -1)).toEqual([1, 2, 3]);
    expect(move([1, 2, 3], 2, 1)).toEqual([1, 2, 3]);
  });
});
