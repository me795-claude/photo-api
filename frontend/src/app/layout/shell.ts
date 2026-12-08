import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { Icon, IconName } from '../ui/icon';
import { Toast, ToastService } from '../ui/toast';

interface NavItem {
  path: string;
  title: string;
  icon: IconName;
  /** admin — только ADMIN; auth — любой вошедший пользователь. */
  access?: 'admin' | 'auth';
}

const NAV: NavItem[] = [
  { path: '/check', title: 'Проверка фото', icon: 'camera' },
  { path: '/history', title: 'История запросов', icon: 'history', access: 'auth' },
  { path: '/admin/systems', title: 'Системы', icon: 'plug', access: 'admin' },
  { path: '/admin/users', title: 'Пользователи', icon: 'users', access: 'admin' },
];

/** Каркас страницы (AppShell): шапка, боковое меню, подзаголовок с H1, контент, футер. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, Toast],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell.html',
  styleUrl: './shell.css',
})
export class Shell {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(ToastService);

  /** Заголовок и хлебные крошки — из data маршрута. */
  private readonly data = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => {
        let r = this.route.snapshot;
        while (r.firstChild) r = r.firstChild;
        return r.data as { title?: string; crumb?: string };
      }),
    ),
    { initialValue: {} as { title?: string; crumb?: string } },
  );
  protected readonly title = computed(() => this.data().title ?? '');
  protected readonly crumb = computed(() => this.data().crumb ?? '');

  protected readonly nav = computed(() => NAV.filter((i) =>
    !i.access || (i.access === 'admin' ? this.auth.isAdmin() : !!this.auth.user())));
  protected readonly initials = computed(() => {
    const u = this.auth.user();
    if (!u) return '';
    const parts = (u.fullName || u.login).split(/\s+/).filter(Boolean);
    return parts.slice(0, 2).map((p) => p[0].toUpperCase()).join('');
  });

  protected async logout(): Promise<void> {
    await this.auth.logout();
    this.toast.show('Вы вышли из системы.');
    this.router.navigate(['/check']);
  }
}
