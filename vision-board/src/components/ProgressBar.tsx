import { progress } from '../model';
import type { Goal } from '../types';

export default function ProgressBar({ goals, label }: { goals: Goal[]; label: string }) {
  const { done, total, percent } = progress(goals);
  return (
    <div>
      <div
        className="h-3 overflow-hidden rounded-full bg-white/70"
        role="progressbar"
        aria-label={`${label} progress`}
        aria-valuenow={percent}
        aria-valuemin={0}
        aria-valuemax={100}
      >
        <div className="h-full rounded-full bg-ink/70 transition-all duration-500" style={{ width: `${percent}%` }} />
      </div>
      <p className="mt-1 text-sm opacity-70">
        {done} of {total} done
      </p>
    </div>
  );
}
