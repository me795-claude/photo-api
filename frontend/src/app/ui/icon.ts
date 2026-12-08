import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type IconName =
  | 'camera' | 'users' | 'login' | 'logout' | 'plus' | 'copy' | 'close' | 'info' | 'alert' | 'check' | 'key' | 'lock' | 'edit'
  | 'plug' | 'history' | 'download' | 'refresh' | 'image';

/**
 * Линейные иконки по правилам дизайн-системы: viewBox 24, stroke 1.8, currentColor.
 * Декоративные (aria-hidden); у кнопки без текста подпись задаёт сама кнопка (aria-label).
 */
@Component({
  selector: 'app-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[style.width.px]': 'size()', '[style.height.px]': 'size()' },
  styles: `:host { display: inline-block; flex: none; } svg { width: 100%; height: 100%; display: block; }`,
  template: `
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
      @switch (name()) {
        @case ('camera') { <path d="M4 8h3l2-3h6l2 3h3v11H4z"/><circle cx="12" cy="13" r="3.5"/> }
        @case ('users') { <circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c.8-3.5 3.4-5.5 6.5-5.5s5.7 2 6.5 5.5M16 4.5a3.5 3.5 0 0 1 0 7M18 14.8c1.8.8 3 2.6 3.5 5.2"/> }
        @case ('login') { <path d="M14 4h5v16h-5M10 8l4 4-4 4M14 12H3"/> }
        @case ('logout') { <path d="M10 4H5v16h5M14 8l4 4-4 4M18 12H8"/> }
        @case ('plus') { <path d="M12 5v14M5 12h14"/> }
        @case ('copy') { <rect x="8" y="8" width="12" height="12" rx="1.5"/><path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"/> }
        @case ('close') { <path d="M6 6l12 12M18 6L6 18"/> }
        @case ('info') { <circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/> }
        @case ('alert') { <path d="M12 3l9.5 17h-19z"/><path d="M12 10v4M12 17h.01"/> }
        @case ('check') { <path d="M5 12.5l4.5 4.5L19 7"/> }
        @case ('key') { <circle cx="8" cy="15" r="4"/><path d="M11 12l8-8M16 7l2 2M14 9l2 2"/> }
        @case ('lock') { <rect x="5" y="11" width="14" height="9" rx="1.5"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/> }
        @case ('plug') { <path d="M9 3v5M15 3v5M6 8h12v3a6 6 0 0 1-12 0zM12 17v4"/> }
        @case ('history') { <path d="M3.5 12a8.5 8.5 0 1 0 2.5-6M3 4v4h4"/><path d="M12 7.5V12l3 2"/> }
        @case ('download') { <path d="M12 4v11M7 10.5l5 5 5-5M5 20h14"/> }
        @case ('refresh') { <path d="M20 11a8 8 0 0 0-14.5-4.5M4 4v3.5h3.5M4 13a8 8 0 0 0 14.5 4.5M20 20v-3.5h-3.5"/> }
        @case ('image') { <rect x="3.5" y="4.5" width="17" height="15" rx="1.5"/><circle cx="9" cy="10" r="1.8"/><path d="M20 16l-5-5-8 8.5"/> }
        @case ('edit') { <path d="M4 20h4L19 9l-4-4L4 16z"/><path d="M13 7l4 4"/> }
      }
    </svg>`,
})
export class Icon {
  readonly name = input.required<IconName>();
  readonly size = input(16);
}
