import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ClientSystem, ClientSystemWithSecret } from '../core/api.types';
import { formatDateTime } from '../core/format';
import { toProblem } from '../core/problem';
import { Drawer } from '../ui/drawer';
import { Icon } from '../ui/icon';
import { ToastService } from '../ui/toast';

type DrawerState =
  | { mode: 'create' }
  | { mode: 'edit'; system: ClientSystem }
  | { mode: 'secret'; system: ClientSystem; secret: string; reason: 'created' | 'rotated' };

type ConfirmState = { system: ClientSystem; action: 'block' | 'rotate' };

type Field = 'code' | 'name' | 'description' | 'contact' | 'rateLimitPerMin';

const API = '/api/admin/systems';

/** Подключённые системы (ТЗ, 7.1): список, создание и изменение, секрет с показом один раз, отключение. */
@Component({
  selector: 'app-systems-page',
  imports: [ReactiveFormsModule, Drawer, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './systems-page.html',
})
export class SystemsPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly toast = inject(ToastService);

  protected readonly formatDateTime = formatDateTime;
  protected readonly origin = location.origin;

  protected readonly systems = signal<ClientSystem[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  protected readonly drawer = signal<DrawerState | null>(null);
  protected readonly confirm = signal<ConfirmState | null>(null);
  protected readonly busy = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly fieldErrors = signal<Record<string, string>>({});

  protected readonly form = new FormGroup({
    code: new FormControl('', {
      nonNullable: true, validators: [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{2,64}$/)],
    }),
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    description: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(2000)] }),
    contact: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] }),
    rateLimitPerMin: new FormControl(60, {
      nonNullable: true, validators: [Validators.required, Validators.min(1), Validators.max(10000)],
    }),
  });

  ngOnInit(): void {
    this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.loadError.set(null);
    try {
      this.systems.set(await firstValueFrom(this.http.get<ClientSystem[]>(API)));
    } catch (e) {
      this.loadError.set(toProblem(e).detail);
    } finally {
      this.loading.set(false);
    }
  }

  protected openCreate(): void {
    this.form.reset({ code: '', name: '', description: '', contact: '', rateLimitPerMin: 60 });
    this.form.controls.code.enable();
    this.openDrawer({ mode: 'create' });
  }

  protected openEdit(s: ClientSystem): void {
    this.form.reset({
      code: s.code, name: s.name, description: s.description, contact: s.contact, rateLimitPerMin: s.rateLimitPerMin,
    });
    this.form.controls.code.disable();
    this.openDrawer({ mode: 'edit', system: s });
  }

  protected closeDrawer(): void {
    this.drawer.set(null);
  }

  protected async save(): Promise<void> {
    const state = this.drawer();
    if (!state || state.mode === 'secret' || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, name, description, contact, rateLimitPerMin } = this.form.getRawValue();
    await this.run(async () => {
      if (state.mode === 'create') {
        const r = await firstValueFrom(this.http.post<ClientSystemWithSecret>(API,
          { code, name, description, contact, rateLimitPerMin }));
        this.drawer.set({ mode: 'secret', system: r.system, secret: r.secret, reason: 'created' });
        this.toast.show(`Система ${r.system.code} подключена.`);
      } else {
        await firstValueFrom(this.http.put<ClientSystem>(`${API}/${state.system.id}`,
          { name, description, contact, rateLimitPerMin }));
        this.drawer.set(null);
        this.toast.show('Изменения сохранены.');
      }
      await this.load();
    });
  }

  protected askConfirm(system: ClientSystem, action: ConfirmState['action']): void {
    this.formError.set(null);
    this.confirm.set({ system, action });
  }

  protected async confirmAction(): Promise<void> {
    const c = this.confirm();
    if (!c) return;
    await this.run(async () => {
      if (c.action === 'block') {
        await firstValueFrom(this.http.post<ClientSystem>(`${API}/${c.system.id}/block`, null));
        this.toast.show(`Доступ системы ${c.system.code} отключён.`);
      } else {
        const r = await firstValueFrom(this.http.post<ClientSystemWithSecret>(`${API}/${c.system.id}/rotate-secret`, null));
        this.drawer.set({ mode: 'secret', system: r.system, secret: r.secret, reason: 'rotated' });
      }
      this.confirm.set(null);
      await this.load();
    });
  }

  protected async unblock(s: ClientSystem): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.http.post<ClientSystem>(`${API}/${s.id}/unblock`, null));
      this.toast.show(`Доступ системы ${s.code} включён.`);
      await this.load();
    });
  }

  protected curl(code: string, secret: string): string {
    return `curl -F file=@photo.jpg -H "X-Client-Id: ${code}" -H "X-Client-Secret: ${secret}" ${this.origin}/api/v1/check`;
  }

  protected async copy(text: string, what: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(text);
      this.toast.show(`${what} скопирован.`);
    } catch {
      this.toast.show('Не удалось скопировать — выделите текст и скопируйте вручную.');
    }
  }

  protected fieldInvalid(name: Field): boolean {
    const c = this.form.controls[name];
    return (c.invalid && c.touched) || !!this.fieldErrors()[name];
  }

  protected rateHint(): string {
    return this.fieldErrors()['rateLimitPerMin']
      || (this.fieldInvalid('rateLimitPerMin') ? 'Целое число от 1 до 10 000.'
        : 'Сверх лимита система получит ответ 429 и заголовок Retry-After.');
  }

  private openDrawer(state: DrawerState): void {
    this.formError.set(null);
    this.fieldErrors.set({});
    this.confirm.set(null);
    this.drawer.set(state);
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.formError.set(null);
    this.fieldErrors.set({});
    try {
      await action();
    } catch (e) {
      const p = toProblem(e);
      this.formError.set(p.detail);
      this.fieldErrors.set(p.fields ?? {});
    } finally {
      this.busy.set(false);
    }
  }
}
