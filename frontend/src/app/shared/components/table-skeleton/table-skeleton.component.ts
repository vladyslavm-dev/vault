import { Component, input } from '@angular/core';

@Component({
  selector: 'app-table-skeleton',
  standalone: true,
  template: `
    <div class="skeleton-table">
      @for (row of rows; track $index) {
        <div class="skeleton-row">
          @for (col of cols; track $index) {
            <div class="skeleton-cell" [style.width]="col + '%'">
              <div class="skeleton-bar"></div>
            </div>
          }
        </div>
      }
    </div>
  `,
  styles: [`
    .skeleton-table {
      padding: 8px 0;
    }

    .skeleton-row {
      display: flex;
      gap: 16px;
      padding: 14px 24px;
      border-bottom: 1px solid var(--vault-border, rgba(255, 255, 255, 0.05));
    }

    .skeleton-cell {
      flex-shrink: 0;
    }

    .skeleton-bar {
      height: 14px;
      border-radius: 4px;
      background: linear-gradient(
        90deg,
        rgba(255, 255, 255, 0.04) 25%,
        rgba(255, 255, 255, 0.08) 50%,
        rgba(255, 255, 255, 0.04) 75%
      );
      background-size: 200% 100%;
      animation: shimmer 1.5s infinite;
    }

    @keyframes shimmer {
      0% { background-position: 200% 0; }
      100% { background-position: -200% 0; }
    }
  `],
})
export class TableSkeletonComponent {
  readonly columnWidths = input<number[]>([20, 15, 12, 15, 20, 10]);
  readonly rowCount = input(5);

  get cols(): number[] { return this.columnWidths(); }
  get rows(): number[] { return Array(this.rowCount()); }
}
