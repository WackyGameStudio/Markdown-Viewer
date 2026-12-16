// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import App from './App';
import { GetMarkdownDocument } from '../wailsjs/go/main/App';

vi.mock('../wailsjs/go/main/App', () => ({
  GetStartupDocument: vi.fn(async () => ''), OpenDirectory: vi.fn(async () => 'D:\\docs'), OpenDocumentFile: vi.fn(async () => 'D:\\docs\\a.md'),
  GetPathInfo: vi.fn(async (path: string) => ({ path, isDir: path === 'D:\\docs', kind: path === 'D:\\docs' ? 'directory' : 'markdown' })),
  GetDocumentTree: vi.fn(async () => ({ path: 'D:\\docs', name: 'docs', isDir: true, kind: 'directory', children: ['a', 'b'].map(name => ({ name: name + '.md', path: `D:\\docs\\${name}.md`, isDir: false, kind: 'markdown' })) })),
  GetMarkdownDocument: vi.fn(async (path: string) => ({ content: path.endsWith('a.md') ? '# Document A\n\n[Other](b.md#target)\n\n## Target' : '# Document B\n\n## Target', encoding: 'utf-8', stamp: 'initial' })),
  GetFileStamp: vi.fn(async () => 'initial'), GetImageData: vi.fn(), GetPDFData: vi.fn(), SaveHTML: vi.fn(), SearchDocuments: vi.fn(),
}));
beforeEach(() => {
  localStorage.clear(); localStorage.setItem('mdv_reader_settings', JSON.stringify({ autoRefresh: false }));
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} });
  HTMLElement.prototype.scrollTo = function (options?: ScrollToOptions | number) { this.scrollTop = typeof options === 'number' ? options : options?.top || 0; };
});
afterEach(() => { cleanup(); vi.clearAllMocks(); vi.unstubAllGlobals(); });

it('restores the previous document scroll position after cross-file fragment navigation and Back', async () => {
  render(<App />); fireEvent.click(screen.getByRole('button', { name: 'Open File' }));
  await screen.findByRole('heading', { name: 'Document A' });
  const pane = screen.getByRole('main');
  fireEvent.wheel(pane); pane.scrollTop = 861; fireEvent.scroll(pane);
  fireEvent.click(screen.getByRole('link', { name: 'Other' }));
  await screen.findByRole('heading', { name: 'Document B' });
  fireEvent.click(screen.getByRole('button', { name: 'Back (Alt+Left)' }));
  await screen.findByRole('heading', { name: 'Document A' });
  await waitFor(() => expect(pane.scrollTop).toBe(861));
});

it('reloads active Markdown and retains its position when Refresh is used', async () => {
  render(<App />); fireEvent.click(screen.getByRole('button', { name: 'Open File' }));
  await screen.findByRole('heading', { name: 'Document A' });
  const pane = screen.getByRole('main'); fireEvent.wheel(pane); pane.scrollTop = 240; fireEvent.scroll(pane);
  vi.mocked(GetMarkdownDocument).mockResolvedValueOnce({ content: '# Changed document', encoding: 'utf-8', stamp: 'changed' });
  fireEvent.click(screen.getByRole('button', { name: 'Reload document and folder (F5)' }));
  await screen.findByRole('heading', { name: 'Changed document' });
  await waitFor(() => expect(pane.scrollTop).toBe(240));
});

it('handles keyboard file opening and provides focusable TOC links', async () => {
  render(<App />);
  await act(async () => fireEvent.keyDown(window, { key: 'o', ctrlKey: true }));
  await screen.findByRole('heading', { name: 'Document A' });
  const toc = screen.getByRole('navigation', { name: 'Table of contents' });
  expect(toc.querySelectorAll('a[href^="#"]')).toHaveLength(2);
  fireEvent.keyDown(window, { key: 'f', ctrlKey: true });
  expect(screen.getByRole('textbox', { name: 'Find in document' })).toBeTruthy();
});
