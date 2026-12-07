import { ChangeDetectionStrategy, Component, inject, Injectable, signal } from '@angular/core';

/** Короткие уведомления о выполненном действии (toast, автоскрытие через 3,8 с). */
@Injectable({ providedIn: 'root' })
export class ToastService {
  readonly message = signal<string | null>(null);
  private timer?: ReturnType<typeof setTimeout>;

  show(message: string): void {
    clearTimeout(this.timer);
    this.message.set(message);
    this.timer = setTimeout(() => this.message.set(null), 3800);
  }
}

@Component({
  selector: 'app-toast',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .wrap { position: fixed; left: 0; right: 0; bottom: 24px; display: flex; justify-content: center; z-index: var(--z-toast); pointer-events: none; }
    .toast { pointer-events: auto; }
  `,
  template: `
    <div class="wrap" role="status" aria-live="polite">
      @if (toast.message(); as m) { <div class="toast">{{ m }}</div> }
    </div>`,
})
export class Toast {
  protected readonly toast = inject(ToastService);
}
