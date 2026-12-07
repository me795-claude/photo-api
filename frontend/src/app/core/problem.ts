import { HttpErrorResponse } from '@angular/common/http';
import { Problem } from './api.types';

/** Приводит ошибку HTTP к Problem с понятным текстом для пользователя. */
export function toProblem(err: unknown): Problem {
  if (err instanceof HttpErrorResponse) {
    const body = err.error;
    if (body && typeof body === 'object' && 'detail' in body) {
      return { status: err.status, code: body.code ?? 'ERROR', detail: body.detail, fields: body.fields };
    }
    if (err.status === 0) {
      return { status: 0, code: 'NETWORK', detail: 'Сервис недоступен. Проверьте подключение к сети и повторите попытку.' };
    }
    return { status: err.status, code: 'HTTP_' + err.status, detail: `Сервис ответил ошибкой ${err.status}. Повторите попытку позже.` };
  }
  return { status: 0, code: 'UNKNOWN', detail: 'Непредвиденная ошибка. Обновите страницу.' };
}
