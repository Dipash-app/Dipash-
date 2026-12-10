import crypto from 'node:crypto';

/* Long tasks (analysis, rendering, uploading) run as jobs. The page asks for a job's progress only while one is
 * running, and stops asking when it finishes. */

export interface Job {
  id: string;
  kind: string;
  projectId: string;
  progress: number;  // 0..1
  message: string;
  status: 'running' | 'done' | 'failed';
  result?: unknown;
  error?: string;
  startedAt: string;
}

const jobs = new Map<string, Job>();

export function startJob(kind: string, projectId: string, work: (update: (p: number, m: string) => void) => Promise<unknown>): Job {
  const running = [...jobs.values()].find((j) => j.status === 'running' && j.projectId === projectId && j.kind === kind);
  if (running) return running;
  const job: Job = {id: crypto.randomBytes(6).toString('hex'), kind, projectId, progress: 0, message: 'Starting…',
    status: 'running', startedAt: new Date().toISOString()};
  jobs.set(job.id, job);
  const update = (p: number, m: string) => { job.progress = Math.max(job.progress, Math.min(1, p)); job.message = m; };
  work(update).then((result) => {
    job.status = 'done'; job.progress = 1; job.result = result;
    if (job.message === 'Starting…') job.message = 'Done';
  }).catch((e: Error) => {
    job.status = 'failed'; job.error = e.message; job.message = e.message;
    console.error(`[job ${kind}]`, e);
  });
  return job;
}

export function getJob(id: string): Job | undefined { return jobs.get(id); }
export function jobsFor(projectId: string): Job[] {
  return [...jobs.values()].filter((j) => j.projectId === projectId).slice(-10);
}
