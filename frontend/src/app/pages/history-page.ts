import { HttpClient, HttpParams } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  CheckStatus, HistoryDetail, HistoryItem, HistoryPage as Page, HistoryStats, SystemOption, Verdict,
} from '../core/api.types';
import { formatDateTime } from '../core/format';
import { toProblem } from '../core/problem';
import { TestTypesService } from '../core/test-types.service';
import { Drawer } from '../ui/drawer';
import { Icon } from '../ui/icon';
import { ToastService } from '../ui/toast';

type Period = 'today' | '7d' | '30d' | 'all' | 'custom';

/** Состояние фильтров; хранится в адресе страницы, чтобы ссылкой можно было поделиться. */
interface Filters {
  system: string; // '' — все, 'web' — тестовая страница, иначе id системы
  status: '' | CheckStatus;
  overall: '' | Verdict;
  period: Period;
  from: string; // гггг-мм-дд для своего периода
  to: string;
  page: number;
  size: number;
}

const DEFAULTS: Filters = { system: '', status: '', overall: '', period: '30d', from: '', to: '', page: 0, size: 20 };
const SIZES = [20, 50, 100];
const API = '/api/admin/history';

/** История запросов (ТЗ, 7.1): фильтры, полоса показателей, таблица с постраничным выводом, карточка, выгрузка XLSX. */
@Component({
  selector: 'app-history-page',
  imports: [FormsModule, Drawer, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './history-page.html',
  styleUrl: './history-page.css',
})
export class HistoryPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(ToastService);
  protected readonly types = inject(TestTypesService);

  protected readonly formatDateTime = formatDateTime;
  protected readonly sizes = SIZES;

  protected readonly f = signal<Filters>({ ...DEFAULTS });
  protected readonly systems = signal<SystemOption[]>([]);
  protected readonly page = signal<Page | null>(null);
  protected readonly stats = signal<HistoryStats | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly exporting = signal(false);

  protected readonly detail = signal<HistoryDetail | null>(null);
  protected readonly detailError = signal<string | null>(null);
  protected readonly selectedId = signal<string | null>(null);

  protected readonly filtered = computed(() => {
    const f = this.f();
    return f.system !== '' || f.status !== '' || f.overall !== '' || f.period !== DEFAULTS.period;
  });
  protected readonly range = computed(() => {
    const p = this.page();
    if (!p || p.total === 0) return '';
    const first = p.page * p.size + 1;
    return `${first.toLocaleString('ru-RU')}–${Math.min(p.total, first + p.items.length - 1).toLocaleString('ru-RU')} из ${p.total.toLocaleString('ru-RU')}`;
  });
  protected readonly lastPage = computed(() => {
    const p = this.page();
    return !p || (p.page + 1) * p.size >= p.total;
  });
  protected readonly periodError = computed(() => {
    const f = this.f();
    return f.period === 'custom' && f.from && f.to && f.from > f.to ? 'Дата начала позже даты окончания.' : '';
  });
  protected readonly detailJson = computed(() => {
    const d = this.detail();
    return d && d.status === 'SUCCESS'
      ? JSON.stringify({ requestId: d.id, overall: d.overall, checks: d.checks }, null, 2) : '';
  });

  private seq = 0;

  ngOnInit(): void {
    this.types.load();
    this.f.set(this.fromQuery());
    this.http.get<SystemOption[]>(`${API}/systems`).subscribe({ next: (s) => this.systems.set(s) });
    this.load();
  }

  /** Изменение фильтра — с первой страницы. */
  protected set<K extends keyof Filters>(key: K, value: Filters[K]): void {
    this.f.update((f) => ({ ...f, [key]: value, page: key === 'page' ? (value as number) : 0 }));
    if (key === 'period' && value === 'custom' && !this.f().from) {
      const today = isoDate(new Date());
      this.f.update((f) => ({ ...f, from: isoDate(addDays(new Date(), -6)), to: today }));
    }
    this.apply();
  }

  protected reset(): void {
    this.f.set({ ...DEFAULTS, size: this.f().size });
    this.apply();
  }

  protected async load(): Promise<void> {
    if (this.periodError()) return;
    const n = ++this.seq;
    this.loading.set(true);
    this.error.set(null);
    const f = this.f();
    const params = this.params(f);
    try {
      const [page, stats] = await Promise.all([
        firstValueFrom(this.http.get<Page>(API, { params: params.set('page', f.page).set('size', f.size) })),
        firstValueFrom(this.http.get<HistoryStats>(`${API}/stats`, { params })),
      ]);
      if (n !== this.seq) return;
      this.page.set(page);
      this.stats.set(stats);
    } catch (e) {
      if (n === this.seq) this.error.set(toProblem(e).detail);
    } finally {
      if (n === this.seq) this.loading.set(false);
    }
  }

  protected async open(item: HistoryItem): Promise<void> {
    this.selectedId.set(item.id);
    this.detail.set(null);
    this.detailError.set(null);
    try {
      const d = await firstValueFrom(this.http.get<HistoryDetail>(`${API}/${item.id}`));
      if (this.selectedId() === item.id) this.detail.set(d);
    } catch (e) {
      if (this.selectedId() === item.id) this.detailError.set(toProblem(e).detail);
    }
  }

  protected close(): void {
    this.selectedId.set(null);
    this.detail.set(null);
  }

  protected async exportXlsx(): Promise<void> {
    this.exporting.set(true);
    try {
      const params = this.params(this.f()).set('tz', Intl.DateTimeFormat().resolvedOptions().timeZone);
      const blob = await firstValueFrom(this.http.get(`${API}/export`, { params, responseType: 'blob' }));
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `history-${isoDate(new Date())}.xlsx`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      this.toast.show('Выгрузка сформирована.');
    } catch (e) {
      this.toast.show('Выгрузка не сформирована: ' + toProblem(e).detail);
    } finally {
      this.exporting.set(false);
    }
  }

  protected async copy(text: string, what: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(text);
      this.toast.show(`${what} скопирован.`);
    } catch {
      this.toast.show('Не удалось скопировать — выделите текст и скопируйте вручную.');
    }
  }

  protected systemLabel(i: { source: string; systemName: string | null; systemCode: string | null }): string {
    return i.source === 'WEB_TEST' ? 'Тестовая страница' : i.systemName ?? i.systemCode ?? '—';
  }

  protected result(i: { status: CheckStatus; overall: Verdict | null; failedTypes?: string[] }): { cls: string; text: string } {
    if (i.status === 'ERROR') return { cls: 'pending', text: 'Ошибка' };
    if (i.overall === 'successed') return { cls: 'ok', text: 'Прошло проверку' };
    const n = i.failedTypes?.length;
    return { cls: 'danger', text: n ? `Не прошло · ${n} из 9` : 'Не прошло' };
  }

  protected seconds(ms: number | null | undefined): string {
    return ms == null ? '—' : `${(ms / 1000).toLocaleString('ru-RU', { maximumFractionDigits: 1 })} с`;
  }

  protected percent(part: number, total: number): string {
    return total ? `${Math.round((part / total) * 100)} %` : '';
  }

  protected size(bytes: number | null): string {
    if (bytes == null) return '—';
    return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} КБ`
      : `${(bytes / 1024 / 1024).toLocaleString('ru-RU', { maximumFractionDigits: 1 })} МБ`;
  }

  protected json(value: unknown): string {
    return JSON.stringify(value, null, 2);
  }

  /** Параметры API из фильтров: период переводится в моменты времени по часовому поясу браузера. */
  private params(f: Filters): HttpParams {
    let p = new HttpParams();
    if (f.system === 'web') p = p.set('source', 'WEB_TEST');
    else if (f.system) p = p.set('systemId', f.system);
    if (f.status) p = p.set('status', f.status);
    if (f.overall) p = p.set('overall', f.overall);
    const [from, to] = periodBounds(f);
    if (from) p = p.set('from', from.toISOString());
    if (to) p = p.set('to', to.toISOString());
    return p;
  }

  private apply(): void {
    const f = this.f();
    const q: Record<string, string | number | null> = {};
    for (const k of Object.keys(DEFAULTS) as (keyof Filters)[]) {
      q[k] = f[k] === DEFAULTS[k] || (k !== 'period' && f[k] === '') ? null : f[k];
    }
    if (f.period !== 'custom') { q['from'] = null; q['to'] = null; }
    this.router.navigate([], { queryParams: q, replaceUrl: true });
    this.load();
  }

  private fromQuery(): Filters {
    const q = this.route.snapshot.queryParamMap;
    const pick = <T extends string>(k: string, allowed: readonly T[], def: T): T =>
      (allowed as readonly string[]).includes(q.get(k) ?? '') ? (q.get(k) as T) : def;
    const size = Number(q.get('size'));
    const date = (k: string) => (/^\d{4}-\d{2}-\d{2}$/.test(q.get(k) ?? '') ? q.get(k)! : '');
    return {
      system: /^(web|\d+)$/.test(q.get('system') ?? '') ? q.get('system')! : '',
      status: pick('status', ['SUCCESS', 'ERROR'] as const, ''),
      overall: pick('overall', ['successed', 'failed'] as const, ''),
      period: pick('period', ['today', '7d', '30d', 'all', 'custom'] as const, DEFAULTS.period),
      from: date('from'),
      to: date('to'),
      page: Math.max(0, Number(q.get('page')) || 0),
      size: SIZES.includes(size) ? size : DEFAULTS.size,
    };
  }
}

function startOfDay(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate());
}

function addDays(d: Date, n: number): Date {
  const r = new Date(d);
  r.setDate(r.getDate() + n);
  return r;
}

function isoDate(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

function parseDate(s: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(s);
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])) : null;
}

/** [начало, конец) периода в локальном времени. */
export function periodBounds(f: Pick<Filters, 'period' | 'from' | 'to'>, now = new Date()): [Date | null, Date | null] {
  const today = startOfDay(now);
  switch (f.period) {
    case 'today': return [today, null];
    case '7d': return [addDays(today, -6), null];
    case '30d': return [addDays(today, -29), null];
    case 'custom': {
      const from = parseDate(f.from);
      const to = parseDate(f.to);
      return [from, to ? addDays(to, 1) : null];
    }
    default: return [null, null];
  }
}
