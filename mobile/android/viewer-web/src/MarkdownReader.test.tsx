// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import MarkdownReader from './MarkdownReader';
import type { ViewerPayload } from './bridge';
import { defaultReaderOptions } from './reader';

const bridge = { ready: vi.fn(), resolveResource: vi.fn(() => 'data:image/png;base64,AA=='), openDocument: vi.fn(), openExternal: vi.fn(), saveViewState: vi.fn(), requestTrigger: vi.fn(), reportOutline: vi.fn(), reportHeading: vi.fn(), updateReaderOptions: vi.fn(), copyText: vi.fn(() => true) };
const payload = (content: string, extra: Partial<ViewerPayload> = {}): ViewerPayload => ({
  language: 'ko', kind: 'markdown', name: 'readme.md', activePath: 'docs/readme.md', content,
  resourceUrl: '', contentWidth: 900, legacyOffice: false, dark: false, focusMode: false, viewerControlsVisible: true,
  gestures: { threeFingerTap: false, tripleTap: false, pinchZoom: false, edgeLeft: false, edgeRight: false, edgeTop: false },
  viewState: null, reader: defaultReaderOptions, ...extra,
});
beforeEach(() => {
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} });
  HTMLElement.prototype.scrollTo = function(options?: ScrollToOptions | number) { if (typeof options === 'object') this.scrollTop = options.top || 0; };
  window.AndroidBridge = bridge;
});
afterEach(() => { cleanup(); vi.clearAllMocks(); vi.unstubAllGlobals(); });

