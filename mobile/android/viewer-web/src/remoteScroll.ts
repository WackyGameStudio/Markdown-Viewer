import type { ViewerKind } from './bridge';

const panes: Partial<Record<ViewerKind, string>> = {
  markdown: '.markdown-scroll', word: '.office-stage', pdf: '.pdf-stage', image: '.image-stage',
};

function blocked(root: HTMLElement): boolean {
  return document.hidden || !root.isConnected ||
    !!root.querySelector('[role="dialog"], .lightbox, .password-dialog') ||
    !!document.activeElement?.matches('input, textarea, select, [contenteditable]:not([contenteditable="false"])') ||
    !!window.getSelection()?.toString().trim();
}

/** Scroll the nested reader viewport. Rapid swipes accumulate; touch/navigation cancels animation. */
export class RemoteScroller {
  private pane: HTMLElement | null = null;
  private target = 0;
  private direction = 0;
  private frame: number | null = null;
  private readonly interruptEvents = ['pointerdown', 'touchstart', 'wheel', 'keydown', 'reader-navigation', 'reader-fragment', 'visibilitychange'];

  cancel = (): void => {
    if (this.frame !== null) cancelAnimationFrame(this.frame);
    this.frame = null;
    this.pane = null;
    this.interruptEvents.forEach(event => document.removeEventListener(event, this.cancel, true));
    window.removeEventListener('blur', this.cancel);
  };

  scroll(root: HTMLElement, kind: ViewerKind, direction: number): boolean {
    const selector = panes[kind];
    if (!selector || (direction !== 1 && direction !== -1) || blocked(root)) { this.cancel(); return false; }
    const pane = root.querySelector<HTMLElement>(selector);
    if (!pane || pane.clientHeight <= 0) return false;
    const from = pane.scrollTop;
    const base = this.pane === pane && this.direction === direction ? this.target : from;
    const target = Math.min(Math.max(0, pane.scrollHeight - pane.clientHeight), Math.max(0, base + direction * pane.clientHeight * 0.5));
    this.cancel();
    // Release delayed image/heading restoration before moving, so it cannot undo remote input.
    pane.dispatchEvent(new Event('reader-navigation', { bubbles: true }));
    if (target === from) return false;
    if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) { pane.scrollTop = target; return true; }
    this.pane = pane;
    this.target = target;
    this.direction = direction;
    const started = performance.now();
    const tick = (now: number) => {
      if (!pane.isConnected || blocked(root)) { this.cancel(); return; }
      const fraction = Math.min(1, Math.max(0, (now - started) / 180));
      pane.scrollTop = from + (target - from) * (1 - (1 - fraction) ** 3);
      if (fraction < 1) this.frame = requestAnimationFrame(tick);
      else this.cancel();
    };
    this.interruptEvents.forEach(event => document.addEventListener(event, this.cancel, true));
    window.addEventListener('blur', this.cancel);
    this.frame = requestAnimationFrame(tick);
    return true;
  }
}
