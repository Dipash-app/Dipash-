import React, {useCallback, useState} from 'react';
import {followJob, type Job} from './api';

export function Chips<T extends string>({options, value, onChange, labels}: {
  options: readonly T[]; value: T; onChange: (v: T) => void; labels?: Partial<Record<T, string>>;
}) {
  return (
    <div className="chips">
      {options.map((o) => (
        <button key={o} type="button" className={`chip ${o === value ? 'on' : ''}`} onClick={() => onChange(o)}>
          {labels?.[o] ?? o}
        </button>
      ))}
    </div>
  );
}

export function Select<T extends string>({options, value, onChange, labels}: {
  options: readonly T[]; value: T; onChange: (v: T) => void; labels?: Partial<Record<T, string>>;
}) {
  return (
    <select value={value} onChange={(e) => onChange(e.target.value as T)}>
      {options.map((o) => <option key={o} value={o}>{labels?.[o] ?? o}</option>)}
    </select>
  );
}

export const Field: React.FC<{label: string; children: React.ReactNode; hint?: string}> = ({label, children, hint}) => (
  <label className="field">{label}{children}{hint && <span className="small muted" style={{fontWeight: 400}}>{hint}</span>}</label>
);

/** Run a server job and show its progress. */
export function useJob(onDone?: (j: Job) => void) {
  const [job, setJob] = useState<Job | null>(null);
  const run = useCallback(async (start: () => Promise<Job>) => {
    try {
      const first = await start();
      const end = await followJob(first, setJob);
      onDone?.(end);
      return end;
    } catch (e) {
      const j: Job = {id: '', kind: '', progress: 0, status: 'failed', message: (e as Error).message};
      setJob(j);
      return j;
    }
  }, [onDone]);
  return {job, run, running: job?.status === 'running', clear: () => setJob(null)};
}

export const JobBar: React.FC<{job: Job | null}> = ({job}) => {
  if (!job) return null;
  return (
    <div className="stack" style={{gap: 6}}>
      {job.status === 'running' && <div className="progress"><div style={{width: `${Math.round(job.progress * 100)}%`}} /></div>}
      <div className={`note ${job.status === 'failed' ? 'err' : ''}`}>{job.message}</div>
    </div>
  );
};

export const fmt = (t: number) => {
  const m = Math.floor(t / 60), s = t - m * 60;
  return `${m}:${s.toFixed(1).padStart(4, '0')}`;
};
