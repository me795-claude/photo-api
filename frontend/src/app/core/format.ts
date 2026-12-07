const dateTime = new Intl.DateTimeFormat('ru-RU', {
  day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
});
const time = new Intl.DateTimeFormat('ru-RU', { hour: '2-digit', minute: '2-digit' });

/** дд.мм.гггг чч:мм — формат дат в журналах и карточках по дизайн-системе. */
export function formatDateTime(iso: string | null | undefined): string {
  return iso ? dateTime.format(new Date(iso)).replace(',', '') : '—';
}

export function formatTime(iso: string): string {
  return time.format(new Date(iso));
}
