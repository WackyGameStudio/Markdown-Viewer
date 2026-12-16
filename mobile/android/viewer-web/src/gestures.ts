import { type RefObject, useEffect, useRef } from 'react';
import { requestTrigger, type ViewerGestureSettings, type ViewerGestureTrigger } from './bridge';
import { classifyTapZone, distance, ZoneTapSequence, type Point, type ZoneTap } from './zoneTaps';

export function classifyEdgeSwipe(
  viewport: { width: number; height: number }, start: Point, end: Point,
  settings: Pick<ViewerGestureSettings, 'edgeLeft' | 'edgeRight' | 'edgeTop'>,
): ViewerGestureTrigger | null {
  const dx = end.x - start.x, dy = end.y - start.y;
  if (settings.edgeLeft && start.x <= 32 && dx >= 72 && Math.abs(dx) > Math.abs(dy) * 1.25) return 'edge-left-in';
  if (settings.edgeRight && start.x >= viewport.width - 32 && dx <= -72 && Math.abs(dx) > Math.abs(dy) * 1.25) return 'edge-right-in';
  if (settings.edgeTop && start.y <= 32 && dy >= 72 && Math.abs(dy) > Math.abs(dx) * 1.25) return 'edge-top-in';
  return null;
}

// Use the visible reading surface, not the toolbar or a scaled page/image inside it.
const surfaces = '.markdown-scroll, .image-stage, .pdf-stage, .office-stage';
const controls = 'a, button, input, textarea, select, summary, video, [role="button"], [role="dialog"], [contenteditable]:not([contenteditable="false"]), .viewer-toolbar, .reader-toolbar, .find-bar, .lightbox, .password-dialog';
function readingSurface(root: HTMLElement, target: EventTarget | null, excludeImages = true): HTMLElement | null {
  if (!(target instanceof Element) || target.closest(controls) || excludeImages && target.closest('img') || root.querySelector('[role="dialog"], .lightbox, .password-dialog') || !window.getSelection()?.isCollapsed) return null;
  const surface = target.closest<HTMLElement>(surfaces);
  return surface && root.contains(surface) ? surface : null;
}
function zoneAt(surface: HTMLElement, point: Point): ZoneTap | null {
  const r = surface.getBoundingClientRect();
  return classifyTapZone(r.width, r.height, { x: point.x - r.left, y: point.y - r.top });
}

