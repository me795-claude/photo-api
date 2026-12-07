import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { formatDateTime } from './core/format';

describe('App', () => {
  it('создаётся', async () => {
    await TestBed.configureTestingModule({ imports: [App], providers: [provideRouter([])] }).compileComponents();
    expect(TestBed.createComponent(App).componentInstance).toBeTruthy();
  });

  it('форматирует дату как дд.мм.гггг чч:мм', () => {
    expect(formatDateTime(null)).toBe('—');
    expect(formatDateTime('2026-12-07T08:05:00Z')).toMatch(/^\d{2}\.\d{2}\.2026 \d{2}:\d{2}$/);
  });
});