describe('Android Markdown rendering and navigation', () => {
  it('creates manual anchors and forwards a same-file fragment to native history', () => {
    const { container } = render(<MarkdownReader payload={payload('[Jump](#s02)\n\n<a id="s02"></a>\n\n## Target')} onOpenLightbox={vi.fn()} />);
    expect(container.querySelector('#mdv-s02')).toBeTruthy();
    fireEvent.click(screen.getByText('Jump'));
    expect(bridge.openDocument).toHaveBeenCalledWith('docs/readme.md', '#mdv-s02');
  });
  it('reports the actual Setext, quoted, empty and duplicate heading IDs', () => {
    render(<MarkdownReader payload={payload('Title\n=====\n\n> ## Quoted **text**\n\n    # Code\n\n#\n\n## Same\n\n## Same')} onOpenLightbox={vi.fn()} />);
    const headings = JSON.parse(bridge.reportOutline.mock.calls.at(-1)![1]);
    expect(headings.map((item: {text: string}) => item.text)).toEqual(['Title', 'Quoted text', '', 'Same', 'Same']);
    expect(new Set(headings.map((item: {id: string}) => item.id)).size).toBe(5);
    expect(headings.at(-1).id).toBe('mdv-same-1');
  });
  it('keeps code and comments out of the outline and hides frontmatter', () => {
    const source = '---\ntitle: Hidden\n---\n\n````md\n```\n# Fake\n````\n\n<!--\n# Hidden comment\n-->\n\n## Real';
    render(<MarkdownReader payload={payload(source)} onOpenLightbox={vi.fn()} />);
    expect(JSON.parse(bridge.reportOutline.mock.calls.at(-1)![1]).map((item: {text: string}) => item.text)).toEqual(['Real']);
  });
  it('sanitizes HTML while preserving details, dimensions, merged cells and footnotes', () => {
    const { container } = render(<MarkdownReader payload={payload('<script>bad()</script><img src="icon.svg#mark" width="60" height="14" onerror="bad()">\n\n<details><summary>More</summary><a name="inside"></a>Text</details>\n\n<table><tr><td colspan="2">Cell</td></tr></table>\n\nNote[^1]\n\n[^1]: Footnote')} onOpenLightbox={vi.fn()} />);
    expect(container.querySelector('script,[onerror]')).toBeNull();
    expect(container.querySelector('img')?.getAttribute('height')).toBe('14');
    expect(container.querySelector('td')?.colSpan).toBe(2);
    expect(container.querySelector('details summary')).toBeTruthy();
    expect(container.querySelector('[name="mdv-inside"]')).toBeTruthy();
    expect(container.querySelector('[data-footnote-ref]')).toBeTruthy();
    expect(bridge.resolveResource).toHaveBeenCalledWith('docs/readme.md', 'icon.svg#mark');
  });
  it('opens details and focuses a fragment supplied by Android', () => {
    const { container } = render(<MarkdownReader payload={payload('<details><summary>More</summary><a id="target"></a>Text</details>', {fragment:'target'})} onOpenLightbox={vi.fn()} />);
    expect(container.querySelector<HTMLDetailsElement>('article details')?.open).toBe(true);
    expect(document.activeElement?.id).toBe('mdv-target');
  });
  it('preserves encoded filenames and cross-document fragments', () => {
    render(<MarkdownReader payload={payload('[Next](../note%2Emd#part) [Call](tel:123) [Bad](unknown.xyz)')} onOpenLightbox={vi.fn()} />);
    fireEvent.click(screen.getByText('Next'));
    expect(bridge.openDocument).toHaveBeenCalledWith('docs/readme.md', '../note%2Emd#part');
    fireEvent.click(screen.getByText('Call')); expect(bridge.openExternal).toHaveBeenCalledWith('tel:123');
    fireEvent.click(screen.getByText('Bad')); expect(screen.getByRole('status').textContent).toContain('지원하지 않는');
  });
  it('renders math, alerts, definitions, emoji and explicit heading IDs', () => {
    const { container } = render(<MarkdownReader payload={payload('# Heading {#custom}\n\n$x^2$\n\n> [!NOTE]\n> Body\n\nTerm\n: Meaning\n\n:smile:\n\n[TOC]')} onOpenLightbox={vi.fn()} />);
    expect(container.querySelector('#mdv-custom')).toBeTruthy();
    expect(container.querySelector('.katex')).toBeTruthy();
    expect(container.querySelector('.markdown-alert-note')).toBeTruthy();
    expect(container.querySelector('dl dd')?.textContent?.trim()).toBe('Meaning');
    expect(container.querySelector('.markdown-inline-toc a')?.getAttribute('href')).toBe('#mdv-custom');
  });
  it('enables optional wiki/mark/scripts without modifying code literals', () => {
    const { container } = render(<MarkdownReader payload={payload('[[Other|Next]] ==mark== ^up^ ~down~ `==literal==`\n\n![[badge.svg]]', {reader:{...defaultReaderOptions,extended:true}})} onOpenLightbox={vi.fn()} />);
    expect(screen.getByText('Next').getAttribute('href')).toBe('Other.md');
    expect(container.querySelector('mark')?.textContent).toBe('mark');
    expect(container.querySelector('sup')?.textContent).toBe('up');
    expect(container.querySelector('sub')?.textContent).toBe('down');
    expect(container.querySelector('code')?.textContent).toBe('==literal==');
    expect(container.querySelector('img')).toBeTruthy();
  });
  it('supports keyboard enlargement but keeps linked images as links', () => {
    const open = vi.fn();
    render(<MarkdownReader payload={payload('![Image](a.png) [![Linked](b.png)](other.md)')} onOpenLightbox={open} />);
    fireEvent.keyDown(screen.getByRole('button', {name:'이미지 확대: Image'}), {key:'Enter'});
    expect(open).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByAltText('Linked'));
    expect(open).toHaveBeenCalledTimes(1);
    expect(bridge.openDocument).toHaveBeenCalledWith('docs/readme.md','other.md');
  });
  it('copies code through the Android clipboard and saves reading options', async () => {
    render(<MarkdownReader payload={payload('```txt\nhello\n```')} onOpenLightbox={vi.fn()} />);
    fireEvent.click(screen.getByText('복사')); await screen.findByText('복사됨');
    expect(bridge.copyText).toHaveBeenCalledWith('hello');
    fireEvent.click(screen.getByText('읽기 설정'));
    fireEvent.click(screen.getByLabelText('코드 자동 줄바꿈'));
    expect(JSON.parse(bridge.updateReaderOptions.mock.calls.at(-1)![0]).wrapCode).toBe(true);
  });
});
