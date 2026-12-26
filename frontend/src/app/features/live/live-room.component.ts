import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { API } from '../../core/api.service';
import { ToastService } from '../../core/toast.service';
import { LiveApi, LiveSession } from '../../data/live.api';
import { IconComponent } from '../../shared/icon.component';
import { BoardOp, WhiteboardComponent } from '../studio/whiteboard.component';

interface Me { id: string; userId: number; name: string; role: 'HOST' | 'COHOST' | 'STUDENT'; mic: boolean; camera: boolean; board: boolean; tools: string[]; }
interface Person extends Me { hand: boolean; joinedAt: number; }
interface Chat { id: number; from: string; name: string; host: boolean; text: string; at: number; }
interface Question { id: number; from: string; name: string; text: string; answered: boolean; votes: number; at: number; }
interface Peer { pc: RTCPeerConnection; makingOffer: boolean; ignoreOffer: boolean; stream: MediaStream | null; }

const STUDENT_TOOLS = [
  { id: 'pen', label: 'Pen' }, { id: 'highlighter', label: 'Highlighter' }, { id: 'eraser', label: 'Eraser' }, { id: 'shape', label: 'Shapes' },
  { id: 'text', label: 'Text' }, { id: 'sticky', label: 'Sticky notes' }, { id: 'stamp', label: 'Stamps' }, { id: 'select', label: 'Move' },
  { id: 'remover', label: 'Remove objects' }, { id: 'laser', label: 'Laser pointer' }, { id: 'image', label: 'Pictures' },
];
const ICE: RTCConfiguration = { iceServers: [{ urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] }] };

/**
 * The live classroom: shared whiteboard, who is here, raised hands, chat, Q&A, and audio/video between the teacher and
 * the learners the teacher lets speak (WebRTC, peer to peer). The teacher can hand the board (or some tools) to a learner.
 */
