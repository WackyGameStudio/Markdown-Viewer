export interface ReaderOptions {
  theme: 'system' | 'light' | 'dark';
  fontSize: number;
  lineHeight: number;
  extended: boolean;
  wrapCode: boolean;
  autoRefresh: boolean;
  encoding: 'auto' | 'utf-8' | 'utf-16le' | 'utf-16be' | 'cp949';
}

export const defaultReaderOptions: ReaderOptions = {
  theme: 'system', fontSize: 16, lineHeight: 1.72, extended: false,
  wrapCode: false, autoRefresh: false, encoding: 'auto',
};

// Keep the intended position while images and diagrams change the layout. Never
// overwrite it with an initial clamped zero before the content has finished growing.
export function restoreReadingPosition(pane: HTMLElement, body: HTMLElement, desired: number, save: (top: number) => void) {
  let restoring = true;
  let frame = 0;
  let anchor: HTMLElement | null = null;
  const intended = () => anchor?.isConnected
    ? Math.max(0, pane.scrollTop + anchor.getBoundingClientRect().top - pane.getBoundingClientRect().top - 12)
    : desired;
  const apply = () => { if (restoring) pane.scrollTop = Math.min(intended(), Math.max(0, pane.scrollHeight - pane.clientHeight)); };
  const current = () => restoring && pane.scrollTop + 1 < intended() ? intended() : pane.scrollTop;
  const persist = () => save(current());
  const stop = () => { restoring = false; };
  const key = (event: KeyboardEvent) => { if (['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End', ' '].includes(event.key)) stop(); };
  const schedule = () => { persist(); };
  const resize = new ResizeObserver(() => { cancelAnimationFrame(frame); frame = requestAnimationFrame(apply); });
  resize.observe(body);
  pane.addEventListener('load', apply, true);
  pane.addEventListener('scroll', schedule, { passive: true });
  pane.addEventListener('wheel', stop, { passive: true });
  pane.addEventListener('touchstart', stop, { passive: true });
  pane.addEventListener('pointerdown', stop, { passive: true });
  pane.addEventListener('keydown', key);
  pane.addEventListener('reader-navigation', stop);
  pane.addEventListener('reader-save', persist);
  document.addEventListener('visibilitychange', persist);
  window.addEventListener('pagehide', persist);
  frame = requestAnimationFrame(apply);
  return {
    stop,
    follow(target: HTMLElement | null) { anchor = target; desired = 0; restoring = true; apply(); },
    save: persist,
    dispose() {
      cancelAnimationFrame(frame); resize.disconnect();
      pane.removeEventListener('load', apply, true); pane.removeEventListener('scroll', schedule);
      pane.removeEventListener('wheel', stop); pane.removeEventListener('touchstart', stop);
      pane.removeEventListener('pointerdown', stop); pane.removeEventListener('keydown', key);
      pane.removeEventListener('reader-navigation', stop); document.removeEventListener('visibilitychange', persist);
      pane.removeEventListener('reader-save', persist);
      window.removeEventListener('pagehide', persist); persist();
    },
  };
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
