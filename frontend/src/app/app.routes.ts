import { Routes } from '@angular/router';
import { authGuard, roleGuard, sessionGuard } from './core/guards';
import { Shell } from './layout/shell';

export const routes: Routes = [
  {
    path: '',
    component: Shell,
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'check' },
      {
        path: 'check',
        title: 'Проверка фото на пропуск',
        data: { title: 'Проверка фото', crumb: 'Открытый доступ' },
        loadComponent: () => import('./pages/check-page').then((m) => m.CheckPage),
      },
      {
        path: 'login',
        title: 'Вход — Проверка фото на пропуск',
        data: { title: 'Вход' },
        loadComponent: () => import('./pages/login-page').then((m) => m.LoginPage),
      },
      {
        path: 'change-password',
        title: 'Смена пароля — Проверка фото на пропуск',
        data: { title: 'Смена пароля' },
        canActivate: [sessionGuard],
        loadComponent: () => import('./pages/change-password-page').then((m) => m.ChangePasswordPage),
      },
      {
        path: 'history',
        title: 'История запросов — Проверка фото на пропуск',
        data: { title: 'История запросов', crumb: 'Журнал' },
        canActivate: [authGuard],
        loadComponent: () => import('./pages/history-page').then((m) => m.HistoryPage),
      },
      {
        path: 'admin/systems',
        title: 'Системы — Проверка фото на пропуск',
        data: { title: 'Подключённые системы', crumb: 'Администрирование' },
        canActivate: [authGuard, roleGuard('ADMIN')],
        loadComponent: () => import('./pages/systems-page').then((m) => m.SystemsPage),
      },
      {
        path: 'admin/users',
        title: 'Пользователи — Проверка фото на пропуск',
        data: { title: 'Пользователи', crumb: 'Администрирование' },
        canActivate: [authGuard, roleGuard('ADMIN')],
        loadComponent: () => import('./pages/users-page').then((m) => m.UsersPage),
      },
      {
        path: 'forbidden',
        title: 'Нет доступа — Проверка фото на пропуск',
        data: { title: 'Нет доступа' },
        loadComponent: () => import('./pages/forbidden-page').then((m) => m.ForbiddenPage),
      },
      { path: '**', redirectTo: 'check' },
    ],
  },
];