@Component({
  selector: 'app-live-room',
  imports: [FormsModule, DatePipe, IconComponent, WhiteboardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="room">
      <header class="top">
        <div class="ttl">
          <span class="live" [class.off]="!connected()">{{ connected() ? 'LIVE' : 'Connecting…' }}</span>
          <strong>{{ session().title }}</strong>
          <span class="small muted">{{ elapsed() }} · {{ people().length }} here</span>
        </div>
        <div class="ctrls">
          @if (me()?.mic) {
            <button class="cbtn" [class.on]="micOn()" type="button" (click)="toggleMic()" [title]="micOn() ? 'Mute' : 'Unmute'"><app-icon [name]="micOn() ? 'mic' : 'mic-off'" [size]="18" /></button>
          }
          @if (me()?.camera) {
            <button class="cbtn" [class.on]="camOn()" type="button" (click)="toggleCam()" title="Camera"><app-icon [name]="camOn() ? 'video' : 'video-off'" [size]="18" /></button>
          }
          @if (isHost()) {
            <button class="cbtn" [class.on]="screenOn()" type="button" (click)="toggleScreen()" title="Share your screen"><app-icon name="monitor-up" [size]="18" /></button>
          } @else {
            <button class="cbtn hand" [class.on]="handUp()" type="button" (click)="toggleHand()" [title]="handUp() ? 'Lower hand' : 'Raise hand'">✋</button>
          }
          @if (isHost()) {
            <button class="btn btn-ghost btn-sm" type="button" (click)="send({ t: 'mute-all' })">Mute all</button>
            <button class="btn btn-ghost btn-sm" type="button" (click)="send({ t: 'lower-all' })">Lower hands</button>
            <button class="btn btn-danger btn-sm" type="button" (click)="endClass()">End class</button>
          } @else {
            <button class="btn btn-ghost btn-sm" type="button" (click)="leave()">Leave</button>
          }
        </div>
      </header>

      <div class="body">
        <section class="main">
          @if (media().length) {
            <div class="tiles">
              @for (m of media(); track m.id) {
                <div class="tile" [class.me]="m.id === me()?.id">
                  <video [srcObject]="m.stream" autoplay playsinline [muted]="m.id === me()?.id"></video>
                  <span>{{ m.name }}</span>
                </div>
              }
            </div>
          }
          <div class="boardwrap">
            <app-whiteboard #board [readOnly]="!canDraw()" [allowedTools]="boardTools()" [hidePages]="!isHost()"
                            (op)="onLocalOp($event)" (pointer)="send({ t: 'laser', x: $event.x, y: $event.y })" />
            @if (canDraw() && !isHost()) { <div class="ribbon">You can write on the board</div> }
          </div>
        </section>

        <aside class="side">
          <div class="tabs">
            <button class="tab" [class.active]="tab() === 'people'" (click)="tab.set('people')">People <span class="n">{{ people().length }}</span>@if (hands() && isHost()) { <span class="dotn">{{ hands() }}</span> }</button>
            <button class="tab" [class.active]="tab() === 'chat'" (click)="tab.set('chat'); unreadChat.set(0)">Chat @if (unreadChat()) { <span class="dotn">{{ unreadChat() }}</span> }</button>
            <button class="tab" [class.active]="tab() === 'qa'" (click)="tab.set('qa')">Q&amp;A <span class="n">{{ openQuestions() }}</span></button>
          </div>
          @switch (tab()) {
            @case ('people') {
              <ul class="people">
                @for (p of people(); track p.id) {
                  <li>
                    <span class="av">{{ p.name.charAt(0) }}</span>
                    <div class="who"><strong>{{ p.name }}{{ p.id === me()?.id ? ' (you)' : '' }}</strong>
                      <span class="small muted">{{ p.role === 'STUDENT' ? 'Learner' : 'Teacher' }} · joined {{ p.joinedAt | date: 'HH:mm' }}</span></div>
                    @if (p.hand) { <span class="handicon" title="Hand raised">✋</span> }
                    @if (p.mic) { <app-icon name="mic" [size]="14" class="ok" /> }
                    @if (p.board && p.role === 'STUDENT') { <app-icon name="pen-line" [size]="14" class="ok" /> }
                    @if (isHost() && p.role === 'STUDENT') {
                      <div class="acts">
                        <button class="mini" type="button" (click)="perm(p, { mic: !p.mic })" [title]="p.mic ? 'Take the mic away' : 'Let them speak'"><app-icon [name]="p.mic ? 'mic-off' : 'mic'" [size]="14" /></button>
                        <button class="mini" type="button" (click)="perm(p, { camera: !p.camera })" [title]="p.camera ? 'Turn camera off' : 'Allow camera'"><app-icon [name]="p.camera ? 'video-off' : 'video'" [size]="14" /></button>
                        <button class="mini" type="button" (click)="boardFor.set(boardFor() === p.id ? null : p.id)" title="Whiteboard access"><app-icon name="pen-line" [size]="14" /></button>
                        <button class="mini" type="button" (click)="kick(p)" title="Remove from class"><app-icon name="user-x" [size]="14" /></button>
                      </div>
                      @if (boardFor() === p.id) {
                        <div class="toolpick">
                          <strong class="small">Whiteboard for {{ p.name }}</strong>
                          @for (t of studentTools; track t.id) {
                            <label class="small"><input type="checkbox" [checked]="pickTools().includes(t.id)" (change)="togglePick(t.id)" /> {{ t.label }}</label>
                          }
                          <div class="row" style="gap:6px">
                            <button class="btn btn-primary btn-sm" type="button" (click)="giveBoard(p)">{{ p.board ? 'Update' : 'Give board' }}</button>
                            @if (p.board) { <button class="btn btn-ghost btn-sm" type="button" (click)="perm(p, { board: false }); boardFor.set(null)">Take back</button> }
                          </div>
                        </div>
                      }
                    }
                  </li>
                }
              </ul>
              @if (isHost()) { <button class="btn btn-ghost btn-sm" type="button" (click)="toggleChat()">{{ chatOpen() ? 'Turn chat off for learners' : 'Turn chat on' }}</button> }
            }
            @case ('chat') {
              <div class="feed" #feed>
                @for (c of chat(); track c.id) {
                  <div class="msg" [class.mine]="c.from === me()?.id"><strong [class.host]="c.host">{{ c.name }}</strong> <span class="small faint">{{ c.at | date: 'HH:mm' }}</span><p>{{ c.text }}</p></div>
                } @empty { <p class="faint small">No messages yet.</p> }
              </div>
              @if (chatOpen() || isHost()) {
                <form class="say" (ngSubmit)="sendChat()"><input class="input" [(ngModel)]="chatText" name="c" maxlength="1000" placeholder="Message everyone…" autocomplete="off" />
                  <button class="btn btn-primary btn-sm" type="submit" [disabled]="!chatText.trim()"><app-icon name="send" [size]="14" /></button></form>
              } @else { <p class="faint small">The teacher has turned chat off.</p> }
            }
            @case ('qa') {
              <div class="feed">
                @for (q of sortedQuestions(); track q.id) {
                  <div class="q" [class.done]="q.answered">
                    <p>{{ q.text }}</p>
                    <div class="row small" style="gap:8px">
                      <span class="muted">{{ q.name }}</span><span class="spacer"></span>
                      <button class="mini" type="button" (click)="send({ t: 'upvote', id: q.id })">▲ {{ q.votes }}</button>
                      @if (isHost()) { <button class="mini" type="button" (click)="send({ t: 'answered', id: q.id })">{{ q.answered ? 'Reopen' : 'Answered' }}</button> }
                      @else if (q.answered) { <span class="badge success">Answered</span> }
                    </div>
                  </div>
                } @empty { <p class="faint small">No questions yet.</p> }
              </div>
              <form class="say" (ngSubmit)="ask()"><input class="input" [(ngModel)]="question" name="q" maxlength="1000" placeholder="Ask the teacher a question…" autocomplete="off" />
                <button class="btn btn-primary btn-sm" type="submit" [disabled]="!question.trim()">Ask</button></form>
            }
          }
        </aside>
      </div>
    </div>
    @for (a of audioOnly(); track a.id) { <audio [srcObject]="a.stream" autoplay></audio> }
  `,
  styles: [`
    .room { display: flex; flex-direction: column; gap: 10px; height: calc(100vh - var(--topbar-h, 64px) - 40px); min-height: 560px; }
    .top { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    .ttl { flex: 1; display: flex; align-items: center; gap: 10px; min-width: 240px; }
    .live { background: #ef4444; color: #fff; font-weight: 800; font-size: .72rem; padding: 3px 8px; border-radius: 6px; letter-spacing: .06em; }
    .live.off { background: var(--surface-3); color: var(--text-muted); }
    .ctrls { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .cbtn { width: 40px; height: 40px; border-radius: 50%; border: 1px solid var(--border); background: var(--surface); color: var(--text); cursor: pointer; display: grid; place-items: center; font-size: 1.1rem; }
    .cbtn.on { background: var(--primary); color: var(--primary-text); border-color: var(--primary); }
    .cbtn.hand.on { background: #fde047; border-color: #eab308; }
    .body { flex: 1; min-height: 0; display: grid; grid-template-columns: minmax(0, 1fr) 320px; gap: 12px; }
    .main { display: flex; flex-direction: column; gap: 8px; min-width: 0; min-height: 0; }
    .tiles { display: flex; gap: 8px; overflow-x: auto; }
    .tile { position: relative; width: 180px; flex-shrink: 0; aspect-ratio: 4 / 3; border-radius: 10px; overflow: hidden; background: #111; }
    .tile video { width: 100%; height: 100%; object-fit: cover; }
    .tile.me video { transform: scaleX(-1); }
    .tile span { position: absolute; left: 6px; bottom: 4px; color: #fff; font-size: .72rem; text-shadow: 0 1px 2px #000; }
    .boardwrap { position: relative; flex: 1; min-height: 0; }
    .ribbon { position: absolute; top: 14px; right: 14px; background: #22c55e; color: #fff; font-size: .75rem; font-weight: 700; padding: 4px 10px; border-radius: 999px; }
    .side { display: flex; flex-direction: column; min-height: 0; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); padding: 10px; gap: 8px; }
    .tabs .n { font-size: .7rem; margin-left: 4px; color: var(--text-muted); }
    .dotn { margin-left: 4px; font-size: .68rem; background: #ef4444; color: #fff; border-radius: 999px; padding: 0 6px; }
    .people { list-style: none; margin: 0; padding: 0; overflow-y: auto; flex: 1; display: flex; flex-direction: column; }
    .people li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 7px 2px; border-bottom: 1px solid var(--border); }
    .av { width: 30px; height: 30px; border-radius: 50%; background: var(--primary-soft); color: var(--primary); display: grid; place-items: center; font-weight: 700; }
    .who { flex: 1; min-width: 0; display: flex; flex-direction: column; } .who strong { font-size: .86rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .handicon { font-size: 1.1rem; animation: wob 1s infinite; } @keyframes wob { 50% { transform: rotate(14deg); } }
    .ok { color: var(--success); }
    .acts { display: flex; gap: 2px; }
    .mini { border: 1px solid var(--border); background: var(--surface); color: var(--text); border-radius: 6px; padding: 3px 6px; cursor: pointer; font: inherit; font-size: .75rem; display: inline-flex; align-items: center; gap: 3px; }
    .toolpick { width: 100%; display: grid; grid-template-columns: 1fr 1fr; gap: 3px 8px; padding: 8px; border-radius: 8px; background: var(--surface-2); }
    .toolpick strong, .toolpick .row { grid-column: 1 / -1; }
    .feed { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 8px; }
    .msg p { margin: 2px 0 0; white-space: pre-wrap; word-break: break-word; } .msg strong.host { color: var(--primary); }
    .msg.mine { background: var(--primary-soft); border-radius: 8px; padding: 4px 8px; }
    .q { padding: 8px 10px; border-radius: 8px; background: var(--surface-2); } .q p { margin: 0 0 4px; } .q.done { opacity: .6; }
    .say { display: flex; gap: 6px; }
    @media (max-width: 980px) { .body { grid-template-columns: 1fr; } .room { height: auto; } .side { max-height: 420px; } }
  `],
})
export class LiveRoomComponent {
  readonly session = input.required<LiveSession>();
  readonly left = output<void>();
  private api = inject(LiveApi);
  private toast = inject(ToastService);
  private readonly board = viewChild.required<WhiteboardComponent>('board');
  private readonly feedRef = viewChild<ElementRef<HTMLDivElement>>('feed');
  protected readonly studentTools = STUDENT_TOOLS;

  protected readonly connected = signal(false);
  protected readonly me = signal<Me | null>(null);
  protected readonly people = signal<Person[]>([]);
  protected readonly chat = signal<Chat[]>([]);
  protected readonly questions = signal<Question[]>([]);
  protected readonly tab = signal<'people' | 'chat' | 'qa'>('people');
  protected readonly unreadChat = signal(0);
  protected readonly chatOpen = signal(true);
  protected readonly handUp = signal(false);
  protected readonly micOn = signal(false);
  protected readonly camOn = signal(false);
  protected readonly screenOn = signal(false);
  protected readonly boardFor = signal<string | null>(null);
  protected readonly pickTools = signal<string[]>(['pen', 'text', 'laser']);
  protected readonly elapsed = signal('00:00');
  protected readonly remote = signal<Record<string, MediaStream>>({});
  protected chatText = '';
  protected question = '';

  protected readonly isHost = computed(() => this.me()?.role === 'HOST' || this.me()?.role === 'COHOST');
  protected readonly canDraw = computed(() => this.isHost() || !!this.me()?.board);
  protected readonly boardTools = computed<string[] | null>(() => this.isHost() ? null : (this.me()?.tools?.length ? this.me()!.tools : STUDENT_TOOLS.map(t => t.id)));
  protected readonly hands = computed(() => this.people().filter(p => p.hand).length);
  protected readonly openQuestions = computed(() => this.questions().filter(q => !q.answered).length);
  protected readonly sortedQuestions = computed(() => [...this.questions()].sort((a, b) => Number(a.answered) - Number(b.answered) || b.votes - a.votes || a.at - b.at));
  protected readonly media = computed(() => {
    const out: { id: string; name: string; stream: MediaStream }[] = [];
    const names = new Map(this.people().map(p => [p.id, p.name]));
    if (this.local && (this.camOn() || this.screenOn())) out.push({ id: this.me()!.id, name: 'You', stream: this.local });
    for (const [id, s] of Object.entries(this.remote())) if (s.getVideoTracks().some(t => t.readyState === 'live')) out.push({ id, name: names.get(id) ?? '', stream: s });
    return out;
  });
  protected readonly audioOnly = computed(() => Object.entries(this.remote()).filter(([, s]) => !s.getVideoTracks().length).map(([id, stream]) => ({ id, stream })));

  private ws?: WebSocket;
  private peers = new Map<string, Peer>();
  private local: MediaStream | null = null;
  private snapshotTimer?: ReturnType<typeof setInterval>;
  private clock?: ReturnType<typeof setInterval>;
  private dirty = false;
  private closedByUs = false;
  private retries = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.teardown());
  }

  ngOnInit() {
    this.connect();
    const started = this.session().startedAt ? new Date(this.session().startedAt!).getTime() : Date.now();
    this.clock = setInterval(() => {
      const s = Math.max(0, Math.floor((Date.now() - started) / 1000));
      this.elapsed.set(`${String(Math.floor(s / 3600)).padStart(2, '0')}:${String(Math.floor(s / 60) % 60).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`);
    }, 1000);
  }

  // ---------------------------------------------------------------- connection
  private connect() {
    this.api.ticket(this.session().id).subscribe({
      next: t => {
        const proto = location.protocol === 'https:' ? 'wss' : 'ws';
        const ws = new WebSocket(`${proto}://${location.host}${API}/live/ws?ticket=${encodeURIComponent(t.ticket)}`);
        this.ws = ws;
        ws.onopen = () => { this.connected.set(true); this.retries = 0; };
        ws.onmessage = e => this.onMessage(JSON.parse(e.data));
        ws.onclose = () => {
          this.connected.set(false);
          if (this.closedByUs) return;
          if (this.retries++ < 5) setTimeout(() => this.connect(), 1500 * this.retries);
          else this.toast.error('Lost the connection to the live class.');
        };
      },
      error: () => this.left.emit(),
    });
  }

  send(m: Record<string, unknown>) {
    if (this.ws?.readyState === WebSocket.OPEN) this.ws.send(JSON.stringify(m));
  }

  private onMessage(m: any) {
    switch (m.t) {
      case 'welcome':
        this.me.set(m.you);
        this.people.set(m.people);
        this.chat.set(m.chat);
        this.questions.set(m.questions);
        this.chatOpen.set(m.chatOpen);
        setTimeout(() => {
          if (m.snapshot) this.board().load(m.snapshot);
          for (const op of m.ops) this.board().apply(op);
        });
        if (this.isHost()) {
          this.snapshotTimer = setInterval(() => { if (this.dirty) { this.dirty = false; this.send({ t: 'snapshot', data: this.board().snapshot() }); } }, 15000);
        }
        this.syncPeers();
        break;
      case 'you': {
        const before = this.me();
        this.me.set(m.you);
        if (before && before.mic && !m.you.mic) this.stopMedia();
        if (!before?.board && m.you.board) this.toast.success('The teacher gave you the whiteboard');
        if (!before?.mic && m.you.mic) this.toast.success('The teacher lets you speak — press the microphone');
        this.handUp.set(false);
        this.syncPeers();
        break;
      }
      case 'people': {
        this.people.set(m.people);
        const mine = m.people.find((p: Person) => p.id === this.me()?.id);
        if (mine) this.handUp.set(mine.hand);
        this.syncPeers();
        break;
      }
      case 'left': this.closePeer(m.id); break;
      case 'board': this.board().apply(m.op as BoardOp); break;
      case 'laser': this.board().showLaser(m.x, m.y); break;
      case 'chat':
        this.chat.update(c => [...c.slice(-299), m]);
        if (this.tab() !== 'chat') this.unreadChat.update(n => n + 1);
        setTimeout(() => { const f = this.feedRef()?.nativeElement; if (f) f.scrollTop = f.scrollHeight; });
        break;
      case 'chat-open': this.chatOpen.set(m.open); break;
      case 'questions': this.questions.set(m.questions); break;
      case 'hand': this.toast.info(`✋ ${m.name} raised a hand`); break;
      case 'rtc': void this.onSignal(m.from, m.data); break;
      case 'kicked': this.toast.info('The teacher removed you from the class.'); this.closedByUs = true; this.left.emit(); break;
      case 'ended': this.toast.info('The class has ended. Thank you!'); this.closedByUs = true; this.left.emit(); break;
    }
  }

  // ---------------------------------------------------------------- whiteboard
  protected onLocalOp(op: BoardOp) {
    this.dirty = true;
    this.send({ t: 'board', op });
  }

  // ---------------------------------------------------------------- people & permissions
  protected toggleHand() { this.send({ t: 'hand', up: !this.handUp() }); this.handUp.set(!this.handUp()); }
  protected perm(p: Person, change: Record<string, unknown>) { this.send({ t: 'perm', id: p.id, ...change }); }
  protected togglePick(id: string) { this.pickTools.update(t => t.includes(id) ? t.filter(x => x !== id) : [...t, id]); }
  protected giveBoard(p: Person) { this.perm(p, { board: true, tools: this.pickTools() }); this.boardFor.set(null); }
  protected kick(p: Person) { if (confirm(`Remove ${p.name} from the class?`)) this.send({ t: 'kick', id: p.id }); }
  protected toggleChat() { this.send({ t: 'chat-open', open: !this.chatOpen() }); }
  protected sendChat() { const t = this.chatText.trim(); if (t) { this.send({ t: 'chat', text: t }); this.chatText = ''; } }
  protected ask() { const t = this.question.trim(); if (t) { this.send({ t: 'ask', text: t }); this.question = ''; this.toast.success('Question sent'); } }

  protected endClass() {
    if (!confirm('End the class for everyone?')) return;
    this.send({ t: 'snapshot', data: this.board().snapshot() });
    this.send({ t: 'end' });
    this.api.end(this.session().id).subscribe({ complete: () => {}, error: () => {} });
    this.closedByUs = true;
    this.left.emit();
  }

  protected leave() { this.closedByUs = true; this.left.emit(); }

  // ---------------------------------------------------------------- audio / video (WebRTC, perfect negotiation)
  protected async toggleMic() {
    if (this.micOn()) { this.local?.getAudioTracks().forEach(t => { t.stop(); this.local!.removeTrack(t); }); this.micOn.set(false); }
    else {
      try {
        const s = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
        this.ensureLocal().addTrack(s.getAudioTracks()[0]);
        this.micOn.set(true);
      } catch { this.toast.error('Microphone permission was denied.'); return; }
    }
    this.refreshSenders();
  }

  protected async toggleCam() {
    if (this.camOn()) { this.stopVideo(); this.camOn.set(false); }
    else {
      try {
        const s = await navigator.mediaDevices.getUserMedia({ video: { width: 640, height: 360, frameRate: 15 } });
        this.stopVideo();
        this.ensureLocal().addTrack(s.getVideoTracks()[0]);
        this.camOn.set(true);
        this.screenOn.set(false);
      } catch { this.toast.error('Camera permission was denied.'); return; }
    }
    this.refreshSenders();
  }

  protected async toggleScreen() {
    if (this.screenOn()) { this.stopVideo(); this.screenOn.set(false); this.refreshSenders(); return; }
    try {
      const s = await navigator.mediaDevices.getDisplayMedia({ video: { frameRate: 10 } });
      this.stopVideo();
      const track = s.getVideoTracks()[0];
      track.onended = () => { this.screenOn.set(false); this.stopVideo(); this.refreshSenders(); };
      this.ensureLocal().addTrack(track);
      this.screenOn.set(true);
      this.camOn.set(false);
      this.refreshSenders();
    } catch { /* cancelled */ }
  }

  private ensureLocal() { if (!this.local) this.local = new MediaStream(); return this.local; }
  private stopVideo() { this.local?.getVideoTracks().forEach(t => { t.stop(); this.local!.removeTrack(t); }); }
  private stopMedia() {
    this.local?.getTracks().forEach(t => t.stop());
    this.local = null;
    this.micOn.set(false); this.camOn.set(false); this.screenOn.set(false);
    this.refreshSenders();
  }

  /** Peers are needed with everyone who can send media, and (if I can send) with everyone. */
  private syncPeers() {
    const me = this.me();
    if (!me) return;
    const iSend = me.mic || me.camera;
    for (const p of this.people()) {
      if (p.id === me.id) continue;
      const needed = iSend || p.mic || p.camera;
      if (needed && !this.peers.has(p.id)) this.peer(p.id);
    }
    this.refreshSenders();
  }

  private peer(id: string): Peer {
    let peer = this.peers.get(id);
    if (peer) return peer;
    const pc = new RTCPeerConnection(ICE);
    peer = { pc, makingOffer: false, ignoreOffer: false, stream: null };
    this.peers.set(id, peer);
    const p = peer;
    pc.onnegotiationneeded = async () => {
      try { p.makingOffer = true; await pc.setLocalDescription(); this.send({ t: 'rtc', to: id, data: { description: pc.localDescription } }); }
      catch { /* ignore */ } finally { p.makingOffer = false; }
    };
    pc.onicecandidate = e => { if (e.candidate) this.send({ t: 'rtc', to: id, data: { candidate: e.candidate } }); };
    pc.ontrack = e => {
      const stream = e.streams[0] ?? new MediaStream([e.track]);
      p.stream = stream;
      this.remote.update(r => ({ ...r, [id]: stream }));
      e.track.onended = () => this.remote.update(r => ({ ...r }));
      e.track.onmute = () => this.remote.update(r => ({ ...r }));
      e.track.onunmute = () => this.remote.update(r => ({ ...r }));
    };
    pc.onconnectionstatechange = () => { if (pc.connectionState === 'failed') pc.restartIce(); };
    this.attachTracks(pc);
    return peer;
  }

  private attachTracks(pc: RTCPeerConnection) {
    const tracks = this.local?.getTracks() ?? [];
    const senders = pc.getSenders();
    for (const t of tracks) if (!senders.some(s => s.track === t)) {
      const same = senders.find(s => s.track === null || s.track?.kind === t.kind);
      if (same) void same.replaceTrack(t); else pc.addTrack(t, this.local!);
    }
    for (const s of senders) if (s.track && !tracks.includes(s.track)) void s.replaceTrack(null);
  }

  private refreshSenders() { for (const p of this.peers.values()) this.attachTracks(p.pc); }

  private async onSignal(from: string, data: { description?: RTCSessionDescriptionInit; candidate?: RTCIceCandidateInit }) {
    const p = this.peer(from);
    const polite = (this.me()?.id ?? '') > from;
    try {
      if (data.description) {
        const collision = data.description.type === 'offer' && (p.makingOffer || p.pc.signalingState !== 'stable');
        p.ignoreOffer = !polite && collision;
        if (p.ignoreOffer) return;
        await p.pc.setRemoteDescription(data.description);
        if (data.description.type === 'offer') {
          await p.pc.setLocalDescription();
          this.send({ t: 'rtc', to: from, data: { description: p.pc.localDescription } });
        }
      } else if (data.candidate) {
        try { await p.pc.addIceCandidate(data.candidate); } catch (e) { if (!p.ignoreOffer) throw e; }
      }
    } catch { /* a broken negotiation is retried by the next change */ }
  }

  private closePeer(id: string) {
    this.peers.get(id)?.pc.close();
    this.peers.delete(id);
    this.remote.update(r => { const c = { ...r }; delete c[id]; return c; });
  }

  private teardown() {
    this.closedByUs = true;
    clearInterval(this.snapshotTimer);
    clearInterval(this.clock);
    if (this.isHost() && this.dirty) this.send({ t: 'snapshot', data: this.board().snapshot() });
    this.ws?.close();
    for (const id of [...this.peers.keys()]) this.closePeer(id);
    this.local?.getTracks().forEach(t => t.stop());
  }
}
