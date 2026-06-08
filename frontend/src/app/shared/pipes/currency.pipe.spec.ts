import { CurrencyPipe } from './currency.pipe';

describe('CurrencyPipe', () => {
  let pipe: CurrencyPipe;

  beforeEach(() => {
    pipe = new CurrencyPipe();
  });

  it('formats a positive number as German locale EUR', () => {
    const result = pipe.transform(1234.56);
    expect(result).toContain('1.234,56');
    expect(result).toContain('\u20AC');
  });

  it('formats zero as 0,00 EUR', () => {
    const result = pipe.transform(0);
    expect(result).toContain('0,00');
  });

  it('returns dash for null input', () => {
    expect(pipe.transform(null)).toBe('\u2014');
  });

  it('returns dash for undefined input', () => {
    expect(pipe.transform(undefined)).toBe('\u2014');
  });

  it('formats large numbers with thousands separator', () => {
    const result = pipe.transform(1000000);
    expect(result).toContain('1.000.000,00');
  });
});
