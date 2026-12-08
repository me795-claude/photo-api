import { periodBounds } from './history-page';

describe('periodBounds', () => {
  const now = new Date(2026, 11, 8, 15, 30); // 08.12.2026 15:30 по местному времени

  it('считает «сегодня» и «7 дней» от начала местных суток', () => {
    expect(periodBounds({ period: 'today', from: '', to: '' }, now)).toEqual([new Date(2026, 11, 8), null]);
    expect(periodBounds({ period: '7d', from: '', to: '' }, now)).toEqual([new Date(2026, 11, 2), null]);
    expect(periodBounds({ period: '30d', from: '', to: '' }, now)).toEqual([new Date(2026, 10, 9), null]);
  });

  it('включает последний день своего периода целиком', () => {
    expect(periodBounds({ period: 'custom', from: '2026-11-30', to: '2026-12-01' }, now))
      .toEqual([new Date(2026, 10, 30), new Date(2026, 11, 2)]);
  });

  it('без ограничений для «всего времени» и незаполненных дат', () => {
    expect(periodBounds({ period: 'all', from: '', to: '' }, now)).toEqual([null, null]);
    expect(periodBounds({ period: 'custom', from: '', to: '' }, now)).toEqual([null, null]);
  });
});
