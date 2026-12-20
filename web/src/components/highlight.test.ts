import { highlight } from './highlight';

describe('highlight', () => {
  it('finds a quote across line breaks, apostrophe and dash variants', () => {
    const text = 'Запам’ятай!\nНаголос — це сильніше\nвимовляння складу.';
    const r = highlight(text, "Запам'ятай! Наголос - це сильніше вимовляння");
    expect(r?.before).toBe('');
    expect(r?.match).toBe('Запам’ятай!\nНаголос — це сильніше\nвимовляння');
    expect(r?.after).toBe(' складу.');
  });

  it('returns null when absent or too short', () => {
    expect(highlight('текст', 'інший')).toBeNull();
    expect(highlight('текст', ' ')).toBeNull();
  });
});
