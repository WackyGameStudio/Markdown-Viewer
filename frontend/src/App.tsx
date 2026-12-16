import { lazy, Suspense, useCallback, useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { ArrowLeft, ArrowRight, Bookmark, BookmarkCheck, ChevronDown, FileText, FileType2, Folder, FolderOpen, History, Image as ImageIcon, List, PanelLeft, RefreshCw, Search, Settings, X, Download, Printer } from 'lucide-react';
import ImageLightbox from './components/ImageLightbox';
import MarkdownDocumentViewer from './components/MarkdownDocumentViewer';
import StandaloneImageViewer from './components/StandaloneImageViewer';
import FindBar from './components/FindBar';
import ReadingSettings from './components/ReadingSettings';
import type { PDFViewState } from './components/PdfViewer';
import { GetDocumentTree, GetFileStamp, GetMarkdownDocument, GetPathInfo, GetStartupDocument, OpenDirectory, OpenDocumentFile, SaveHTML, SearchDocuments } from '../wailsjs/go/main/App';
import { OnFileDrop, OnFileDropOff } from '../wailsjs/runtime/runtime';
import { main } from '../wailsjs/go/models';
import { getDocumentKindFromPath, isDocumentKind, type DocumentTarget } from './utils/documents';
import { scrollToFragment, type Heading } from './utils/markdown';
import { loadSettings, readStored, saveStored } from './utils/reader';
import './style.css';
import './App.css';
import './reader.css';

const PdfViewer = lazy(() => import('./components/PdfViewer'));
type Entry = { target: DocumentTarget; top?: number };
type Navigation = { entries: Entry[]; index: number; serial: number };
type SavedBookmark = DocumentTarget & { name: string };
type BookmarkItem = { path: string; name: string; kind?: SavedBookmark['kind']; fragment?: string };
type MarkdownState = { path: string; status: 'loading' | 'ready' | 'error'; content: string; encoding?: string; message?: string };
const fileName = (path: string) => path.split(/[\\/]/).pop() || path;
const directory = (path: string) => path.replace(/[\\/][^\\/]*$/, '') + (/^[a-z]:$/i.test(path.replace(/[\\/][^\\/]*$/, '')) ? '\\' : '');
const errorMessage = (error: unknown) => error instanceof Error ? error.message : String(error);

function storedArray<T>(key: string): T[] { const value = readStored<unknown>(key, []); return Array.isArray(value) ? value : []; }

export default function App() {
  const [session] = useState(() => readStored<{ root?: string; document?: DocumentTarget }>('mdv_session', {}));
  const [settings, setSettings] = useState(loadSettings);
  const [rootPath, setRootPath] = useState(session.root || storedArray<string>('mdv_recent_folders')[0] || '');
  const [recentFolders, setRecentFolders] = useState(() => storedArray<string>('mdv_recent_folders'));
  const [bookmarks, setBookmarks] = useState(() => storedArray<BookmarkItem>('mdv_bookmarks'));
  const positions = useRef(readStored<Record<string, number>>('mdv_scroll_positions', {}));
  const [navigation, setNavigation] = useState<Navigation>(() => session.document?.path && isDocumentKind(session.document.kind)
    ? { entries: [{ target: session.document, top: positions.current[session.document.path] || 0 }], index: 0, serial: 0 }
    : { entries: [], index: -1, serial: 0 });
  const navRef = useRef(navigation); navRef.current = navigation;
  const activeEntry = navigation.entries[navigation.index];
  const activeDocument = activeEntry?.target;
  const markdownActive = activeDocument?.kind === 'markdown';
  const [markdown, setMarkdown] = useState<MarkdownState>({ path: '', status: 'loading', content: '' });
  const [tree, setTree] = useState<main.FileNode | null>(null);
  const [expanded, setExpanded] = useState(new Set<string>());
  const [toc, setToc] = useState<Heading[]>([]);
  const [collapsedHeadings, setCollapsedHeadings] = useState(new Set<string>());
  const [currentHeading, setCurrentHeading] = useState('');
  const [filter, setFilter] = useState('');
  const [folderQuery, setFolderQuery] = useState('');
  const [folderResults, setFolderResults] = useState<main.SearchResult | null>(null);
  const [searching, setSearching] = useState(false);
  const [menu, setMenu] = useState<'recent' | 'bookmarks' | 'settings' | null>(null);
  const [findOpen, setFindOpen] = useState(false);
  const [findQuery, setFindQuery] = useState('');
  const [notice, setNotice] = useState('');
  const [reload, setReload] = useState(0);
  const [treeRevision, setTreeRevision] = useState(0);
  const [exporting, setExporting] = useState(false);
  const [lightbox, setLightbox] = useState<{ src: string; alt: string } | null>(null);
  const pane = useRef<HTMLDivElement>(null);
  const restoring = useRef(false);
  const stamp = useRef({ path: '', value: '' });
  const pdfStates = useRef<Record<string, PDFViewState>>({});
  const searchRequest = useRef(0);
  const scrollSaveTimer = useRef<ReturnType<typeof setTimeout>>();
  const notify = useCallback((message: string) => setNotice(message), []);
  const openLightbox = useCallback((src: string, alt: string) => setLightbox({ src, alt }), []);

  const rememberPosition = useCallback(() => {
    const state = navRef.current;
    const entry = state.entries[state.index];
    if (!entry || !pane.current || pane.current.dataset.path !== entry.target.path) return state;
    const top = pane.current.scrollTop;
    positions.current[entry.target.path] = top;
    saveStored('mdv_scroll_positions', Object.fromEntries(Object.entries(positions.current).slice(-100)));
    return { ...state, entries: state.entries.map((item, index) => index === state.index ? { ...item, top } : item) };
  }, []);

  const openDocument = useCallback((target: DocumentTarget) => {
    const current = rememberPosition();
    const entries = [...current.entries.slice(0, current.index + 1), { target, top: target.fragment === undefined ? positions.current[target.path] || 0 : undefined }].slice(-100);
    const next = { entries, index: entries.length - 1, serial: current.serial + 1 };
    navRef.current = next; setNavigation(next); setMenu(null); setCurrentHeading('');
  }, [rememberPosition]);

  const goHistory = useCallback((delta: number) => {
    const current = rememberPosition();
    const index = current.index + delta;
    if (index < 0 || index >= current.entries.length) return;
    const next = { ...current, index, serial: current.serial + 1 };
    navRef.current = next; setNavigation(next);
  }, [rememberPosition]);

  const openPath = useCallback(async (path: string) => {
    if (!path) return;
    try {
      const info = await GetPathInfo(path);
      setRootPath(info.isDir ? info.path : directory(info.path));
      if (!info.isDir && isDocumentKind(info.kind)) openDocument({ path: info.path, kind: info.kind });
      setMenu(null);
    } catch (error) { notify(errorMessage(error)); }
  }, [notify, openDocument]);
  const openFile = useCallback(() => { OpenDocumentFile().then(openPath).catch(error => notify(errorMessage(error))); }, [openPath, notify]);
  const openFolder = useCallback(() => { OpenDirectory().then(openPath).catch(error => notify(errorMessage(error))); }, [openPath, notify]);

  const refresh = useCallback(() => {
    const current = rememberPosition(); navRef.current = current; setNavigation(current);
    setReload(value => value + 1); setTreeRevision(value => value + 1);
  }, [rememberPosition]);

  useEffect(() => {
    let cancelled = false;
    GetStartupDocument().then(path => { if (!cancelled && path) void openPath(path); }).catch(error => notify(errorMessage(error)));
    if ('runtime' in window) OnFileDrop((_x, _y, paths) => { if (paths[0]) void openPath(paths[0]); }, false);
    return () => { cancelled = true; if ('runtime' in window) OnFileDropOff(); };
  }, [openPath, notify]);

  useEffect(() => {
    if (!rootPath) return;
    let cancelled = false;
    setFolderResults(null); setSearching(false); searchRequest.current++;
    GetDocumentTree(rootPath).then(value => {
      if (cancelled) return;
      setTree(value); setExpanded(current => new Set([...current, rootPath]));
      setRecentFolders(current => [rootPath, ...current.filter(path => path !== rootPath)].slice(0, 8));
    }).catch(error => { if (!cancelled) { setTree(null); notify(errorMessage(error)); } });
    return () => { cancelled = true; };
  }, [rootPath, treeRevision, notify]);

  useEffect(() => {
    setToc([]); setCurrentHeading(''); setCollapsedHeadings(new Set());
    if (!activeDocument || activeDocument.kind !== 'markdown') return;
    let cancelled = false;
    const path = activeDocument.path;
    setMarkdown({ path, status: 'loading', content: '' });
    GetMarkdownDocument(path, settings.encoding).then(document => {
      if (cancelled) return;
      stamp.current = { path, value: document.stamp };
      setMarkdown({ path, status: 'ready', content: document.content, encoding: document.encoding });
    }).catch(error => { if (!cancelled) setMarkdown({ path, status: 'error', content: '', message: errorMessage(error) }); });
    return () => { cancelled = true; };
  }, [activeDocument?.path, activeDocument?.kind, reload, settings.encoding]);

  const ready = markdownActive && markdown.path === activeDocument.path && markdown.status === 'ready';
  useLayoutEffect(() => {
    if (!activeEntry || !pane.current || (markdownActive && !ready)) return;
    const container = pane.current;
    const entry = activeEntry;
    restoring.current = true;
    let frame = 0;
    const apply = () => {
      if (!restoring.current) return;
      if (entry.top !== undefined) container.scrollTop = entry.top;
      else if (entry.target.fragment !== undefined && markdownActive) scrollToFragment(container, entry.target.fragment, 'instant');
      else container.scrollTop = 0;
    };
    const schedule = () => { cancelAnimationFrame(frame); frame = requestAnimationFrame(apply); };
    const stop = () => { restoring.current = false; };
    apply(); schedule();
    const observer = new ResizeObserver(schedule);
    if (container.firstElementChild) observer.observe(container.firstElementChild);
    container.addEventListener('load', schedule, true);
    container.addEventListener('wheel', stop, { passive: true });
    container.addEventListener('pointerdown', stop);
    container.addEventListener('keydown', stop);
    if (entry.top === undefined && entry.target.fragment && markdownActive && !scrollToFragment(container, entry.target.fragment, 'instant')) notify(`Section not found: #${entry.target.fragment}`);
    return () => { cancelAnimationFrame(frame); observer.disconnect(); container.removeEventListener('load', schedule, true); container.removeEventListener('wheel', stop); container.removeEventListener('pointerdown', stop); container.removeEventListener('keydown', stop); restoring.current = false; };
  }, [navigation.serial, ready, markdown.content, markdownActive, notify]);

  useEffect(() => {
    if (!activeDocument || !settings.autoRefresh) return;
    const path = activeDocument.path;
    let cancelled = false;
    let pending = false;
    let previous = stamp.current.path === path ? stamp.current.value : '';
    let failed = false;
    const check = async () => {
      if (pending || document.visibilityState === 'hidden') return;
      pending = true;
      try {
        const value = await GetFileStamp(path);
        if (cancelled) return;
        if (previous && value !== previous) refresh();
        previous = value; failed = false;
      } catch (error) { if (!cancelled && !failed) { failed = true; notify(`File change check failed: ${errorMessage(error)}`); } }
      finally { pending = false; }
    };
    const timer = window.setInterval(check, 1500);
    window.addEventListener('focus', check);
    return () => { cancelled = true; clearInterval(timer); window.removeEventListener('focus', check); };
  }, [activeDocument?.path, settings.autoRefresh, ready, refresh, notify]);

  useEffect(() => { saveStored('mdv_reader_settings', settings); document.documentElement.dataset.theme = settings.theme; }, [settings]);
  useEffect(() => saveStored('mdv_recent_folders', recentFolders), [recentFolders]);
  useEffect(() => saveStored('mdv_bookmarks', bookmarks), [bookmarks]);
  useEffect(() => saveStored('mdv_session', { root: rootPath, document: activeDocument }), [rootPath, activeDocument]);
  useEffect(() => {
    const timer = setTimeout(() => setNotice(''), 9000);
    return () => clearTimeout(timer);
  }, [notice]);
  useEffect(() => {
    const save = () => { rememberPosition(); };
    window.addEventListener('beforeunload', save); window.addEventListener('blur', save);
    return () => { clearTimeout(scrollSaveTimer.current); window.removeEventListener('beforeunload', save); window.removeEventListener('blur', save); };
  }, [rememberPosition]);

  const print = useCallback(() => { if (ready) { setMenu(null); window.print(); } }, [ready]);
  useEffect(() => {
    let folded: HTMLDetailsElement[] = [];
    const before = () => { folded = [...(pane.current?.querySelectorAll<HTMLDetailsElement>('details:not([open])') || [])]; folded.forEach(element => { element.open = true; }); };
    const after = () => { folded.forEach(element => { element.open = false; }); folded = []; };
    window.addEventListener('beforeprint', before); window.addEventListener('afterprint', after);
    return () => { window.removeEventListener('beforeprint', before); window.removeEventListener('afterprint', after); };
  }, []);
  useEffect(() => {
    const keydown = (event: KeyboardEvent) => {
      const modifier = event.ctrlKey || event.metaKey;
      if (modifier && event.key.toLowerCase() === 'f' && markdownActive) { event.preventDefault(); restoring.current = false; setFindOpen(true); }
      else if (modifier && event.key.toLowerCase() === 'o') { event.preventDefault(); event.shiftKey ? openFolder() : openFile(); }
      else if (modifier && event.key.toLowerCase() === 'p') { event.preventDefault(); print(); }
      else if (event.key === 'F5' || (modifier && event.key.toLowerCase() === 'r')) { event.preventDefault(); refresh(); }
      else if (event.altKey && event.key === 'ArrowLeft') { event.preventDefault(); goHistory(-1); }
      else if (event.altKey && event.key === 'ArrowRight') { event.preventDefault(); goHistory(1); }
      else if (event.key === 'Escape') { setMenu(null); setFindOpen(false); }
    };
    const mouse = (event: MouseEvent) => { if (event.button === 3 || event.button === 4) { event.preventDefault(); goHistory(event.button === 3 ? -1 : 1); } };
    window.addEventListener('keydown', keydown); window.addEventListener('mousedown', mouse);
    return () => { window.removeEventListener('keydown', keydown); window.removeEventListener('mousedown', mouse); };
  }, [markdownActive, openFile, openFolder, print, refresh, goHistory]);

  const toggleFolder = (path: string, force?: boolean) => setExpanded(current => { const next = new Set(current); (force ?? !next.has(path)) ? next.add(path) : next.delete(path); return next; });
  const renderTree = (node: main.FileNode): ReactNode => {
    const query = filter.toLowerCase();
    const matches = (item: main.FileNode): boolean => item.name.toLowerCase().includes(query) || Boolean(item.children?.some(matches));
    if (query && !matches(node)) return null;
    const isExpanded = expanded.has(node.path) || Boolean(query);
    const Icon = node.isDir ? isExpanded ? FolderOpen : Folder : node.kind === 'image' ? ImageIcon : node.kind === 'pdf' ? FileType2 : FileText;
    return <div key={node.path}>
      <button className={`tree-node ${activeDocument?.path === node.path ? 'active' : ''}`} title={node.path} aria-current={activeDocument?.path === node.path ? 'page' : undefined} aria-expanded={node.isDir ? isExpanded : undefined} onClick={() => {
        if (node.isDir) toggleFolder(node.path);
        else { const kind = isDocumentKind(node.kind) ? node.kind : getDocumentKindFromPath(node.path); if (kind) openDocument({ path: node.path, kind }); }
      }} onKeyDown={event => {
        if (event.key === 'ArrowRight' && node.isDir) { event.preventDefault(); toggleFolder(node.path, true); }
        else if (event.key === 'ArrowLeft' && node.isDir) { event.preventDefault(); toggleFolder(node.path, false); }
        else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
          event.preventDefault(); const nodes = [...(event.currentTarget.closest('nav')?.querySelectorAll<HTMLButtonElement>('.tree-node') || [])];
          nodes[nodes.indexOf(event.currentTarget) + (event.key === 'ArrowDown' ? 1 : -1)]?.focus();
        }
      }}><span className="tree-node-item"><Icon size={16} /><span>{node.name}</span></span></button>
      {node.isDir && isExpanded && node.children && <div className="tree-children">{node.children.map(renderTree)}</div>}
    </div>;
  };

  const toggleBookmark = (bookmark: BookmarkItem) => setBookmarks(current => current.some(item => item.path === bookmark.path && item.kind === bookmark.kind && item.fragment === bookmark.fragment)
    ? current.filter(item => !(item.path === bookmark.path && item.kind === bookmark.kind && item.fragment === bookmark.fragment)) : [...current, bookmark]);
  const rootBookmarked = bookmarks.some(item => item.path === rootPath && !item.kind);
  const activeBookmark: BookmarkItem | undefined = activeDocument ? { ...activeDocument, fragment: markdownActive ? currentHeading || undefined : undefined, name: fileName(activeDocument.path) + (currentHeading ? ` · ${toc.find(item => item.id === currentHeading)?.text || currentHeading}` : '') } : undefined;
  const documentBookmarked = activeBookmark && bookmarks.some(item => item.path === activeBookmark.path && item.kind === activeBookmark.kind && item.fragment === activeBookmark.fragment);

  const exportHTML = async () => {
    const body = pane.current?.querySelector<HTMLElement>('.markdown-body');
    if (!body || !activeDocument) return;
    setExporting(true);
    try { const { createHTMLExport } = await import('./utils/exportHtml'); const html = await createHTMLExport(body, activeDocument.path, settings.theme); const path = await SaveHTML(fileName(activeDocument.path).replace(/\.[^.]+$/, '.html'), html); if (path) notify(`HTML saved: ${path}`); }
    catch (error) { notify(errorMessage(error)); }
    finally { setExporting(false); }
  };

  const visibleHeadings: (Heading & { hasChildren: boolean })[] = [];
  let collapsedLevel: number | undefined;
  toc.forEach((item, index) => {
    if (collapsedLevel !== undefined && item.level > collapsedLevel) return;
    collapsedLevel = undefined;
    visibleHeadings.push({ ...item, hasChildren: Boolean(toc[index + 1] && toc[index + 1].level > item.level) });
    if (collapsedHeadings.has(item.id)) collapsedLevel = item.level;
  });

  return <div className="app-container" style={{ '--viewport-width': `${settings.width}px`, '--reader-font-size': `${settings.fontSize}px`, '--reader-line-height': settings.lineHeight } as CSSProperties} onClick={() => setMenu(null)}>
    <header className="toolbar">
      <button className="btn-icon" title="Toggle explorer" aria-pressed={settings.sidebar} onClick={() => setSettings({ ...settings, sidebar: !settings.sidebar })}><PanelLeft size={19} /></button>
      <button className="btn-icon" title="Back (Alt+Left)" disabled={navigation.index <= 0} onClick={() => goHistory(-1)}><ArrowLeft size={18} /></button>
      <button className="btn-icon" title="Forward (Alt+Right)" disabled={navigation.index >= navigation.entries.length - 1} onClick={() => goHistory(1)}><ArrowRight size={18} /></button>
      <div className="brand">Markdown Viewer</div>
      <div className="toolbar-actions">
        {(['recent', 'bookmarks', 'settings'] as const).map(item => <div className="dropdown-container" key={item} onClick={event => event.stopPropagation()}>
          <button className="btn-toolbar" aria-expanded={menu === item} title={item === 'settings' ? 'Reading settings' : item === 'recent' ? 'Recent folders' : 'Bookmarks'} onClick={() => setMenu(menu === item ? null : item)}>{item === 'recent' ? <History size={16} /> : item === 'bookmarks' ? <Bookmark size={16} /> : <Settings size={16} />}<span className="toolbar-label">{item === 'settings' ? 'Reading' : item === 'recent' ? 'Recent' : 'Bookmarks'}</span><ChevronDown size={12} /></button>
          {menu === item && (item === 'settings' ? <ReadingSettings value={settings} onChange={next => { const current = rememberPosition(); navRef.current = current; setNavigation(current); setSettings(next); }} /> : <div className="dropdown-menu">
            {item === 'recent' ? recentFolders.map(path => <button className="dropdown-item" key={path} onClick={() => void openPath(path)} title={path}><span>{fileName(path)}</span><span className="dropdown-hint">{path}</span></button>) : bookmarks.map((bookmark, index) => <div className="bookmark-row" key={`${bookmark.path}#${bookmark.fragment || ''}:${index}`}><button className="dropdown-item" title={bookmark.path} onClick={() => bookmark.kind ? openDocument(bookmark as SavedBookmark) : void openPath(bookmark.path)}><span>{bookmark.name}</span><span className="dropdown-hint">{bookmark.path}</span></button><button className="btn-icon" title={`Remove bookmark ${bookmark.name}`} onClick={() => setBookmarks(current => current.filter((_, i) => i !== index))}><X size={14} /></button></div>)}
            {(item === 'recent' ? !recentFolders.length : !bookmarks.length) && <div className="dropdown-empty">No saved items.</div>}
          </div>)}
        </div>)}
        <button className="btn-toolbar" title="Open file (Ctrl+O)" onClick={openFile}><FileText size={16} /><span>Open File</span></button>
        <button className="btn-open" title="Open folder (Ctrl+Shift+O)" onClick={openFolder}><FolderOpen size={17} /><span>Open Folder</span></button>
      </div>
    </header>
    <div className="document-toolbar">
      <span className="document-path" title={activeDocument?.path}>{activeDocument?.path || 'Open a file, open a folder, or drop a document here.'}</span>
      {ready && <span className="encoding-label">{markdown.encoding}</span>}
      <button className="btn-icon" title="Reload document and folder (F5)" disabled={!rootPath && !activeDocument} onClick={refresh}><RefreshCw size={17} /></button>
      <button className="btn-icon" title="Find in document (Ctrl+F)" disabled={!markdownActive} onClick={() => { restoring.current = false; setFindOpen(value => !value); }}><Search size={17} /></button>
      <button className="btn-icon" title="Bookmark document or current section" disabled={!activeDocument} aria-pressed={Boolean(documentBookmarked)} onClick={() => activeBookmark && toggleBookmark(activeBookmark)}>{documentBookmarked ? <BookmarkCheck size={17} /> : <Bookmark size={17} />}</button>
      <button className="btn-icon" title="Print / Save as PDF (Ctrl+P)" disabled={!ready} onClick={print}><Printer size={17} /></button>
      <button className="btn-icon" title="Export HTML" disabled={!ready || exporting} onClick={() => void exportHTML()}><Download size={17} /></button>
      <button className="btn-icon" title="Toggle table of contents" disabled={!markdownActive} aria-pressed={settings.toc} onClick={() => setSettings({ ...settings, toc: !settings.toc })}><List size={17} /></button>
    </div>
    {findOpen && markdownActive && <FindBar pane={pane} query={findQuery} onQuery={value => { restoring.current = false; setFindQuery(value); }} revision={`${activeDocument.path}:${markdown.content}`} onClose={() => { setFindOpen(false); pane.current?.focus(); }} />}
    <div className="main-content-layout">
      {settings.sidebar && <aside className="sidebar-wrapper"><div className="sidebar">
        <div className="sidebar-header"><div className="sidebar-header-content"><span>EXPLORER</span><button className="btn-icon" title={rootBookmarked ? 'Remove folder bookmark' : 'Bookmark folder'} disabled={!rootPath} onClick={() => toggleBookmark({ path: rootPath, name: fileName(rootPath) })}>{rootBookmarked ? <BookmarkCheck size={17} /> : <Bookmark size={17} />}</button></div></div>
        <div className="explorer-search"><input aria-label="Filter files" placeholder="Filter files…" value={filter} onChange={event => setFilter(event.target.value)} />
          <form onSubmit={async event => {
            event.preventDefault(); if (!rootPath || !folderQuery.trim()) return;
            const request = ++searchRequest.current; setSearching(true);
            try { const result = await SearchDocuments(rootPath, folderQuery); if (request === searchRequest.current) setFolderResults(result); }
            catch (error) { if (request === searchRequest.current) notify(errorMessage(error)); }
            finally { if (request === searchRequest.current) setSearching(false); }
          }}><input aria-label="Search folder contents" placeholder="Search folder contents…" value={folderQuery} onChange={event => setFolderQuery(event.target.value)} /><button className="btn-icon" title="Search folder contents" disabled={searching || !rootPath || !folderQuery.trim()}><Search size={16} /></button></form>
        </div>
        {searching && <p className="search-summary" role="status">Searching…</p>}
        {folderResults ? <div className="tree-container"><div className="search-summary">{folderResults.matches.length} results{folderResults.truncated ? ' (limit reached)' : ''}{folderResults.skipped ? ` · ${folderResults.skipped} files skipped` : ''}<button className="btn-icon" title="Close folder search" onClick={() => setFolderResults(null)}><X size={15} /></button></div>{folderResults.matches.map((match, index) => <button className="search-result" key={`${match.path}:${match.line}:${index}`} title={match.path} onClick={() => { openDocument({ path: match.path, kind: 'markdown' }); setFindQuery(folderQuery); setFindOpen(true); restoring.current = false; }}><strong>{fileName(match.path)}:{match.line}</strong><span>{match.preview}</span></button>)}</div>
          : <nav className="tree-container" aria-label="Files">{tree ? renderTree(tree) : <div className="tree-empty">No folder opened.</div>}</nav>}
      </div></aside>}
      <main className={`content-pane ${activeDocument && !markdownActive ? 'binary-content-pane' : ''}`} id="main-content" ref={pane} data-path={activeDocument?.path} tabIndex={-1} onScroll={() => {
        const container = pane.current; if (!container || !activeDocument) return;
        if (!restoring.current) {
          positions.current[activeDocument.path] = container.scrollTop;
          clearTimeout(scrollSaveTimer.current);
          scrollSaveTimer.current = setTimeout(() => saveStored('mdv_scroll_positions', Object.fromEntries(Object.entries(positions.current).slice(-100))), 300);
        }
        if (markdownActive) { const headings = [...container.querySelectorAll<HTMLElement>('[data-heading-text]')]; const top = container.getBoundingClientRect().top + 48; const atBottom = container.scrollTop > 0 && container.scrollTop + container.clientHeight >= container.scrollHeight - 4; const current = atBottom ? headings.at(-1) : headings.filter(heading => heading.getBoundingClientRect().top <= top).at(-1); setCurrentHeading(current?.id || ''); }
      }}>
        {!activeDocument ? <div className="empty-state"><Search size={48} /><h2>Select a document to view</h2><p>Markdown, image and PDF files · Ctrl+O to open a file</p></div>
          : activeDocument.kind === 'image' ? <StandaloneImageViewer key={`${activeDocument.path}:${reload}`} filePath={activeDocument.path} onOpenLightbox={openLightbox} />
          : activeDocument.kind === 'pdf' ? <Suspense fallback={<div className="viewer-status">Loading PDF viewer…</div>}><PdfViewer key={`${activeDocument.path}:${reload}:${activeDocument.fragment || ''}`} filePath={activeDocument.path} initialState={activeDocument.fragment?.match(/^page=(\d+)$/i) ? { pageNumber: +activeDocument.fragment.slice(5), zoom: 1, rotation: 0 } : pdfStates.current[activeDocument.path]} onViewStateChange={state => { pdfStates.current[activeDocument.path] = state; }} /></Suspense>
          : markdown.path !== activeDocument.path || markdown.status === 'loading' ? <div className="viewer-status" role="status">Loading Markdown…</div>
          : markdown.status === 'error' ? <div className="viewer-status viewer-status-error" role="alert"><strong>Unable to open Markdown</strong><span>{markdown.message}</span><button className="btn-toolbar" onClick={refresh}>Retry</button></div>
          : <MarkdownDocumentViewer activeFile={activeDocument.path} content={markdown.content} extended={settings.extended} theme={settings.theme} wrapCode={settings.wrapCode} onNavigate={openDocument} onOpenLightbox={openLightbox} onOutline={setToc} onNotice={notify} />}
      </main>
      {markdownActive && settings.toc && <aside className="toc-sidebar-wrapper"><nav className="toc-sidebar" aria-label="Table of contents"><div className="toc-title">ON THIS PAGE</div><ul className="toc-list">{toc.length ? visibleHeadings.map(item => <li key={item.id} className="toc-row"><a href={`#${encodeURIComponent(item.id)}`} className={`toc-item ${currentHeading === item.id ? 'active' : ''}`} aria-current={currentHeading === item.id ? 'location' : undefined} style={{ '--level': item.level - 1 } as CSSProperties} onClick={event => { event.preventDefault(); openDocument({ ...activeDocument, fragment: item.id }); }}>{item.text}</a>{item.hasChildren && <button className="btn-icon toc-collapse" title={`${collapsedHeadings.has(item.id) ? 'Expand' : 'Collapse'} ${item.text}`} aria-expanded={!collapsedHeadings.has(item.id)} onClick={() => setCollapsedHeadings(current => { const next = new Set(current); next.has(item.id) ? next.delete(item.id) : next.add(item.id); return next; })}><ChevronDown size={13} style={{ transform: collapsedHeadings.has(item.id) ? 'rotate(-90deg)' : undefined }} /></button>}</li>) : <li className="toc-empty">No headings found.</li>}</ul></nav></aside>}
    </div>
    {notice && <div className="notice" role="status"><span>{notice}</span><button className="btn-icon" title="Dismiss message" onClick={() => setNotice('')}><X size={17} /></button></div>}
    {lightbox && <ImageLightbox src={lightbox.src} alt={lightbox.alt} onClose={() => setLightbox(null)} />}
  </div>;
}
