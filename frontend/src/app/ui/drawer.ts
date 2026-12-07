import {
  afterNextRender, ChangeDetectionStrategy, Component, effect, ElementRef, inject, Injector, input, output, viewChild,
} from '@angular/core';
import { Icon } from './icon';

let nextId = 0;

/**
 * Drawer дизайн-системы: правая панель 440 px (wide — 620 px), на телефоне — на всю ширину;
 * затемнение под ней, закрытие по Escape и кнопке «Закрыть». Одна primary-кнопка в футере.
 */
@Component({
  selector: 'app-drawer',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'open() && closed.emit()' },
  styles: `
    .layer { position: fixed; inset: 0; z-index: var(--z-drawer); display: flex; justify-content: flex-end; }
    .scrim { position: absolute; inset: 0; z-index: var(--z-scrim); }
    .drawer { position: relative; z-index: var(--z-drawer); height: 100%; }
    .drawer.wide { width: 620px; }
    .body { flex: 1; overflow-y: auto; }
    @media (max-width: 700px) { .drawer, .drawer.wide { width: 100%; } }
  `,
  template: `
    @if (open()) {
      <div class="layer">
        <div class="scrim" (click)="closed.emit()"></div>
        <section #panel class="drawer" [class.wide]="wide()" role="dialog" aria-modal="true" [attr.aria-labelledby]="titleId" tabindex="-1">
          <header>
            <h2 [id]="titleId">{{ title() }}</h2>
            <button type="button" class="btn btn-icon" aria-label="Закрыть" title="Закрыть" (click)="closed.emit()">
              <app-icon name="close" />
            </button>
          </header>
          <div class="body"><ng-content /></div>
          <footer><ng-content select="[drawer-footer]" /></footer>
        </section>
      </div>
    }`,
})
export class Drawer {
  readonly open = input(false);
  readonly title = input.required<string>();
  readonly wide = input(false);
  readonly closed = output<void>();

  protected readonly titleId = `drawer-title-${nextId++}`;
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly injector = inject(Injector);

  constructor() {
    // фокус в первое поле (или на саму панель) при открытии
    effect(() => {
      if (!this.open()) return;
      afterNextRender(() => {
        const el = this.panel()?.nativeElement;
        const first = el?.querySelector<HTMLElement>('input:not([disabled]), select, textarea, button.btn-primary');
        (first ?? el)?.focus();
      }, { injector: this.injector });
    });
  }
}
