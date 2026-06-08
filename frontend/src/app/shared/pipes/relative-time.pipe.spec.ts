import { RelativeTimePipe } from './relative-time.pipe';

describe('RelativeTimePipe', () => {
  let pipe: RelativeTimePipe;

  beforeEach(() => {
    pipe = new RelativeTimePipe();
  });

  it('returns dash for null', () => {
    expect(pipe.transform(null)).toBe('\u2014');
  });

  it('returns dash for undefined', () => {
    expect(pipe.transform(undefined)).toBe('\u2014');
  });

  it('returns "just now" for timestamps less than 30 seconds ago', () => {
    const recent = new Date(Date.now() - 10 * 1000).toISOString();
    expect(pipe.transform(recent)).toBe('just now');
  });

  it('returns seconds for timestamps less than a minute ago', () => {
    const date = new Date(Date.now() - 45 * 1000).toISOString();
    expect(pipe.transform(date)).toBe('45s ago');
  });

  it('returns "1 minute ago" for 60-119 seconds', () => {
    const date = new Date(Date.now() - 90 * 1000).toISOString();
    expect(pipe.transform(date)).toBe('1 minute ago');
  });

  it('returns plural minutes', () => {
    const date = new Date(Date.now() - 5 * 60 * 1000).toISOString();
    expect(pipe.transform(date)).toBe('5 minutes ago');
  });

  it('returns hours for timestamps over an hour ago', () => {
    const date = new Date(Date.now() - 3 * 60 * 60 * 1000).toISOString();
    expect(pipe.transform(date)).toBe('3 hours ago');
  });

  it('returns days for timestamps over a day ago', () => {
    const date = new Date(Date.now() - 2 * 24 * 60 * 60 * 1000).toISOString();
    expect(pipe.transform(date)).toBe('2 days ago');
  });

  it('accepts Date objects', () => {
    const date = new Date(Date.now() - 10 * 1000);
    expect(pipe.transform(date)).toBe('just now');
  });

  it('returns "just now" for future timestamps', () => {
    const future = new Date(Date.now() + 60 * 1000).toISOString();
    expect(pipe.transform(future)).toBe('just now');
  });
});
