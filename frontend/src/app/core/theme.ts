/** Тёмная тема дизайн-системы включается атрибутом data-theme; следуем системной настройке. */
export function followSystemTheme(): void {
  const media = window.matchMedia('(prefers-color-scheme: dark)');
  const apply = () => document.documentElement.setAttribute('data-theme', media.matches ? 'dark' : 'light');
  apply();
  media.addEventListener('change', apply);
}
