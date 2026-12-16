// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import MarkdownDocumentViewer from './MarkdownDocumentViewer';
import { GetImageData } from '../../wailsjs/go/main/App';
import { findFragment } from '../utils/markdown';

vi.mock('../../wailsjs/go/main/App', () => ({ GetImageData: vi.fn(async () => ({ dataUrl: 'data:image/svg+xml;base64,PHN2Zy8+', mimeType: 'image/svg+xml', size: 6 })) }));
vi.mock('./Mermaid', () => ({ default: ({ chart }: { chart: string }) => <figure data-testid="diagram">{chart}</figure> }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });

const show = (content: string, extended = false) => {
  const navigate = vi.fn(); const outline = vi.fn(); const notice = vi.fn();
  return { ...render(<MarkdownDocumentViewer activeFile={'D:\\100%\\literal%20folder\\index.md'} content={content} extended={extended} onNavigate={navigate} onOpenLightbox={vi.fn()} onOutline={outline} onNotice={notice} />), navigate, outline, notice };
};

describe('document rendering and navigation', () => {
  it('uses actual parsed headings, including formatted, Setext, indented and quoted headings', () => {
    const { outline, container } = show('# **Bold** and `code`\n\nSetext\n===\n\n  ## Indented\n\n> ## Quoted\n\n```md\n# Not a heading\n```\n\n## Closing ##\n\n## 반복 제목\n\n## 반복 제목');
    const headings = outline.mock.calls.at(-1)?.[0];
    expect(headings.map((item: { text: string }) => item.text)).toEqual(['Bold and code', 'Setext', 'Indented', 'Quoted', 'Closing', '반복 제목', '반복 제목']);
    expect(headings.slice(-2).map((item: { id: string }) => item.id)).toEqual(['mdv-반복-제목', 'mdv-반복-제목-1']);
    expect(container.querySelectorAll('[data-heading-text]')).toHaveLength(7);
  });
  it('preserves manual id and name anchors and rewrites their links consistently', () => {
    const { container, navigate } = show('[ID](#s02) [Name](#old)\n\n<a id="s02"></a>\n<a name="old"></a>');
    expect(findFragment(container, 's02')).toBeTruthy();
    expect(findFragment(container, 'old')).toBeTruthy();
    fireEvent.click(screen.getByRole('link', { name: 'ID' }));
    expect(navigate).toHaveBeenLastCalledWith(expect.objectContaining({ fragment: 'mdv-s02' }));
  });
  it('carries decoded fragments across files and does not decode a native source directory twice', () => {
    const { navigate } = show('[Next](./other.markdown#%ED%95%9C%EA%B8%80)');
    fireEvent.click(screen.getByRole('link', { name: 'Next' }));
    expect(navigate).toHaveBeenCalledWith({ path: 'D:\\100%\\literal%20folder\\other.markdown', kind: 'markdown', fragment: '한글' });
  });
  it('does not decode literal percent escapes in anchor IDs twice', () => {
    const { container, navigate } = show('[Percent](#literal%2520)\n\n<a id="literal%20"></a>');
    fireEvent.click(screen.getByRole('link', { name: 'Percent' }));
    const target = navigate.mock.calls[0][0]; expect(target.fragment).toBe('mdv-literal%20');
    expect(findFragment(container, target.fragment)?.id).toBe('mdv-literal%20');
  });
  it('renders safe HTML, removes comments and executable content, and retains table spans', () => {
    const { container } = show('First<br>Second\n\n<!-- secret -->\n<details><summary>More</summary><p><kbd>Ctrl</kbd><sub>2</sub><sup>3</sup><mark>mark</mark></p></details>\n\n<table><tr><td colspan="2">Merged</td></tr></table>\n\n<script>alert(1)</script><img src="x" onerror="alert(1)"><a href="javascript:alert(1)">unsafe</a>');
    expect(container.querySelector('br')).toBeTruthy(); expect(container.querySelector('details summary')?.textContent).toBe('More');
    expect(container.querySelector('td')?.colSpan).toBe(2); expect(container.innerHTML).not.toContain('secret');
    expect(container.querySelector('script,[onerror]')).toBeNull(); expect(screen.getByText('unsafe').getAttribute('href')).toBeNull();
  });
  it('leaves HTML inside code literal and does not invent a heading from it', () => {
    const { container, outline } = show('```html\n<h1 id="bad">literal</h1>\n```');
    expect(container.querySelector('#bad')).toBeNull(); expect(outline).toHaveBeenCalledWith([]);
    expect(container.querySelector('code')?.textContent).toContain('<h1 id="bad">');
  });
  it('renders math, alerts, emoji, definition lists and frontmatter', () => {
    const { container } = show('---\ntitle: Hidden metadata\n---\n\n# Visible\n\n$E=mc^2$\n\n$$\n\\frac{1}{2}\n$$\n\n> [!WARNING]\n> Careful\n\n:smile:\n\nTerm\n: Definition');
    expect(container.querySelectorAll('.katex')).toHaveLength(2);
    expect(container.querySelector('.markdown-alert-warning')?.textContent).toContain('Careful');
    expect(container.querySelector('dl dd')?.textContent?.trim()).toBe('Definition');
    expect(container.textContent).not.toContain('Hidden metadata'); expect(container.textContent).toContain('😄');
  });
  it('supports explicit heading ids and generated inline TOCs', () => {
    const { container } = show('[TOC]\n\n# Intro {#start}\n\n## Second');
    expect(findFragment(container, 'start')?.textContent).toBe('Intro');
    expect(container.querySelectorAll('.markdown-inline-toc a')).toHaveLength(2);
  });
  it('supports optional wiki links, aliases, embeds and inline extensions without changing code', async () => {
    const { container, navigate } = show('[[Other page#section|Alias]]\n\n![[badge.svg]]\n\n[[toc]]\n\n# Title\n\n==marked== x^2^ H~2~O ~~deleted~~ `==literal==`', true);
    fireEvent.click(screen.getByRole('link', { name: 'Alias' }));
    expect(navigate).toHaveBeenCalledWith(expect.objectContaining({ path: 'D:\\100%\\literal%20folder\\Other page.md', fragment: 'section' }));
    await waitFor(() => expect(container.querySelector('img')).toBeTruthy());
    expect(container.querySelector('mark')?.textContent).toBe('marked'); expect(container.querySelector('sup')?.textContent).toBe('2'); expect(container.querySelector('sub')?.textContent).toBe('2');
    expect(container.querySelector('del')?.textContent).toBe('deleted'); expect(container.querySelector('code')?.textContent).toBe('==literal==');
    expect(container.querySelector('.markdown-inline-toc a')?.textContent).toBe('Title'); expect(container.querySelector('p > div')).toBeNull();
  });
  it('keeps ordinary GFM single-tilde strikethrough and literal wiki syntax by default', () => {
    const { container } = show('~strike~ [[plain]] ==literal==');
    expect(container.querySelector('del')?.textContent).toBe('strike'); expect(container.querySelector('mark')).toBeNull(); expect(container.textContent).toContain('[[plain]]');
  });
  it('keeps footnote references and backlinks resolvable', () => {
    const { container } = show('Text[^one].\n\n[^one]: Footnote body.');
    const links = [...container.querySelectorAll<HTMLAnchorElement>('a[href^="#"]')];
    expect(links).toHaveLength(2);
    for (const link of links) expect(findFragment(container, link.getAttribute('href')!)).toBeTruthy();
  });
  it('strips image reference suffixes before backend loading', async () => {
    const { container } = show('![Badge](./badge.svg?raw=1#icon)');
    await waitFor(() => expect(container.querySelector('img')).toBeTruthy());
    expect(GetImageData).toHaveBeenCalledWith('D:\\100%\\literal%20folder\\badge.svg');
    expect(container.querySelector('img')?.src).toContain('#icon');
  });
  it('makes unsupported local links visible to the user', () => {
    const { notice } = show('[Archive](./archive.zip)');
    fireEvent.click(screen.getByRole('link', { name: 'Archive' })); expect(notice).toHaveBeenCalledWith(expect.stringContaining('Unsupported'));
  });
  it('renders Mermaid as a figure outside pre, and unknown code languages as copyable code', async () => {
    const { container } = show('```mermaid\nflowchart LR\nA-->B\n```\n\n```unknown-lang\nhello\n```');
    await screen.findByTestId('diagram'); expect(container.querySelector('pre figure')).toBeNull(); expect(screen.getByRole('button', { name: 'Copy' })).toBeTruthy();
    expect(container.querySelector('code')?.textContent).toBe('hello\n');
  });
});
