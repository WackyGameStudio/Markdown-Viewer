import { Children, createContext, isValidElement, lazy, Suspense, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState, type MouseEvent, type ReactNode } from 'react';
import ReactMarkdown from 'react-markdown';
import rehypeHighlight from 'rehype-highlight';
import rehypeRaw from 'rehype-raw';
import rehypeSanitize from 'rehype-sanitize';
import rehypeKatex from 'rehype-katex';
import remarkGfm from 'remark-gfm';
import remarkMath from 'remark-math';
import remarkFrontmatter from 'remark-frontmatter';
import remarkEmoji from 'remark-emoji';
import remarkWikiLink from 'remark-wiki-link';
import { remarkDefinitionList, defListHastHandlers } from 'remark-definition-list';
import type { PluggableList } from 'unified';
import { copyText, openDocument, openExternal, reportHeading, reportOutline, resolveResource, saveViewState, updateReaderOptions, type ViewerPayload } from './bridge';
import { documentKindFromReference, isDirectImageSource, isExternalReference, isSafeReference } from './references';
import { findFragment, markdownSchema, rehypeDocument, remarkDocument, scrollToFragment, wikiReference } from './markdown';
import { defaultReaderOptions, restoreReadingPosition, type ReaderOptions } from './reader';
import { usePinchZoom } from './gestures';
import FindBar from './FindBar';
import 'katex/dist/katex.min.css';
import './reader.css';

const Mermaid = lazy(() => import('./Mermaid'));
const InsideLink = createContext(false);
function plainText(children: ReactNode): string {
  return Children.toArray(children).map(child => isValidElement<{ children?: ReactNode }>(child) ? plainText(child.props.children) : String(child)).join('');
}

function CodeBlock({ children, korean, wrap }: { children: ReactNode; korean: boolean; wrap: boolean }) {
  const [copied, setCopied] = useState('');
  return <div className={`code-block ${wrap ? 'code-wrap' : ''}`}><button className="code-copy" onClick={async () => {
    try { await copyText(plainText(children).replace(/\n$/, '')); setCopied(korean ? '복사됨' : 'Copied'); }
    catch { setCopied(korean ? '복사 실패' : 'Copy failed'); }
  }}>{copied || (korean ? '복사' : 'Copy')}</button><pre>{children}</pre></div>;
}

function MarkdownImage({ src = '', alt = '', width, height, activePath, onOpen, korean }: {
  src?: string; alt?: string; width?: string | number; height?: string | number; activePath: string;
  onOpen: (src: string, alt: string) => void; korean: boolean;
}) {
  const insideLink = useContext(InsideLink);
  const resolved = useMemo(() => isSafeReference(src, true) ? (isDirectImageSource(src) ? src : resolveResource(activePath, src)) : '', [src, activePath]);
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [resolved]);
  const dimension = (value?: string | number) => /^\d+(?:\.\d+)?$/.test(String(value)) && Number(value) > 0 ? Number(value) : undefined;
  if (!resolved || failed) return <span className="image-error">{korean ? '이미지를 불러올 수 없습니다' : 'Could not load image'}: {alt || src}</span>;
  return <img src={resolved} alt={alt} width={dimension(width)} height={dimension(height)} loading="lazy"
    style={{ height: dimension(height) }} className={`markdown-image ${insideLink ? 'linked' : ''}`}
    role={insideLink ? undefined : 'button'} tabIndex={insideLink ? undefined : 0}
    aria-label={insideLink ? undefined : `${korean ? '이미지 확대' : 'Enlarge image'}: ${alt || src}`}
    onError={() => setFailed(true)} onClick={() => { if (!insideLink) onOpen(resolved, alt); }}
    onKeyDown={event => { if (!insideLink && (event.key === 'Enter' || event.key === ' ')) { event.preventDefault(); onOpen(resolved, alt); } }} />;
}

