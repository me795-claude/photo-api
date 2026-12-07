import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Role } from './api.types';
import { AuthService } from './auth.service';

/** Нужен вход; пока не сменён временный пароль — только страница смены пароля. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const user = auth.user();
  if (!user) {
    return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
  }
  return user.mustChangePassword ? router.createUrlTree(['/change-password']) : true;
};

/** Страница смены пароля: нужен только вход. */
export const sessionGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.user() ? true : inject(Router).createUrlTree(['/login']);
};

/** Раздел доступен только указанной роли; иначе — страница с объяснением. */
export function roleGuard(role: Role): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    return auth.user()?.role === role ? true : inject(Router).createUrlTree(['/forbidden']);
  };
}
