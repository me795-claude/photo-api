import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { toProblem } from '../core/problem';
import { Icon } from '../ui/icon';
import { ToastService } from '../ui/toast';

const MIN_LENGTH = 10;

function lettersAndDigits(c: AbstractControl): ValidationErrors | null {
  const v = String(c.value ?? '');
  return v && !(/\p{L}/u.test(v) && /\d/.test(v)) ? { lettersAndDigits: true } : null;
}

function sameAsNew(group: AbstractControl): ValidationErrors | null {
  const g = group as FormGroup;
  const repeat = g.get('repeat')!;
  return repeat.value && repeat.value !== g.get('newPassword')!.value ? { mismatch: true } : null;
}

/** Смена пароля; обязательна при первом входе с временным паролем (ТЗ, 5.2). */
@Component({
  selector: 'app-change-password-page',
  imports: [ReactiveFormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="col page-narrow">
      @if (auth.user()?.mustChangePassword) {
        <div class="banner info">
          <app-icon name="key" [size]="18" />
          <div>Вы вошли с временным паролем. Остальные разделы откроются после того, как вы зададите постоянный пароль.</div>
        </div>
      }
      <form class="panel form-grid" [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <h3>Новый пароль</h3>
        @if (error()) {
          <div class="banner danger" role="alert"><app-icon name="alert" [size]="18" /><div>{{ error() }}</div></div>
        }
        <div class="field">
          <label for="current">Текущий пароль <span class="req">*</span></label>
          <input id="current" class="input" type="password" formControlName="currentPassword" autocomplete="current-password" />
        </div>
        <div class="field">
          <label for="new">Новый пароль <span class="req">*</span></label>
          <input id="new" class="input" type="password" formControlName="newPassword" autocomplete="new-password"
                 [class.is-error]="showError('newPassword')" aria-describedby="new-hint" />
          <span id="new-hint" class="hint" [class.err]="showError('newPassword')">
            Не короче {{ minLength }} символов, буквы и цифры, не совпадает с логином.
          </span>
        </div>
        <div class="field">
          <label for="repeat">Повторите новый пароль <span class="req">*</span></label>
          <input id="repeat" class="input" type="password" formControlName="repeat" autocomplete="new-password"
                 [class.is-error]="form.hasError('mismatch') && form.controls.repeat.touched" />
          @if (form.hasError('mismatch') && form.controls.repeat.touched) {
            <span class="hint err">Пароли не совпадают.</span>
          }
        </div>
        <div class="page-actions">
          <button class="btn btn-primary" type="submit" [disabled]="busy() || form.invalid">Сменить пароль</button>
        </div>
      </form>
    </div>`,
})
export class ChangePasswordPage {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  protected readonly minLength = MIN_LENGTH;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = new FormGroup({
    currentPassword: new FormControl('', { nonNullable: true, validators: Validators.required }),
    newPassword: new FormControl('', {
      nonNullable: true, validators: [Validators.required, Validators.minLength(MIN_LENGTH), lettersAndDigits],
    }),
    repeat: new FormControl('', { nonNullable: true, validators: Validators.required }),
  }, { validators: sameAsNew });

  protected showError(name: 'newPassword'): boolean {
    const c = this.form.controls[name];
    return c.invalid && c.touched;
  }

  protected async submit(): Promise<void> {
    if (this.form.invalid) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const { currentPassword, newPassword } = this.form.getRawValue();
      const user = await this.auth.changePassword(currentPassword, newPassword);
      this.toast.show('Пароль изменён.');
      await this.router.navigateByUrl(user.role === 'ADMIN' ? '/admin/users' : '/check');
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
