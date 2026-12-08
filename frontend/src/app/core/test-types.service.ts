import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { TestTypeInfo } from './api.types';

/** Справочник 9 требований (названия пунктов для истории и карточки); загружается один раз. */
@Injectable({ providedIn: 'root' })
export class TestTypesService {
  private readonly http = inject(HttpClient);
  private requested = false;

  readonly list = signal<TestTypeInfo[]>([]);
  private readonly titles = computed(() => new Map(this.list().map((t) => [t.test_type, t.title])));

  load(): void {
    if (this.requested) return;
    this.requested = true;
    this.http.get<TestTypeInfo[]>('/api/public/test-types').subscribe({
      next: (t) => this.list.set(t),
      error: () => (this.requested = false),
    });
  }

  title(code: string): string {
    return this.titles().get(code) ?? code;
  }
}
