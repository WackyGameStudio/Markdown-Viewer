export interface ReaderSettings {
  theme: 'dark' | 'light'; width: number; fontSize: number; lineHeight: number;
  extended: boolean; wrapCode: boolean; autoRefresh: boolean; sidebar: boolean; toc: boolean;
  encoding: 'auto' | 'utf-8' | 'utf-16le' | 'utf-16be' | 'cp949';
}

export function readStored<T>(key: string, fallback: T): T {
  try { return JSON.parse(localStorage.getItem(key) || 'null') ?? fallback; } catch { return fallback; }
}

export function saveStored(key: string, value: unknown) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Reading still works when storage is unavailable. */ }
}

export function loadSettings(): ReaderSettings {
  const defaults: ReaderSettings = { theme: 'dark', width: 850, fontSize: 16, lineHeight: 1.75, extended: false, wrapCode: false, autoRefresh: true, sidebar: true, toc: true, encoding: 'auto' };
  const stored = readStored<Partial<ReaderSettings>>('mdv_reader_settings', {});
  const settings = { ...defaults, ...stored };
  const bounded = (value: unknown, fallback: number, min: number, max: number) => typeof value === 'number' && Number.isFinite(value) ? Math.min(max, Math.max(min, value)) : fallback;
  settings.width = bounded(stored.width ?? readStored('mdv_viewport_width', 850), 850, 600, 1600);
  settings.fontSize = bounded(settings.fontSize, 16, 12, 28);
  settings.lineHeight = bounded(settings.lineHeight, 1.75, 1.3, 2.4);
  settings.theme = settings.theme === 'light' ? 'light' : 'dark';
  for (const key of ['extended', 'wrapCode', 'autoRefresh', 'sidebar', 'toc'] as const) if (typeof settings[key] !== 'boolean') settings[key] = defaults[key];
  if (!['auto', 'utf-8', 'utf-16le', 'utf-16be', 'cp949'].includes(settings.encoding)) settings.encoding = 'auto';
  return settings;
}

export function findTextRanges(root: HTMLElement, query: string, limit = 2000): Range[] {
  if (!query.trim()) return [];
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, { acceptNode(node) {
    return node.parentElement?.closest('button,script,style,[aria-hidden="true"],.katex-mathml') ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
  } });
  const parts: { node: Text; start: number; end: number }[] = [];
  let text = '';
  let previousBlock: Element | null = null;
  for (let current = walker.nextNode(); current; current = walker.nextNode()) {
    const block = current.parentElement?.closest('p,li,pre,h1,h2,h3,h4,h5,h6,td,th,dt,dd,summary') || null;
    if (block !== previousBlock && text) text += '\n';
    previousBlock = block;
    parts.push({ node: current as Text, start: text.length, end: text.length + (current.textContent?.length || 0) });
    text += current.textContent || '';
  }
  const needle = query.toLowerCase();
  const haystack = text.toLowerCase();
  const ranges: Range[] = [];
  let offset = 0;
  while (ranges.length < limit) {
    const start = haystack.indexOf(needle, offset);
    if (start < 0) break;
    const end = start + needle.length;
    const first = parts.find(part => part.start <= start && part.end > start);
    const last = parts.find(part => part.start < end && part.end >= end);
    if (first && last) {
      const range = document.createRange();
      range.setStart(first.node, start - first.start);
      range.setEnd(last.node, end - last.start);
      ranges.push(range);
    }
    offset = end;
  }
  return ranges;
}
