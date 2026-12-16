// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { findTextRanges, restoreReadingPosition } from './reader';
let resized: () => void;
beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('ResizeObserver', class { constructor(callback: () => void) { resized = callback; } observe() {} disconnect() {} });
});
afterEach(() => { document.body.replaceChildren(); vi.useRealTimers(); vi.unstubAllGlobals(); });
it('restores after a late image grows and does not save a premature zero', () => {
  const pane = document.createElement('div'), body = document.createElement('article'); pane.append(body); document.body.append(pane);
  let height = 620;
  Object.defineProperties(pane, { scrollHeight: { get: () => height }, clientHeight: { get: () => 620 } });
  const save = vi.fn(); const control = restoreReadingPosition(pane, body, 1000, save);
  vi.runOnlyPendingTimers(); expect(pane.scrollTop).toBe(0);
  control.save(); expect(save).toHaveBeenLastCalledWith(1000);
  height = 2702; resized(); vi.runOnlyPendingTimers(); expect(pane.scrollTop).toBe(1000);
  control.dispose(); expect(save).toHaveBeenLastCalledWith(1000);
});
it('stops correction when the user scrolls or navigates', () => {
  const pane = document.createElement('div'), body = document.createElement('article'); pane.append(body); document.body.append(pane);
  Object.defineProperties(pane, { scrollHeight: { get: () => 3000 }, clientHeight: { get: () => 620 } });
  const save = vi.fn(); const control = restoreReadingPosition(pane, body, 1000, save);
  vi.runOnlyPendingTimers(); pane.dispatchEvent(new Event('wheel')); pane.scrollTop = 235;
  resized(); vi.runOnlyPendingTimers(); expect(pane.scrollTop).toBe(235);
  control.dispose(); expect(save).toHaveBeenLastCalledWith(235);
});
it('finds across inline formatting, excludes UI and opens a range in details', () => {
  const body = document.createElement('article'); body.innerHTML = '<p>Some <strong>formatted</strong> text</p><button>formatted</button><details><summary>More</summary><p>formatted</p></details>';
  document.body.append(body);
  expect(findTextRanges(body, 'Some formatted text')).toHaveLength(1);
  expect(findTextRanges(body, 'formatted')).toHaveLength(2);
});
it('keeps the target section aligned when an image above it loads, until user input', () => {
  const pane = document.createElement('div'), body = document.createElement('article'), target = document.createElement('h2');
  body.append(target); pane.append(body); document.body.append(pane);
  Object.defineProperties(pane, { scrollHeight: { get: () => 4000 }, clientHeight: { get: () => 620 } });
  let targetTop = 300;
  target.getBoundingClientRect = () => ({ top: targetTop - pane.scrollTop }) as DOMRect;
  const control = restoreReadingPosition(pane, body, 0, vi.fn());
  control.follow(target); expect(pane.scrollTop).toBe(288);
  targetTop = 2000; resized(); vi.runOnlyPendingTimers(); expect(pane.scrollTop).toBe(1988);
  pane.dispatchEvent(new Event('touchstart')); pane.scrollTop = 500;
  targetTop = 2400; resized(); vi.runOnlyPendingTimers(); expect(pane.scrollTop).toBe(500);
  control.dispose();
});
