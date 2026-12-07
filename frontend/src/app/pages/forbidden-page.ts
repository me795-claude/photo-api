import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Icon } from '../ui/icon';

@Component({
  selector: 'app-forbidden-page',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="banner warn page-narrow">
      <app-icon name="lock" [size]="18" />
      <div>Раздел недоступен для роли «Наблюдатель». Управлять пользователями и системами может администратор сервиса.
        Вернуться к <a routerLink="/check">проверке фото</a>.</div>
    </div>`,
})
export class ForbiddenPage {}
