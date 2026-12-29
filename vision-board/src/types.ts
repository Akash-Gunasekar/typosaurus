export const COLOURS = ['lavender', 'mint', 'peach', 'butter', 'blush'] as const;
export type Colour = (typeof COLOURS)[number];

/** "2027-01" to "2027-12" */
export type Month = `2027-${string}`;

export interface Goal {
  id: string;
  text: string;
  done: boolean;
}

/** Crop rectangle in percent of the original photo. */
export interface Crop {
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface PhotoRef {
  photoId: string;
  crop: Crop;
  alt: string;
}

/** Stored photos are never changed, only added, so old snapshots stay correct. */
export interface Photo {
  id: string;
  blob: Blob;
}

export interface Tile {
  id: string;
  title: string;
  colour: Colour;
  wide: boolean;
  hidden: boolean;
  private: boolean;
  photo?: PhotoRef;
  goals: Goal[];
  ifThen: { if: string; then: string };
}

export interface Board {
  wordOfYear: string;
  sayNoTo: string;
  becoming: string;
  tiles: Tile[];
}

export type Rating = 1 | 2 | 3 | 4 | 5;
export type Choice = 'keep' | 'change' | 'drop';

export interface Decision {
  goalId: string;
  choice: Choice;
  newText?: string;
}

export interface Review {
  month: Month;
  win: string;
  lesson: string;
  nextStep: string;
  rating?: Rating;
  decisions: Decision[];
  proof?: PhotoRef;
  /** Not set while the review is still a draft. */
  savedAt?: string;
}

export interface Snapshot {
  month: Month;
  takenAt: string;
  board: Board;
}

export interface Settings {
  privacyOn: boolean;
  mode: 'edit' | 'view';
}