export function useViewerGestures(rootRef: RefObject<HTMLElement | null>, settings: ViewerGestureSettings, documentKey = ''): void {
  const sequence = useRef(new ZoneTapSequence());
  const suppressed = useRef({ until: 0, point: { x: 0, y: 0 } });
  // Saving scroll position sends a fresh payload. That must not reset a tap in progress.
  const settingsKey = JSON.stringify(settings);
  useEffect(() => {
    const root = rootRef.current;
    const config: ViewerGestureSettings = JSON.parse(settingsKey);
    sequence.current.cancel();
    if (!root || config.touchExploration) return;
    type Track = { start: Point; startedAt: number; surface: HTMLElement | null; zone: ZoneTap | null };
    const active = new Map<number, Track>();
    let maxCount = 0, groupStartedAt = 0, moved = false, excluded = false;
    let edgeTouch: { start: Point; triggered: boolean } | null = null;
    const cancel = () => { sequence.current.cancel(); moved = true; edgeTouch = null; };
    const emit = (trigger: ViewerGestureTrigger, point: Point) => {
      suppressed.current = { until: performance.now() + 500, point };
      requestTrigger(trigger);
    };
    const onDown = (event: PointerEvent) => {
      if (event.pointerType !== 'touch') { cancel(); return; }
      const point = { x: event.clientX, y: event.clientY }, now = performance.now();
      const surface = readingSurface(root, event.target), zone = surface ? zoneAt(surface, point) : null;
      if (!active.size) { maxCount = 0; groupStartedAt = now; moved = false; excluded = false; }
      excluded ||= !surface;
      active.set(event.pointerId, { start: point, startedAt: now, surface, zone });
      maxCount = Math.max(maxCount, active.size);
      if (maxCount > 1 || excluded) sequence.current.cancel();
      if (maxCount > 3) moved = true;
      if (!excluded && maxCount === 1 && sequence.current.isSecondTap(point, now, zone, config)) event.preventDefault();
    };
    const onMove = (event: PointerEvent) => {
      const track = active.get(event.pointerId);
      if (track && distance(track.start, { x: event.clientX, y: event.clientY }) > (config.touchSlop ?? 8)) { sequence.current.cancel(); moved = true; }
    };
    const onUp = (event: PointerEvent) => {
      const track = active.get(event.pointerId);
      if (!track) return;
      const point = { x: event.clientX, y: event.clientY }, now = performance.now();
      if (distance(track.start, point) > (config.touchSlop ?? 8)) cancel();
      const surface = readingSurface(root, event.target);
      if (!surface || surface !== track.surface) excluded = true;
      if (maxCount === 1) {
        if (!moved && !excluded && now - track.startedAt <= 320 && surface && zoneAt(surface, point) === track.zone) {
          const trigger = sequence.current.complete(point, track.startedAt, now, track.zone, config);
          if (trigger) { event.preventDefault(); emit(trigger, point); }
        } else sequence.current.cancel();
      }
      active.delete(event.pointerId);
      if (!active.size && maxCount === 3 && !moved && !excluded && now - groupStartedAt <= 650 && config.threeFingerTap) {
        sequence.current.cancel(); emit('three-finger-tap', point);
      }
    };
    const onCancel = () => { cancel(); active.clear(); };
    const onClick = (event: MouseEvent) => {
      if (performance.now() < suppressed.current.until && distance(suppressed.current.point, { x: event.clientX, y: event.clientY }) <= (config.tapRadius ?? 48)) {
        event.preventDefault(); event.stopPropagation();
      }
    };
    const onTouchStart = (event: TouchEvent) => {
      if (event.touches.length !== 1 || !readingSurface(root, event.target, false)) { edgeTouch = null; return; }
      const touch = event.touches.item(0), r = root.getBoundingClientRect();
      if (!touch) return;
      const start = { x: touch.clientX - r.left, y: touch.clientY - r.top };
      edgeTouch = (config.edgeLeft && start.x <= 32 || config.edgeRight && start.x >= r.width - 32 || config.edgeTop && start.y <= 32) ? { start, triggered: false } : null;
    };
    const onTouchMove = (event: TouchEvent) => {
      if (!edgeTouch || event.touches.length !== 1) { edgeTouch = null; return; }
      const touch = event.touches.item(0), r = root.getBoundingClientRect();
      if (!touch) return;
      const end = { x: touch.clientX - r.left, y: touch.clientY - r.top };
      const trigger = classifyEdgeSwipe(r, edgeTouch.start, end, config);
      // Reserve only an inward swipe, before the browser commits to scrolling.
      const direction = classifyEdgeSwipe(r, edgeTouch.start, { x: edgeTouch.start.x + (end.x - edgeTouch.start.x) * 12, y: edgeTouch.start.y + (end.y - edgeTouch.start.y) * 12 }, config);
      if (direction || edgeTouch.triggered) event.preventDefault();
      if (trigger && !edgeTouch.triggered) {
        edgeTouch.triggered = true; moved = true; sequence.current.cancel();
        emit(trigger, { x: touch.clientX, y: touch.clientY });
      }
    };
    const onTouchEnd = () => { edgeTouch = null; };
    root.addEventListener('pointerdown', onDown, true);
    root.addEventListener('pointermove', onMove, true);
    window.addEventListener('pointerup', onUp, true);
    window.addEventListener('pointercancel', onCancel, true);
    root.addEventListener('click', onClick, true);
    root.addEventListener('dblclick', onClick, true);
    root.addEventListener('scroll', cancel, true);
    root.addEventListener('touchstart', onTouchStart, { passive: true });
    root.addEventListener('touchmove', onTouchMove, { passive: false });
    root.addEventListener('touchend', onTouchEnd, { passive: true });
    root.addEventListener('touchcancel', onTouchEnd, { passive: true });
    window.addEventListener('resize', onCancel);
    window.addEventListener('blur', onCancel);
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(onCancel);
    root.querySelectorAll(surfaces).forEach(surface => observer?.observe(surface));
    return () => {
      onCancel(); observer?.disconnect();
      root.removeEventListener('pointerdown', onDown, true);
      root.removeEventListener('pointermove', onMove, true);
      window.removeEventListener('pointerup', onUp, true);
      window.removeEventListener('pointercancel', onCancel, true);
      root.removeEventListener('click', onClick, true);
      root.removeEventListener('dblclick', onClick, true);
      root.removeEventListener('scroll', cancel, true);
      root.removeEventListener('touchstart', onTouchStart);
      root.removeEventListener('touchmove', onTouchMove);
      root.removeEventListener('touchend', onTouchEnd);
      root.removeEventListener('touchcancel', onTouchEnd);
      window.removeEventListener('resize', onCancel);
      window.removeEventListener('blur', onCancel);
    };
  }, [rootRef, settingsKey, documentKey]);
}

export function usePinchZoom(
  targetRef: RefObject<HTMLElement | null>,
  enabled: boolean,
  onScale: (factor: number) => void,
): void {
  const callback = useRef(onScale);
  callback.current = onScale;

  useEffect(() => {
    const target = targetRef.current;
    if (!target || !enabled) return undefined;
    let lastDistance = 0;

    const onTouchStart = (event: TouchEvent) => {
      if (event.touches.length === 2) lastDistance = touchDistance(event.touches);
    };
    const onTouchMove = (event: TouchEvent) => {
      if (event.touches.length !== 2) return;
      const nextDistance = touchDistance(event.touches);
      if (lastDistance > 0 && nextDistance > 0) {
        event.preventDefault();
        callback.current(nextDistance / lastDistance);
      }
      lastDistance = nextDistance;
    };
    const onTouchEnd = () => {
      lastDistance = 0;
    };

    target.addEventListener('touchstart', onTouchStart, { passive: true });
    target.addEventListener('touchmove', onTouchMove, { passive: false });
    target.addEventListener('touchend', onTouchEnd, { passive: true });
    target.addEventListener('touchcancel', onTouchEnd, { passive: true });
    return () => {
      target.removeEventListener('touchstart', onTouchStart);
      target.removeEventListener('touchmove', onTouchMove);
      target.removeEventListener('touchend', onTouchEnd);
      target.removeEventListener('touchcancel', onTouchEnd);
    };
  }, [enabled, targetRef]);
}

function touchDistance(touches: TouchList): number {
  const first = touches.item(0);
  const second = touches.item(1);
  if (!first || !second) return 0;
  return Math.hypot(second.clientX - first.clientX, second.clientY - first.clientY);
}
