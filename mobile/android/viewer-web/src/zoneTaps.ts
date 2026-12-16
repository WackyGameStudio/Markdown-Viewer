import type { ViewerGestureSettings, ViewerGestureTrigger } from './bridge';

export type Point = { x: number; y: number };
export type ZoneTap = Extract<ViewerGestureTrigger, `double-tap-${string}`>;
const left: ZoneTap[] = ['double-tap-left-top', 'double-tap-left-middle', 'double-tap-left-bottom'];
const right: ZoneTap[] = ['double-tap-right-top', 'double-tap-right-middle', 'double-tap-right-bottom'];
export const distance = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y);

export function classifyTapZone(width: number, height: number, point: Point): ZoneTap | null {
  if (width <= 0 || height <= 0 || !Number.isFinite(point.x) || !Number.isFinite(point.y) ||
    point.x < 0 || point.y < 0 || point.x >= width || point.y >= height) return null;
  const row = Math.min(2, Math.floor(point.y / height * 3));
  return point.x < width * .25 ? left[row] : point.x >= width * .75 ? right[row] : null;
}

export class ZoneTapSequence {
  private mode: ViewerGestureTrigger | null = null;
  private zone: ZoneTap | null = null;
  private lastPoint: Point = { x: 0, y: 0 };
  private lastUp = -Infinity;
  private count = 0;
  private burstPoint: Point = { x: 0, y: 0 };
  private burstUp: number | null = null;
  cancel() { this.mode = null; this.zone = null; this.count = 0; this.lastUp = -Infinity; }
  isSecondTap(point: Point, downAt: number, zone: ZoneTap | null, settings: ViewerGestureSettings): boolean {
    return !!zone && !!settings.zoneTaps?.includes(zone) && this.count === 1 && this.mode === zone && this.zone === zone &&
      downAt >= this.lastUp && downAt - this.lastUp <= (settings.doubleTapTimeout ?? 300) && distance(point, this.lastPoint) <= (settings.tapRadius ?? 48);
  }
  complete(point: Point, downAt: number, upAt: number, zone: ZoneTap | null, settings: ViewerGestureSettings): ViewerGestureTrigger | null {
    const radius = settings.tapRadius ?? 48;
    if (this.burstUp !== null && downAt >= this.burstUp && downAt - this.burstUp <= 460 && distance(point, this.burstPoint) <= radius) {
      this.burstUp = upAt; this.cancel(); return null;
    }
    this.burstUp = null;
    const mode = zone && settings.zoneTaps?.includes(zone) ? zone : settings.tripleTap ? 'triple-tap' : null;
    if (!mode) { this.cancel(); return null; }
    const timeout = mode === 'triple-tap' ? 460 : settings.doubleTapTimeout ?? 300;
    const continues = this.count > 0 && this.mode === mode && this.zone === zone && downAt >= this.lastUp &&
      downAt - this.lastUp <= timeout && distance(point, this.lastPoint) <= radius;
    this.count = continues ? this.count + 1 : 1;
    this.mode = mode; this.zone = zone; this.lastPoint = point; this.lastUp = upAt;
    if (this.count < (mode === 'triple-tap' ? 3 : 2)) return null;
    this.burstPoint = point; this.burstUp = upAt; this.cancel(); return mode;
  }
}
