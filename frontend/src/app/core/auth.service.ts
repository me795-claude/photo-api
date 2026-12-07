import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CurrentUser } from './api.types';

/** Текущий пользователь веб-интерфейса (серверная сессия + CSRF-cookie). */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);

  readonly user = signal<CurrentUser | null>(null);
  readonly isAdmin = computed(() => this.user()?.role === 'ADMIN');

  /** При старте приложения: узнать, есть ли сессия. Ответ также выдаёт cookie XSRF-TOKEN. */
  async init(): Promise<void> {
    try {
      this.user.set(await firstValueFrom(this.http.get<CurrentUser>('/api/auth/me')));
    } catch {
      this.user.set(null);
    }
  }

  async login(login: string, password: string): Promise<CurrentUser> {
    const user = await firstValueFrom(this.http.post<CurrentUser>('/api/auth/login', { login, password }));
    this.user.set(user);
    return user;
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<CurrentUser> {
    const user = await firstValueFrom(
      this.http.post<CurrentUser>('/api/auth/change-password', { currentPassword, newPassword }));
    this.user.set(user);
    return user;
  }

  async logout(): Promise<void> {
    try {
      await firstValueFrom(this.http.post('/api/auth/logout', null));
    } finally {
      this.user.set(null);
    }
  }

  /** Сессия закончилась на сервере (истекла или пользователь заблокирован). */
  clear(): void {
    this.user.set(null);
  }
}
