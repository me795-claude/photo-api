import { ChangeDetectionStrategy, Component } from '@angular/core';
import { Icon } from '../ui/icon';

/** Открытая страница проверки фото. Загрузка и результат подключаются на этапе 2 (ТЗ, 13). */
@Component({
  selector: 'app-check-page',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="col">
      <div class="banner info">
        <app-icon name="info" [size]="18" />
        <div>Проверка фото подключается на следующем этапе разработки. Здесь можно будет загрузить фото и получить результат по 9 требованиям — в виде списка и JSON.</div>
      </div>
      <section class="panel">
        <h3>Требования к фото</h3>
        <ul class="checks">
          @for (t of requirements; track t) { <li class="okk">{{ t }}</li> }
        </ul>
      </section>
    </div>`,
})
export class CheckPage {
  protected readonly requirements = [
    'Формат 3,5×4,5, лицо занимает 70–80 % кадра',
    'Резкое изображение без шумов и артефактов',
    'Цветное фото, ровное освещение без пересвета и теней',
    'Однотонный светлый фон без посторонних предметов',
    'Без головного убора (кроме религиозных, лицо открыто)',
    'Голова прямо, анфас, без наклона и поворота',
    'Взгляд в камеру, нейтральное выражение, рот закрыт',
    'Лицо и глаза открыты, волосы не закрывают глаза',
    'Без тёмных стёкол и бликов, оправа не закрывает глаза',
  ];
}
