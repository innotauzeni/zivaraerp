import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { CLASS_GROUPS, CLASS_LEVELS } from '../../data/planning.api';
import { CoinsApi } from '../../data/coins.api';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Category, Course, CourseLevel, CourseRequest, Curriculum, CurriculumSection, Lesson, LessonRequest, Student } from '../../core/models';
import { EDUCATION_LEVELS } from '../../data/flashcards.api';
import { ApiService } from '../../core/api.service';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { LearningApi } from '../../data/learning.api';
import { UI } from '../../shared/ui';
import { ContentApi } from '../../data/content.api';
import { LtiApi } from '../../data/lti.api';
import { InteractiveApi, LessonReport } from '../../data/interactive.api';
import { EmbedInfo, toEmbedUrl } from '../../shared/embed-url';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { DatePipe, DecimalPipe } from '@angular/common';
import { AssessmentListComponent } from './assessment-list.component';
import { AnnouncementsPanelComponent } from '../engagement/announcements-panel.component';
import { Subject, debounceTime } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

type Tab = 'details' | 'curriculum' | 'assessments' | 'students' | 'announcements';

/** Create (no id) or edit a course: details + thumbnail, curriculum builder, students. */
@Component({
  selector: 'app-course-editor-page',
  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe, AssessmentListComponent, AnnouncementsPanelComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './course-editor-page.html',
  styleUrl: './course-editor-page.scss',
})
export class CourseEditorPage {
  private catalog = inject(CatalogApi);
  private learning = inject(LearningApi);
  private toast = inject(ToastService);
  private api = inject(ApiService);
  private router = inject(Router);
  private content = inject(ContentApi);
  private lti = inject(LtiApi);
  private interactive = inject(InteractiveApi);
  private sanitizer = inject(DomSanitizer);
  protected readonly kinds: { type: LessonRequest['type']; label: string; icon: string; hint: string; tag?: string }[] = [
    { type: 'VIDEO', label: 'Video', icon: 'video', hint: 'Upload or record a video' },
    { type: 'ARTICLE', label: 'Article', icon: 'file-text', hint: 'Notes, readings, links' },
    { type: 'INTERACTIVE', label: 'Interactive activity', icon: 'sparkles', hint: 'Build slides and self-marking questions here', tag: 'New' },
    { type: 'QUIZ', label: 'Quiz', icon: 'clipboard-check', hint: 'Graded questions from your question bank' },
    { type: 'SCORM', label: 'SCORM / xAPI package', icon: 'package', hint: 'Upload a .zip from Articulate, iSpring, Captivate…' },
    { type: 'EMBED', label: 'Embed a link', icon: 'globe', hint: 'YouTube, Google Slides, Canva, PhET, GeoGebra…' },
    { type: 'LTI', label: 'LTI tool', icon: 'puzzle', hint: 'Turnitin, H5P.com and other connected tools' },
  ];
  protected readonly pendingPackage = signal<File | null>(null);
  protected readonly embed = signal<EmbedInfo | null>(null);
  protected readonly embedSafe = computed<SafeResourceUrl | null>(() => { const e = this.embed(); return e ? this.sanitizer.bypassSecurityTrustResourceUrl(e.url) : null; });
  protected readonly report = signal<LessonReport | null>(null);
  protected readonly reportOpen = signal(false);

  protected chooseKind(t: LessonRequest['type']) {
    this.lessonForm.type = t;
    if (t === 'LTI') this.loadLtiTools();
    if (t === 'EMBED') this.embedChanged(this.lessonForm.content ?? '');
  }

