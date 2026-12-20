/** Splits text around the first match of a quote, tolerant of the same differences the backend tolerates. */
export function highlight(
  text: string,
  quote: string,
): { before: string; match: string; after: string } | null {
  const words = quote.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0 || quote.trim().length < 3) return null;
  const esc = (w: string) =>
    w
      .replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
      .replace(/['’ʼ‘`]/g, "['’ʼ‘`]")
      .replace(/[-–—]/g, '[-–—]')
      .replace(/["«»“”„]/g, '["«»“”„]');
  const re = new RegExp(words.map(esc).join('[\\s\\u00AD-]+'), 'iu');
  const m = re.exec(text);
  if (!m) return null;
  return { before: text.slice(0, m.index), match: m[0], after: text.slice(m.index + m[0].length) };
}
