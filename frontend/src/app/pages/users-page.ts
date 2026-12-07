import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { Role, ROLE_TITLES, User, UserWithPassword } from '../core/api.types';
import { AuthService } from '../core/auth.service';
import { formatDateTime, formatTime } from '../core/format';
import { toProblem } from '../core/problem';
import { Drawer } from '../ui/drawer';
import { Icon } from '../ui/icon';
import { ToastService } from '../ui/toast';

type DrawerState =
  | { mode: 'create' }
  | { mode: 'edit'; user: User }
  | { mode: 'password'; user: User; password: string; reason: 'created' | 'reset' };

type ConfirmState = { user: User; action: 'block' | 'reset' };

const API = '/api/admin/users';

/** Пользователи веб-интерфейса: список, создание с временным паролем, роль, блокировка, сброс пароля. */
@Component({
  selector: 'app-users-page',
  imports: [ReactiveFormsModule, Drawer, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './users-page.html',
})
export class UsersPage implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly toast = inject(ToastService);
  protected readonly auth = inject(AuthService);

  protected readonly roles = Object.entries(ROLE_TITLES) as [Role, string][];
  protected readonly roleTitle = ROLE_TITLES;
  protected readonly formatDateTime = formatDateTime;

  protected readonly users = signal<User[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);

  protected readonly drawer = signal<DrawerState | null>(null);
  protected readonly confirm = signal<ConfirmState | null>(null);
  protected readonly busy = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly fieldErrors = signal<Record<string, string>>({});

  protected readonly form = new FormGroup({
    login: new FormControl('', {
      nonNullable: true, validators: [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{3,64}$/)],
    }),
    fullName: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    role: new FormControl<Role>('VIEWER', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.loadError.set(null);
    try {
      this.users.set(await firstValueFrom(this.http.get<User[]>(API)));
    } catch (e) {
      this.loadError.set(toProblem(e).detail);
    } finally {
      this.loading.set(false);
    }
  }

  protected status(u: User): { cls: string; text: string } {
    if (!u.active) return { cls: 'draft', text: 'Заблокирован' };
    if (u.lockedUntil && new Date(u.lockedUntil) > new Date()) {
      return { cls: 'danger', text: `Вход закрыт до ${formatTime(u.lockedUntil)}` };
    }
    if (u.mustChangePassword) return { cls: 'pending', text: 'Ждёт смены пароля' };
    return { cls: 'ok', text: 'Активен' };
  }

  protected isMe(u: User): boolean {
    return u.id === this.auth.user()?.id;
  }

  protected openCreate(): void {
    this.form.reset({ login: '', fullName: '', role: 'VIEWER' });
    this.form.controls.login.enable();
    this.openDrawer({ mode: 'create' });
  }

  protected openEdit(user: User): void {
    this.form.reset({ login: user.login, fullName: user.fullName, role: user.role });
    this.form.controls.login.disable();
    this.openDrawer({ mode: 'edit', user });
  }

  protected closeDrawer(): void {
    this.drawer.set(null);
  }

  protected async save(): Promise<void> {
    const state = this.drawer();
    if (!state || state.mode === 'password' || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { login, fullName, role } = this.form.getRawValue();
    await this.run(async () => {
      if (state.mode === 'create') {
        const r = await firstValueFrom(this.http.post<UserWithPassword>(API, { login, fullName, role }));
        this.drawer.set({ mode: 'password', user: r.user, password: r.temporaryPassword, reason: 'created' });
        this.toast.show(`Пользователь ${r.user.login} создан.`);
      } else {
        await firstValueFrom(this.http.put<User>(`${API}/${state.user.id}`, { fullName, role }));
        this.drawer.set(null);
        this.toast.show('Изменения сохранены.');
      }
      await this.load();
    });
  }

  protected askConfirm(user: User, action: ConfirmState['action']): void {
    this.formError.set(null);
    this.confirm.set({ user, action });
  }

  protected async confirmAction(): Promise<void> {
    const c = this.confirm();
    if (!c) return;
    await this.run(async () => {
      if (c.action === 'block') {
        await firstValueFrom(this.http.post<User>(`${API}/${c.user.id}/block`, null));
        this.toast.show(`Пользователь ${c.user.login} заблокирован.`);
      } else {
        const r = await firstValueFrom(this.http.post<UserWithPassword>(`${API}/${c.user.id}/reset-password`, null));
        this.drawer.set({ mode: 'password', user: r.user, password: r.temporaryPassword, reason: 'reset' });
      }
      this.confirm.set(null);
      await this.load();
    });
  }

  protected async unblock(user: User): Promise<void> {
    await this.run(async () => {
      await firstValueFrom(this.http.post<User>(`${API}/${user.id}/unblock`, null));
      this.toast.show(`Пользователь ${user.login} разблокирован.`);
      await this.load();
    });
  }

  protected async copy(text: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(text);
      this.toast.show('Пароль скопирован.');
    } catch {
      this.toast.show('Не удалось скопировать — выделите пароль и скопируйте вручную.');
    }
  }

  protected fieldInvalid(name: 'login' | 'fullName'): boolean {
    const c = this.form.controls[name];
    return (c.invalid && c.touched) || !!this.fieldErrors()[name];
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