  protected embedChanged(v: string) {
    const e = toEmbedUrl(v ?? '');
    this.embed.set(e && /^https:\/\//.test(e.url) ? e : null);
  }

  protected pickPackage(e: Event) {
    const input = e.target as HTMLInputElement;
    this.setPackage(input.files?.[0] ?? null);
    input.value = '';
  }

  protected dropPackage(e: DragEvent) {
    e.preventDefault();
    this.setPackage(e.dataTransfer?.files?.[0] ?? null);
  }

  private setPackage(f: File | null) {
    if (f && !/\.zip$/i.test(f.name)) { this.toast.error('Choose the .zip file your authoring tool exported'); return; }
    this.pendingPackage.set(f);
    if (f && !this.lessonForm.title.trim()) this.lessonForm.title = f.name.replace(/\.zip$/i, '').replace(/[_-]+/g, ' ').trim();
  }

  protected openReport(l: Lesson) {
    this.report.set(null);
    this.reportOpen.set(true);
    this.interactive.report(l.id).subscribe({ next: r => this.report.set(r), error: () => this.reportOpen.set(false) });
  }

  protected exportReport(r: LessonReport) {
    const esc = (v: unknown) => '"' + String(v ?? '').replace(/"/g, '""') + '"';
    const rows = [['Learner', 'Email', 'Status', 'Score %', 'Best %', 'Attempts', 'Last activity'],
      ...r.learners.map(x => [x.name, x.email, x.status, x.score ?? '', x.bestScore ?? '', x.attempts, x.lastActivity ?? ''])];
    const blob = new Blob([rows.map(row => row.map(esc).join(',')).join('\r\n')], { type: 'text/csv' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = (r.title.replace(/[^\w\- ]+/g, '').trim() || 'results') + ' - results.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  }
  protected readonly ltiTools = signal<{ id: number; name: string }[]>([]);
  protected loadLtiTools() { this.lti.toolChoices().subscribe(t => this.ltiTools.set(t)); }

  readonly id = input<string>();
  protected readonly isNew = computed(() => !this.id());
  protected readonly tab = signal<Tab>('details');
  protected readonly course = signal<Course | null>(null);
  protected readonly categories = signal<Category[]>([]);
  protected readonly curriculum = signal<Curriculum | null>(null);
  protected readonly students = signal<Student[] | null>(null);
  protected readonly studentPage = signal(0);
  protected readonly studentTotal = signal(0);
  protected readonly studentSize = signal(20);
  protected readonly studentSearch$ = new Subject<string>();
  private studentQ = '';
  protected readonly busy = signal(false);
  protected readonly levels: CourseLevel[] = ['BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'ALL_LEVELS'];

  protected form: CourseRequest = { title: '', description: '', price: 0, level: 'ALL_LEVELS', categoryId: null, educationLevel: null, classLevel: null };
  protected readonly educationLevels = EDUCATION_LEVELS;
  protected readonly classGroups = CLASS_GROUPS;
  protected classesIn(g: string) { return CLASS_LEVELS.filter(c => c.group === g); }
  private coinsApi = inject(CoinsApi);

  protected exportScorm(c: Course) {
    const videos = confirm('Include the lesson videos in the package?\n\nOK = include videos (bigger file)\nCancel = notes and quizzes only');
    this.api.download(`/courses/${c.id}/scorm-export?videos=${videos}`, `${c.slug}-scorm12.zip`);
  }

  protected featureCourse(c: Course) {
    const days = Number(prompt('Feature this course at the top of the catalogue for how many days? (paid with coins)', '7'));
    if (!(days > 0)) return;
    this.coinsApi.feature(c.id, days).subscribe(r => this.toast.success(`Featured until ${new Date(r.featuredUntil).toLocaleDateString()} (${r.coins} coins)`));
  }

  // lesson modal state
  protected readonly lessonModal = signal<{ sectionId: number; lesson: Lesson | null } | null>(null);
  protected lessonForm: LessonRequest = this.emptyLesson();
  protected readonly uploading = signal<number | null>(null);

  constructor() {
    this.studentSearch$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => { this.studentQ = q; this.loadStudents(0); });
    this.catalog.categories().subscribe(c => this.categories.set(c));
    effect(() => {
      const id = this.id();
      if (!id) return;
      this.catalog.course(+id).subscribe(c => {
        this.course.set(c);
        this.form = { title: c.title, description: c.description, price: c.price, level: c.level, categoryId: c.category.id, educationLevel: c.educationLevel ?? null, classLevel: c.classLevel ?? null };
      });
      this.loadCurriculum(+id);
    });
  }

  protected setTab(t: Tab) {
    this.tab.set(t);
    if (t === 'students' && !this.students() && this.course()) this.loadStudents(0);
  }

  protected loadStudents(page: number) {
    const c = this.course();
    if (!c) return;
    this.learning.students(c.id, { q: this.studentQ, page, size: this.studentSize() }).subscribe(p => {
      this.students.set(p.content);
      this.studentTotal.set(p.totalElements);
      this.studentPage.set(p.number);
    });
  }

  // ---------- details ----------
  protected save() {
    this.busy.set(true);
    const body = { ...this.form, price: Number(this.form.price) || 0 };
    this.catalog.saveCourse(body, this.course()?.id).subscribe({
      next: c => {
        this.busy.set(false);
        this.toast.success(this.isNew() ? 'Course created — now add your lessons' : 'Course saved');
        if (this.isNew()) this.router.navigate(['/instructor/courses', c.id], { replaceUrl: true });
        else this.course.set(c);
      },
      error: () => this.busy.set(false),
    });
  }

  protected uploadThumb(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.catalog.uploadThumbnail(this.course()!.id, file).subscribe(c => { this.course.set(c); this.toast.success('Thumbnail updated'); });
  }

  protected togglePublish() {
    const c = this.course()!;
    this.catalog.setPublished(c.id, c.status !== 'PUBLISHED').subscribe(updated => {
      this.course.set(updated);
      this.toast.success(updated.status === 'PUBLISHED' ? 'Course is live 🎉' : 'Course unpublished');
    });
  }

  protected remove() {
    const c = this.course()!;
    if (!confirm(`Delete "${c.title}" and all its lessons? This cannot be undone.`)) return;
    this.catalog.deleteCourse(c.id).subscribe(() => {
      this.toast.success('Course deleted');
      this.router.navigate(['/instructor/courses']);
    });
  }

  // ---------- curriculum ----------
  protected addSection() {
    const title = prompt('Section title', `Section ${(this.curriculum()?.sectionCount ?? 0) + 1}`);
    if (!title?.trim()) return;
    this.catalog.addSection(this.course()!.id, title.trim()).subscribe(() => this.loadCurriculum());
  }

  protected renameSection(s: CurriculumSection) {
    const title = prompt('Section title', s.title);
    if (!title?.trim() || title === s.title) return;
    this.catalog.renameSection(s.id, title.trim()).subscribe(() => this.loadCurriculum());
  }

  protected deleteSection(s: CurriculumSection) {
    if (!confirm(`Delete section "${s.title}" and its ${s.lessonCount} lesson(s)?`)) return;
    this.catalog.deleteSection(s.id).subscribe(() => this.loadCurriculum());
  }

  protected moveSection(index: number, step: number) {
    const ids = this.curriculum()!.sections.map(s => s.id);
    if (!swap(ids, index, step)) return;
    this.catalog.reorderSections(this.course()!.id, ids).subscribe(() => this.loadCurriculum());
  }

  protected moveLesson(s: CurriculumSection, index: number, step: number) {
    const ids = s.lessons.map(l => l.id);
    if (!swap(ids, index, step)) return;
    this.catalog.reorderLessons(s.id, ids).subscribe(() => this.loadCurriculum());
  }

  protected openLesson(sectionId: number, lesson: Lesson | null) {
    this.lessonForm = lesson
      ? { title: lesson.title, type: lesson.type, content: lesson.content, preview: lesson.preview, durationSeconds: lesson.durationSeconds }
      : this.emptyLesson();
    this.lessonModal.set({ sectionId, lesson });
    this.pendingPackage.set(null);
    this.embed.set(null);
    if (this.lessonForm.type === 'LTI') this.loadLtiTools();
    if (this.lessonForm.type === 'EMBED') this.embedChanged(this.lessonForm.content ?? '');
  }

  protected saveLesson() {
    const m = this.lessonModal()!;
    if (this.lessonForm.type === 'EMBED') {
      const e = toEmbedUrl(this.lessonForm.content ?? '');
      if (!e) { this.toast.error('Paste an https:// link to show in the lesson'); return; }
      this.lessonForm.content = e.url;
    }
    if (this.lessonForm.type === 'SCORM' && !m.lesson && !this.pendingPackage()) { this.toast.error('Choose the package .zip to upload'); return; }
    const pkg = this.lessonForm.type === 'SCORM' ? this.pendingPackage() : null;
    const body = { ...this.lessonForm, durationSeconds: this.lessonForm.durationSeconds ? Number(this.lessonForm.durationSeconds) : null };
    const req = m.lesson ? this.catalog.updateLesson(m.lesson.id, body) : this.catalog.addLesson(m.sectionId, body);
    req.subscribe(lesson => {
      this.lessonModal.set(null);
      this.loadCurriculum();
      // a new quiz lesson gets its quiz straight away; questions are added in the quiz editor
      if (!m.lesson && lesson.type === 'QUIZ') {
        this.content.createAssessment(this.course()!.id, {
          type: 'QUIZ', title: lesson.title, description: null, timeLimitMinutes: null, passMarkPercent: 60, maxAttempts: null,
          shuffleQuestions: true, showAnswers: true, published: false, lessonId: lesson.id,
        }).subscribe(a => {
          this.toast.success('Quiz created — add its questions');
          this.router.navigate(['/instructor/assessments', a.id]);
        });
      } else if (!m.lesson && lesson.type === 'INTERACTIVE') {
        this.router.navigate(['/instructor/interactive', lesson.id]);
      } else if (pkg) {
        this.uploading.set(lesson.id);
        this.toast.info('Uploading and unpacking the package…');
        this.api.upload<{ version: string; title: string | null; fileCount: number }>(`/lessons/${lesson.id}/scorm`, pkg).subscribe({
          next: p => { this.uploading.set(null); this.pendingPackage.set(null); this.toast.success(`${this.standard(p.version)} package ready${p.title ? ': ' + p.title : ''} (${p.fileCount} files)`); this.loadCurriculum(); },
          error: () => { this.uploading.set(null); this.loadCurriculum(); },
        });
      } else {
        this.toast.success('Lesson saved');
      }
    });
  }

  protected deleteLesson(l: Lesson) {
    if (!confirm(`Delete lesson "${l.title}"?`)) return;
    this.catalog.deleteLesson(l.id).subscribe(() => this.loadCurriculum());
  }

  protected uploadVideo(l: Lesson, e: Event) {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.uploading.set(l.id);
    readDuration(file).then(seconds => {
      this.catalog.uploadVideo(l.id, file, seconds).subscribe({
        next: () => { this.uploading.set(null); this.toast.success('Video uploaded'); this.loadCurriculum(); },
        error: () => this.uploading.set(null),
      });
    });
    input.value = '';
  }

  protected standard(v: string) { return v === 'xapi' ? 'xAPI (Tin Can)' : v === 'cmi5' ? 'cmi5' : v.startsWith('2004') ? 'SCORM 2004' : 'SCORM ' + v; }

  protected uploadScorm(l: Lesson, e: Event) {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.uploading.set(l.id);
    this.api.upload<{ version: string; title: string | null; fileCount: number }>(`/lessons/${l.id}/scorm`, file).subscribe({
      next: p => { this.uploading.set(null); this.toast.success(`${this.standard(p.version)} package ready${p.title ? ': ' + p.title : ''} (${p.fileCount} files)`); this.loadCurriculum(); },
      error: () => this.uploading.set(null),
    });
    input.value = '';
  }

  protected uploadFile(l: Lesson, e: Event) {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.content.uploadResource(l.id, file).subscribe(() => { this.toast.success('File added'); this.loadCurriculum(); });
    input.value = '';
  }

  protected deleteFile(id: number) {
    if (!confirm('Remove this file?')) return;
    this.content.deleteResource(id).subscribe(() => this.loadCurriculum());
  }

  private loadCurriculum(id = this.course()?.id) {
    if (id) this.catalog.curriculum(id).subscribe(c => this.curriculum.set(c));
  }

  private emptyLesson(): LessonRequest {
    return { title: '', type: 'VIDEO', content: '', preview: false, durationSeconds: null };
  }
}

function swap(ids: number[], i: number, step: number): boolean {
  const j = i + step;
  if (j < 0 || j >= ids.length) return false;
  [ids[i], ids[j]] = [ids[j], ids[i]];
  return true;
}

/** Reads a video file's length in the browser so the lesson duration fills itself in. */
function readDuration(file: File): Promise<number | undefined> {
  return new Promise(resolve => {
    const v = document.createElement('video');
    v.preload = 'metadata';
    v.onloadedmetadata = () => { URL.revokeObjectURL(v.src); resolve(Number.isFinite(v.duration) ? Math.round(v.duration) : undefined); };
    v.onerror = () => resolve(undefined);
    v.src = URL.createObjectURL(file);
  });
}
