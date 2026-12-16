// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { RemoteScroller } from './remoteScroll';
import { restoreReadingPosition } from './reader';

let scroller: RemoteScroller;
let root: HTMLElement, pane: HTMLElement;
beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => setTimeout(() => callback(performance.now()), 16));
  vi.stubGlobal('cancelAnimationFrame', (id: number) => clearTimeout(id));
  root = document.createElement('main');
  root.innerHTML = '<div class="markdown-scroll"><article>reading</article></div>';
  document.body.append(root);
  pane = root.firstElementChild as HTMLElement;
  Object.defineProperties(pane, { clientHeight: { value: 600 }, scrollHeight: { value: 3000 } });
  scroller = new RemoteScroller();
});
afterEach(() => { scroller.cancel(); document.body.replaceChildren(); vi.useRealTimers(); vi.unstubAllGlobals(); });

it('moves the nested viewport by half a screen, accumulates swipes and clamps both ends', () => {
  expect(scroller.scroll(root, 'markdown', 1)).toBe(true);
  scroller.scroll(root, 'markdown', 1);
  vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(600);
  scroller.scroll(root, 'markdown', -1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(300);
  pane.scrollTop = 2300; scroller.scroll(root, 'markdown', 1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(2400);
  pane.scrollTop = 100; scroller.scroll(root, 'markdown', -1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(0);
  expect(scroller.scroll(root, 'markdown', -1)).toBe(false);
});

it('reverses immediately and yields to touch, document removal and navigation', () => {
  pane.scrollTop = 600;
  scroller.scroll(root, 'markdown', 1); vi.advanceTimersByTime(48);
  const halfway = pane.scrollTop;
  scroller.scroll(root, 'markdown', -1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBeCloseTo(halfway - 300);
  scroller.scroll(root, 'markdown', 1); vi.advanceTimersByTime(48);
  document.dispatchEvent(new Event('pointerdown'));
  const touched = pane.scrollTop; vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(touched);
  scroller.scroll(root, 'markdown', 1); root.remove(); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(touched);
});

it('blocks text input, selection, overlays and unsupported viewers', () => {
  root.insertAdjacentHTML('beforeend', '<input><div role="dialog"></div>');
  expect(scroller.scroll(root, 'markdown', 1)).toBe(false);
  root.querySelector('[role="dialog"]')!.remove();
  root.querySelector('input')!.focus();
  expect(scroller.scroll(root, 'markdown', 1)).toBe(false);
  root.querySelector('input')!.blur();
  window.getSelection()!.selectAllChildren(pane);
  expect(scroller.scroll(root, 'markdown', 1)).toBe(false);
  window.getSelection()!.removeAllRanges();
  expect(scroller.scroll(root, 'presentation', 1)).toBe(false);
  expect(scroller.scroll(root, 'markdown', 0)).toBe(false);
});

it('stops late image restoration from undoing remote movement', () => {
  let resized = () => {};
  vi.stubGlobal('ResizeObserver', class { constructor(cb: () => void) { resized = cb; } observe() {} disconnect() {} });
  const restore = restoreReadingPosition(pane, pane.firstElementChild as HTMLElement, 1000, vi.fn());
  vi.runOnlyPendingTimers();
  scroller.scroll(root, 'markdown', 1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(1300);
  resized(); vi.runOnlyPendingTimers();
  expect(pane.scrollTop).toBe(1300);
  restore.dispose();
});

it.each([['pdf', 'pdf-stage'], ['word', 'office-stage'], ['image', 'image-stage']] as const)('scrolls the %s viewport', (kind, className) => {
  pane.className = className;
  scroller.scroll(root, kind, 1); vi.advanceTimersByTime(250);
  expect(pane.scrollTop).toBe(300);
});
