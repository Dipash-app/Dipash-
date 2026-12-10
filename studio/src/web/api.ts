import type {Character, Project} from '../shared/types';

export interface Job { id: string; kind: string; progress: number; message: string; status: 'running' | 'done' | 'failed'; error?: string; result?: unknown }
export interface PublicSettings {
  claude: boolean; claudeFromEnv: boolean;
  youtube: {configured: boolean; connected: boolean; channel: {id: string; title: string; thumbnail?: string} | null};
}

async function call<T>(method: string, url: string, body?: unknown): Promise<T> {
  const res = await fetch(url, {
    method, headers: body instanceof FormData || body === undefined ? undefined : {'content-type': 'application/json'},
    body: body instanceof FormData ? body : body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error((data as {error?: string}).error ?? `Request failed (${res.status})`);
  return data as T;
}

export const api = {
  state: () => call<{settings: PublicSettings; characters: Character[]}>('GET', '/api/state'),
  saveSettings: (s: Record<string, string>) => call<PublicSettings>('PUT', '/api/settings', s),
  projects: () => call<Project[]>('GET', '/api/projects'),
  createProject: (title: string) => call<Project>('POST', '/api/projects', {title}),
  project: (id: string) => call<{project: Project; jobs: Job[]}>('GET', `/api/projects/${id}`),
  saveProject: (id: string, patch: Partial<Project>) => call<Project>('PUT', `/api/projects/${id}`, patch),
  deleteProject: (id: string) => call('DELETE', `/api/projects/${id}`),
  uploadAudio: (id: string, file: File) => { const f = new FormData(); f.append('audio', file); return call<Project>('POST', `/api/projects/${id}/audio`, f); },
  job: (kind: 'robot-voice' | 'analyze' | 'plan' | 'render' | 'thumbnails' | 'upload', id: string, body?: unknown) =>
    call<Job>('POST', `/api/projects/${id}/${kind}`, body ?? {}),
  jobStatus: (jobId: string) => call<Job>('GET', `/api/jobs/${jobId}`),
  saveCharacter: (c: Partial<Character>) => call<Character>('PUT', '/api/characters', c),
  deleteCharacter: (id: string) => call<Character[]>('DELETE', `/api/characters/${id}`),
  disconnectYouTube: () => call<PublicSettings>('POST', '/api/youtube/disconnect'),
};

/** Follow a job until it ends. Asks once a second only while it runs. */
export function followJob(job: Job, onUpdate: (j: Job) => void): Promise<Job> {
  return new Promise((resolve) => {
    onUpdate(job);
    if (job.status !== 'running') return resolve(job);
    const tick = async () => {
      try {
        const j = await api.jobStatus(job.id);
        onUpdate(j);
        if (j.status !== 'running') return resolve(j);
      } catch (e) {
        const failed: Job = {...job, status: 'failed', message: (e as Error).message, error: (e as Error).message};
        onUpdate(failed);
        return resolve(failed);
      }
      setTimeout(tick, 1000);
    };
    setTimeout(tick, 1000);
  });
}
