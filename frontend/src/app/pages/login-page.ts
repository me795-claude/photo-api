import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { toProblem } from '../core/problem';
import { Icon } from '../ui/icon';

@Component({
  selector: 'app-login-page',
  imports: [ReactiveFormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="col page-narrow">
      @if (reason() === 'session' && !error()) {
        <div class="banner warn">
          <app-icon name="alert" [size]="18" />
          <div>Сессия завершена. Войдите снова, чтобы продолжить работу.</div>
        </div>
      }
      <form class="panel form-grid" [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <h3>Вход для администраторов сервиса</h3>
        @if (error()) {
          <div class="banner danger" role="alert"><app-icon name="alert" [size]="18" /><div>{{ error() }}</div></div>
        }
        <div class="field">
          <label for="login">Логин</label>
          <input id="login" class="input" formControlName="login" autocomplete="username" />
        </div>
        <div class="field">
          <label for="password">Пароль</label>
          <input id="password" class="input" type="password" formControlName="password" autocomplete="current-password" />
        </div>
        <div class="page-actions">
          <button class="btn btn-primary" type="submit" [disabled]="busy() || form.invalid">Войти</button>
        </div>
      </form>
      <p class="hint">Проверить фото можно без входа — на странице <a routerLink="/check">«Проверка фото»</a>.</p>
    </div>`,
})
export class LoginPage {
  readonly returnUrl = input<string>();
  readonly reason = input<string>();

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = new FormGroup({
    login: new FormControl('', { nonNullable: true, validators: Validators.required }),
    password: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const { login, password } = this.form.getRawValue();
      const user = await this.auth.login(login, password);
      const target = user.mustChangePassword ? '/change-password' : (this.returnUrl() || '/admin/users');
      await this.router.navigateByUrl(target);
    } catch (e) {
      this.error.set(toProblem(e).detail);
      this.form.controls.password.reset();
    } finally {
      this.busy.set(false);
    }
  }
}
