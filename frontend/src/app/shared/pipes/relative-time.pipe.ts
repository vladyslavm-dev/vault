import { Pipe, PipeTransform } from '@angular/core';

const MINUTE = 60;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;
const WEEK = 7 * DAY;
const MONTH = 30 * DAY;

@Pipe({
  name: 'relativeTime',
  standalone: true,
})
export class RelativeTimePipe implements PipeTransform {
  transform(value: string | Date | null | undefined): string {
    if (!value) return '—';

    const date = typeof value === 'string' ? new Date(value) : value;
    const now = Date.now();
    const diffSeconds = Math.floor((now - date.getTime()) / 1000);

    if (diffSeconds < 0) return 'just now';
    if (diffSeconds < 30) return 'just now';
    if (diffSeconds < MINUTE) return `${diffSeconds}s ago`;
    if (diffSeconds < HOUR) {
      const minutes = Math.floor(diffSeconds / MINUTE);
      return `${minutes} minute${minutes > 1 ? 's' : ''} ago`;
    }
    if (diffSeconds < DAY) {
      const hours = Math.floor(diffSeconds / HOUR);
      return `${hours} hour${hours > 1 ? 's' : ''} ago`;
    }
    if (diffSeconds < WEEK) {
      const days = Math.floor(diffSeconds / DAY);
      return `${days} day${days > 1 ? 's' : ''} ago`;
    }
    if (diffSeconds < MONTH) {
      const weeks = Math.floor(diffSeconds / WEEK);
      return `${weeks} week${weeks > 1 ? 's' : ''} ago`;
    }

    const months = Math.floor(diffSeconds / MONTH);
    return `${months} month${months > 1 ? 's' : ''} ago`;
  }
}
