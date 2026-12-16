import { useEffect, useRef, useState, type RefObject } from 'react';
import { findTextRanges } from './reader';

export default function FindBar({ pane, query, onQuery, revision, onClose, korean }: { pane: RefObject<HTMLDivElement>; query: string; onQuery: (value: string) => void; revision: string; onClose: () => void; korean: boolean }) {
  const [ranges, setRanges] = useState<Range[]>([]);
  const [index, setIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  useEffect(() => { inputRef.current?.focus(); inputRef.current?.select(); }, []);
  useEffect(() => {
    const body = pane.current?.querySelector<HTMLElement>('.markdown-body');
    if (!body) { setRanges([]); return; }
    const update = () => { setRanges(findTextRanges(body, query)); setIndex(0); };
    update();
    const observer = new MutationObserver(update);
    observer.observe(body, { childList: true, subtree: true, characterData: true });
    return () => observer.disconnect();
  }, [pane, query, revision]);
  useEffect(() => {
    if (typeof Highlight !== 'undefined' && CSS.highlights) {
      CSS.highlights.set('mdv-search', new Highlight(...ranges));
      CSS.highlights.set('mdv-search-current', new Highlight(...(ranges[index] ? [ranges[index]] : [])));
      return () => { CSS.highlights.delete('mdv-search'); CSS.highlights.delete('mdv-search-current'); };
    }
    if (ranges[index]) { const selection = window.getSelection(); selection?.removeAllRanges(); selection?.addRange(ranges[index]); }
    return () => window.getSelection()?.removeAllRanges();
  }, [ranges, index]);
  useEffect(() => {
    const range = ranges[index];
    const container = pane.current;
    if (!range || !container) return;
    for (let parent = range.startContainer.parentElement; parent && parent !== container; parent = parent.parentElement) if (parent instanceof HTMLDetailsElement) parent.open = true;
    const bounds = range.getBoundingClientRect();
    container.scrollTo({ top: container.scrollTop + bounds.top - container.getBoundingClientRect().top - container.clientHeight / 3, behavior: 'instant' });
  }, [ranges, index, pane]);
  const step = (delta: number) => setIndex(current => ranges.length ? (current + delta + ranges.length) % ranges.length : 0);
  const label = korean ? '문서에서 찾기' : 'Find in document';
  return <div className="find-bar" role="search" aria-label={label}>
    <input ref={inputRef} aria-label={label} placeholder={label} value={query} onChange={event => onQuery(event.target.value)} onKeyDown={event => {
      if (event.key === 'Enter') { event.preventDefault(); step(event.shiftKey ? -1 : 1); }
      if (event.key === 'Escape') { event.preventDefault(); onClose(); }
    }} />
    <span role="status">{ranges.length ? index + 1 : 0} / {ranges.length}{ranges.length === 2000 ? '+' : ''}</span>
    <button aria-label={korean ? '이전 결과' : 'Previous match'} disabled={!ranges.length} onClick={() => step(-1)}>↑</button>
    <button aria-label={korean ? '다음 결과' : 'Next match'} disabled={!ranges.length} onClick={() => step(1)}>↓</button>
    <button aria-label={korean ? '찾기 닫기' : 'Close find'} onClick={onClose}>×</button>
  </div>;
}