export default function MarkdownReader({ payload, onOpenLightbox }: { payload: ViewerPayload; onOpenLightbox: (src: string, alt: string) => void }) {
  const korean = payload.language === 'ko';
  const [options, setOptions] = useState<ReaderOptions>({ ...defaultReaderOptions, ...payload.reader });
  const [findOpen, setFindOpen] = useState(Boolean(payload.findQuery));
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [query, setQuery] = useState(payload.findQuery || '');
  const [notice, setNotice] = useState('');
  const [exporting, setExporting] = useState(false);
  const [heading, setHeading] = useState({ id: '', text: '' });
  const restored = payload.viewState?.kind === 'markdown' ? payload.viewState : null;
  const [fontScale, setFontScale] = useState(Math.max(.75, Math.min(2, restored?.fontScale || 1)));
  const scaleRef = useRef(fontScale); scaleRef.current = fontScale;
  const paneRef = useRef<HTMLDivElement>(null);
  const bodyRef = useRef<HTMLElement>(null);
  const restoration = useRef<ReturnType<typeof restoreReadingPosition> | null>(null);
  const openRef = useRef(onOpenLightbox); openRef.current = onOpenLightbox;
  const dark = options.theme === 'system' ? payload.dark : options.theme === 'dark';
  useEffect(() => setOptions({ ...defaultReaderOptions, ...payload.reader }), [payload.reader]);
  useEffect(() => { document.documentElement.dataset.theme = dark ? 'dark' : 'light'; }, [dark]);
  usePinchZoom(paneRef, payload.gestures.pinchZoom, factor => setFontScale(value => Math.max(.75, Math.min(2, value * factor))));
  useLayoutEffect(() => {
    const pane = paneRef.current, body = bodyRef.current;
    if (!pane || !body) return;
    const position = Number.isFinite(restored?.scrollTop) ? Math.max(0, restored!.scrollTop) : 0;
    const controller = restoreReadingPosition(pane, body, position, scrollTop => saveViewState(payload.activePath, { kind: 'markdown', scrollTop, fontScale: scaleRef.current }));
    restoration.current = controller;
    const follow = (fragment: string) => {
      if (scrollToFragment(pane, fragment, 'instant')) controller.follow(fragment ? findFragment(pane, fragment) || null : null);
      else { controller.stop(); setNotice(korean ? '이 절을 찾을 수 없습니다.' : 'Section not found.'); }
    };
    const requested = (event: Event) => follow((event as CustomEvent<string>).detail);
    pane.addEventListener('reader-fragment', requested);
    if (payload.fragment != null) follow(payload.fragment);
    return () => { pane.removeEventListener('reader-fragment', requested); controller.dispose(); restoration.current = null; };
  }, [payload.activePath, payload.navigationId]);
  useEffect(() => { restoration.current?.save(); }, [fontScale]);
  useLayoutEffect(() => {
    const body = bodyRef.current, pane = paneRef.current;
    if (!body || !pane) return;
    const nodes = [...body.querySelectorAll<HTMLElement>('[data-heading-text]')];
    reportOutline(payload.activePath, nodes.map(node => ({ id: node.id, text: node.dataset.headingText || '', level: Number(node.tagName[1]) })));
    let timer: number | undefined;
    let lastId = '';
    const update = () => {
      let current: HTMLElement | undefined = nodes[0];
      const top = pane.getBoundingClientRect().top;
      for (const node of nodes) { if (node.getBoundingClientRect().top - top <= 48) current = node; }
      if (pane.scrollTop > 0 && pane.scrollTop + pane.clientHeight >= pane.scrollHeight - 2) current = nodes.at(-1);
      if ((current?.id || '') !== lastId) {
        lastId = current?.id || '';
        setHeading({ id: lastId, text: current?.dataset.headingText || '' });
        reportHeading(payload.activePath, lastId);
      }
    };
    const schedule = () => { clearTimeout(timer); timer = window.setTimeout(update, 100); };
    update(); pane.addEventListener('scroll', schedule, { passive: true });
    const observer = new ResizeObserver(schedule); observer.observe(body);
    return () => { clearTimeout(timer); observer.disconnect(); pane.removeEventListener('scroll', schedule); };
  }, [payload.activePath, payload.content, options.extended]);
  useEffect(() => {
    const handle = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') { event.preventDefault(); restoration.current?.stop(); setFindOpen(true); }
      if (event.key === 'Escape') { setFindOpen(false); setSettingsOpen(false); }
    };
    window.addEventListener('keydown', handle); return () => window.removeEventListener('keydown', handle);
  }, []);
  const rendered = useMemo(() => {
    const followLink = (href: string, event: MouseEvent<HTMLElement>) => {
      event.preventDefault();
      if (!isSafeReference(href)) { setNotice(korean ? '지원하지 않는 링크입니다.' : 'Unsupported link.'); return; }
      if (isExternalReference(href)) { openExternal(href.startsWith('//') ? `https:${href}` : href); return; }
      restoration.current?.stop(); restoration.current?.save();
      if (href.startsWith('#')) {
        const target = findFragment(paneRef.current!, href.slice(1));
        if (!target && href !== '#') { setNotice(korean ? '이 절을 찾을 수 없습니다.' : 'Section not found.'); return; }
        // Native history owns fragments, including navigation inside the current file.
        openDocument(payload.activePath, href); return;
      }
      if (documentKindFromReference(href)) openDocument(payload.activePath, href);
      else setNotice(`${korean ? '지원하지 않는 문서 링크' : 'Unsupported document link'}: ${href}`);
    };
    const remarkPlugins: PluggableList = [
      [remarkGfm, { singleTilde: !options.extended }], remarkFrontmatter, remarkMath, [remarkEmoji, { accessible: true }], remarkDefinitionList,
      ...(options.extended ? [[remarkWikiLink, { pageResolver: (name: string) => [name], hrefTemplate: wikiReference, aliasDivider: '|', wikiLinkClassName: 'wiki-link', newClassName: 'wiki-link' }] as PluggableList[number]] : []),
      [remarkDocument, { extended: options.extended }],
    ];
    return <ReactMarkdown remarkPlugins={remarkPlugins} remarkRehypeOptions={{ handlers: defListHastHandlers }}
      rehypePlugins={[rehypeRaw, [rehypeSanitize, markdownSchema], rehypeDocument, [rehypeHighlight, { detect: false }], [rehypeKatex, { strict: false, throwOnError: false }]]}
      urlTransform={(url, key) => isSafeReference(url, key === 'src') ? url : undefined}
      components={{
        img: ({ node, ...props }) => <MarkdownImage {...props} activePath={payload.activePath} onOpen={(src, alt) => openRef.current(src, alt)} korean={korean} />,
        table: ({ node, ...props }) => <div className="markdown-table-scroll" tabIndex={0} role="region" aria-label={korean ? '표' : 'Table'}><table {...props} /></div>,
        pre: ({ children }) => {
          const code = Children.toArray(children)[0];
          if (isValidElement<{ className?: string; children?: ReactNode }>(code) && /(?:^|\s)language-mermaid(?:\s|$)/.test(code.props.className || '')) {
            return <Suspense fallback={<div role="status">{korean ? '다이어그램을 그리는 중…' : 'Rendering diagram…'}</div>}><Mermaid chart={plainText(code.props.children).replace(/\n$/, '')} theme={dark ? 'dark' : 'light'} korean={korean} onLink={followLink} /></Suspense>;
          }
          return <CodeBlock korean={korean} wrap={options.wrapCode}>{children}</CodeBlock>;
        },
        a: ({ node, children, ...props }) => <a {...props} onClick={event => followLink(props.href || '', event)}><InsideLink.Provider value>{children}</InsideLink.Provider></a>,
      }}>{payload.content}</ReactMarkdown>;
  }, [payload.activePath, payload.content, korean, options.extended, options.wrapCode, dark]);
  const change = (next: Partial<ReaderOptions>) => { const updated = { ...options, ...next }; setOptions(updated); updateReaderOptions(updated); };
  return <section className="markdown-reader">
    {payload.viewerControlsVisible && <div className="reader-toolbar" aria-label={korean ? '읽기 도구' : 'Reading tools'}>
      <button onClick={() => { restoration.current?.stop(); setFindOpen(value => !value); }}>{korean ? '찾기' : 'Find'}</button>
      <button aria-expanded={settingsOpen} onClick={() => setSettingsOpen(value => !value)}>{korean ? '읽기 설정' : 'Reading'}</button>
      <button onClick={() => window.AndroidBridge?.toggleDocumentBookmark?.(payload.activePath, heading.id, heading.text || payload.name)}>{korean ? '북마크' : 'Bookmark'}</button>
      <details className="reader-export"><summary>{korean ? '내보내기' : 'Export'}</summary><div>
        <button onClick={() => window.AndroidBridge?.printDocument?.()}>{korean ? '인쇄 / PDF 저장' : 'Print / Save PDF'}</button>
        <button disabled={exporting} onClick={async () => {
          setExporting(true);
          try { const { createReaderHtml } = await import('./exportHtml'); const html = await createReaderHtml(bodyRef.current!, payload.name, dark); window.AndroidBridge?.exportHtml?.(payload.activePath, html); }
          catch { setNotice(korean ? 'HTML을 내보내지 못했습니다.' : 'Could not export HTML.'); }
          finally { setExporting(false); }
        }}>{exporting ? (korean ? '준비 중…' : 'Preparing…') : (korean ? 'HTML 저장' : 'Save HTML')}</button>
      </div></details>
    </div>}
    {settingsOpen && <div className="reader-settings">
      <label>{korean ? '문서 테마' : 'Document theme'}<select value={options.theme} onChange={event => change({ theme: event.target.value as ReaderOptions['theme'] })}>
        <option value="system">{korean ? '시스템' : 'System'}</option><option value="light">{korean ? '밝게' : 'Light'}</option><option value="dark">{korean ? '어둡게' : 'Dark'}</option></select></label>
      <label>{korean ? '글자 크기' : 'Font size'}<input type="range" min="12" max="28" value={options.fontSize} onChange={event => { setFontScale(1); change({ fontSize: Number(event.target.value) }); }} /><output>{options.fontSize}</output></label>
      <label>{korean ? '줄 간격' : 'Line spacing'}<input type="range" min="1.3" max="2.4" step=".05" value={options.lineHeight} onChange={event => change({ lineHeight: Number(event.target.value) })} /><output>{options.lineHeight.toFixed(2)}</output></label>
      <label><input type="checkbox" checked={options.wrapCode} onChange={event => change({ wrapCode: event.target.checked })} />{korean ? '코드 자동 줄바꿈' : 'Wrap code'}</label>
      <label><input type="checkbox" checked={options.extended} onChange={event => change({ extended: event.target.checked })} />{korean ? '확장 문법 (위키 링크·강조·첨자)' : 'Extended Markdown (wiki links, marks, scripts)'}</label>
      <label><input type="checkbox" checked={options.autoRefresh} onChange={event => change({ autoRefresh: event.target.checked })} />{korean ? '로컬 문서 변경 확인' : 'Check local document changes'}</label>
      <label>{korean ? '텍스트 인코딩' : 'Text encoding'}<select value={options.encoding} onChange={event => change({ encoding: event.target.value as ReaderOptions['encoding'] })}>{['auto', 'utf-8', 'utf-16le', 'utf-16be', 'cp949'].map(value => <option key={value}>{value}</option>)}</select></label>
      <button onClick={() => setSettingsOpen(false)}>{korean ? '닫기' : 'Close'}</button>
    </div>}
    {findOpen && <FindBar pane={paneRef} query={query} onQuery={setQuery} revision={payload.content} korean={korean} onClose={() => setFindOpen(false)} />}
    {notice && <div className="reader-notice" role="status">{notice}<button aria-label={korean ? '알림 닫기' : 'Dismiss notice'} onClick={() => setNotice('')}>×</button></div>}
    <div className="markdown-scroll" ref={paneRef}><article className="markdown-body" ref={bodyRef} style={{ fontSize: `${options.fontSize * fontScale}px`, lineHeight: options.lineHeight }}>{rendered}</article></div>
  </section>;
}
