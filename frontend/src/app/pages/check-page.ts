import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CheckResponse, Problem, TestTypeInfo } from '../core/api.types';
import { toProblem } from '../core/problem';
import { Icon } from '../ui/icon';
import { ToastService } from '../ui/toast';

const TYPES = ['image/jpeg', 'image/png', 'image/webp'];
const MAX_MB = 15;

/** Открытая тестовая страница (ТЗ, 4.1): загрузка фото, результат по 9 требованиям списком и в JSON. */
@Component({
  selector: 'app-check-page',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './check-page.html',
  styleUrl: './check-page.css',
})
export class CheckPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly toast = inject(ToastService);

  protected readonly accept = TYPES.join(',');
  protected readonly testTypes = signal<TestTypeInfo[]>([]);
  protected readonly file = signal<File | null>(null);
  protected readonly preview = signal<string | null>(null);
  protected readonly dragOver = signal(false);
  protected readonly busy = signal(false);
  protected readonly elapsed = signal(0);
  protected readonly result = signal<CheckResponse | null>(null);
  protected readonly error = signal<Problem | null>(null);

  protected readonly titles = computed(() => new Map(this.testTypes().map((t) => [t.test_type, t.title])));
  protected readonly failedCount = computed(() => this.result()?.checks.filter((c) => c.result === 'failed').length ?? 0);
  /** JSON — ровно то, что получит внешняя система (без технических meta). */
  protected readonly json = computed(() => {
    const r = this.result();
    return r ? JSON.stringify({ requestId: r.requestId, overall: r.overall, checks: r.checks }, null, 2) : '';
  });
  protected readonly metaLine = computed(() => {
    const m = this.result()?.meta;
    if (!m) return '';
    const parts = [];
    if (m.duration_ms != null) parts.push(`${(m.duration_ms / 1000).toLocaleString('ru-RU', { maximumFractionDigits: 1 })} с`);
    if (m.model) parts.push(`модель ${m.model}`);
    if (m.attempts && m.attempts > 1) parts.push(`попыток LLM: ${m.attempts}`);
    return parts.join(' · ');
  });

  private timer?: ReturnType<typeof setInterval>;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearInterval(this.timer);
      this.revokePreview();
    });
  }

  ngOnInit(): void {
    this.http.get<TestTypeInfo[]>('/api/public/test-types').subscribe({
      next: (t) => this.testTypes.set(t),
      error: () => this.testTypes.set([]),
    });
  }

  protected title(code: string): string {
    return this.titles().get(code) ?? code;
  }

  protected onPick(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    this.select(input.files?.[0] ?? null);
    input.value = '';
  }

  protected onDrop(ev: DragEvent): void {
    ev.preventDefault();
    this.dragOver.set(false);
    if (!this.busy()) this.select(ev.dataTransfer?.files?.[0] ?? null);
  }

  protected onDragOver(ev: DragEvent): void {
    ev.preventDefault();
    this.dragOver.set(true);
  }

  private select(f: File | null): void {
    if (!f) return;
    this.result.set(null);
    this.error.set(null);
    if (!TYPES.includes(f.type)) {
      this.error.set({ status: 400, code: 'UNSUPPORTED_FORMAT', detail: 'Загрузите фото в формате JPEG, PNG или WebP.' });
      return;
    }
    if (f.size > MAX_MB * 1024 * 1024) {
      this.error.set({ status: 413, code: 'FILE_TOO_LARGE', detail: `Файл больше ${MAX_MB} МБ: уменьшите фото.` });
      return;
    }
    this.revokePreview();
    this.file.set(f);
    this.preview.set(URL.createObjectURL(f));
  }

  protected clear(): void {
    this.revokePreview();
    this.file.set(null);
    this.result.set(null);
    this.error.set(null);
  }

  protected async check(): Promise<void> {
    const f = this.file();
    if (!f || this.busy()) return;
    const form = new FormData();
    form.append('file', f, f.name);
    this.busy.set(true);
    this.result.set(null);
    this.error.set(null);
    this.elapsed.set(0);
    const started = Date.now();
    this.timer = setInterval(() => this.elapsed.set(Math.floor((Date.now() - started) / 1000)), 1000);
    try {
      this.result.set(await firstValueFrom(this.http.post<CheckResponse>('/api/public/check', form, { params: { meta: 'true' } })));
    } catch (e) {
      this.error.set(toProblem(e));
    } finally {
      clearInterval(this.timer);
      this.busy.set(false);
    }
  }

  protected async copyJson(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.json());
      this.toast.show('JSON скопирован');
    } catch {
      this.toast.show('Не удалось скопировать: выделите текст вручную');
    }
  }

  protected size(bytes: number): string {
    return bytes < 1024 * 1024
      ? `${Math.max(1, Math.round(bytes / 1024))} КБ`
      : `${(bytes / 1024 / 1024).toLocaleString('ru-RU', { maximumFractionDigits: 1 })} МБ`;
  }

  /** Подсказка по коду ошибки: что делать пользователю. */
  protected hint(p: Problem): string {
    switch (p.code) {
      case 'RATE_LIMIT': return 'Слишком много проверок подряд — подождите минуту.';
      case 'LLM_TIMEOUT':
      case 'LLM_UNAVAILABLE':
      case 'BUSY': return 'Повторите проверку через минуту. Если ошибка повторяется — сообщите администратору.';
      default: return '';
    }
  }

  private revokePreview(): void {
    const url = this.preview();
    if (url) URL.revokeObjectURL(url);
    this.preview.set(null);
  }
}
