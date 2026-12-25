/**
 * Recording drafts kept in the browser (IndexedDB): every chunk is saved as it is recorded, so a crash,
 * a closed tab or a failed upload never loses the recording. Drafts stay on this computer until deleted.
 */
export interface RecordingDraft {
  id: string;
  title: string;
  status: 'recording' | 'ready';
  createdAt: number;
  mime: string;
  ext: string;
  durationSeconds: number;
  size: number;
  transcript: string;
  vtt: string;
}

const DB = 'zivara-studio';
const CHUNKS = 'chunks';
const DRAFTS = 'drafts';

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(DRAFTS)) db.createObjectStore(DRAFTS, { keyPath: 'id' });
      if (!db.objectStoreNames.contains(CHUNKS)) db.createObjectStore(CHUNKS, { autoIncrement: true }).createIndex('rec', 'rec');
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function done(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => { tx.oncomplete = () => resolve(); tx.onerror = () => reject(tx.error); tx.onabort = () => reject(tx.error); });
}

export class RecordingStore {
  private db = open();

  async begin(draft: RecordingDraft): Promise<void> {
    const db = await this.db;
    const tx = db.transaction(DRAFTS, 'readwrite');
    tx.objectStore(DRAFTS).put(draft);
    await done(tx);
  }

  async addChunk(rec: string, blob: Blob): Promise<void> {
    const db = await this.db;
    const tx = db.transaction(CHUNKS, 'readwrite');
    tx.objectStore(CHUNKS).add({ rec, blob, at: Date.now() });
    await done(tx);
  }

  async update(id: string, patch: Partial<RecordingDraft>): Promise<void> {
    const db = await this.db;
    const tx = db.transaction(DRAFTS, 'readwrite');
    const store = tx.objectStore(DRAFTS);
    const req = store.get(id);
    req.onsuccess = () => { if (req.result) store.put({ ...req.result, ...patch }); };
    await done(tx);
  }

  async list(): Promise<RecordingDraft[]> {
    const db = await this.db;
    const tx = db.transaction(DRAFTS, 'readonly');
    const req = tx.objectStore(DRAFTS).getAll();
    await done(tx);
    return (req.result as RecordingDraft[]).sort((a, b) => b.createdAt - a.createdAt);
  }

  async blob(id: string, mime: string): Promise<Blob> {
    const db = await this.db;
    const tx = db.transaction(CHUNKS, 'readonly');
    const req = tx.objectStore(CHUNKS).index('rec').getAll(IDBKeyRange.only(id));
    await done(tx);
    return new Blob((req.result as { blob: Blob }[]).map(c => c.blob), { type: mime.split(';')[0] });
  }

  async remove(id: string): Promise<void> {
    const db = await this.db;
    const tx = db.transaction([DRAFTS, CHUNKS], 'readwrite');
    tx.objectStore(DRAFTS).delete(id);
    const idx = tx.objectStore(CHUNKS).index('rec');
    const cur = idx.openKeyCursor(IDBKeyRange.only(id));
    cur.onsuccess = () => { const c = cur.result; if (c) { tx.objectStore(CHUNKS).delete(c.primaryKey); c.continue(); } };
    await done(tx);
  }

  /** Browser storage estimate (to warn before the disk fills up). */
  async usage(): Promise<{ usedMb: number; quotaMb: number } | null> {
    if (!navigator.storage?.estimate) return null;
    const e = await navigator.storage.estimate();
    return { usedMb: Math.round((e.usage ?? 0) / 1048576), quotaMb: Math.round((e.quota ?? 0) / 1048576) };
  }
}
