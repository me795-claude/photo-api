import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

/** Реакция на окончание сессии и требование сменить временный пароль. */
export const apiInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return next(req).pipe(
    catchError((err: unknown) => {
      if (err instanceof HttpErrorResponse && !req.url.startsWith('/api/auth/')) {
        if (err.status === 401 && auth.user()) {
          auth.clear();
          router.navigate(['/login'], { queryParams: { returnUrl: router.url, reason: 'session' } });
        } else if (err.status === 403 && err.error?.code === 'PASSWORD_CHANGE_REQUIRED') {
          router.navigate(['/change-password']);
        }
      }
      return throwError(() => err);
    }),
  );
};
