import { describe, expect, it } from 'vitest';
import { classifyTapZone, ZoneTapSequence, type ZoneTap } from './zoneTaps';
import type { ViewerGestureSettings } from './bridge';

const settings: ViewerGestureSettings = { tripleTap: true, threeFingerTap: false, pinchZoom: false, edgeLeft: false, edgeRight: false, edgeTop: false,
  zoneTaps: ['double-tap-left-top', 'double-tap-right-top'] };
describe('zone tap sequencing', () => {
  it('divides the viewport into six edge regions with an untouched center', () => {
    for (const [x, side] of [[0, 'left'], [75, 'right']] as const) {
      [0, 100, 299].forEach((y, row) => expect(classifyTapZone(100, 300, { x, y })).toBe(`double-tap-${side}-${['top', 'middle', 'bottom'][row]}`));
    }
    for (const point of [{ x:25,y:0 },{ x:74,y:299 },{ x:100,y:0 },{ x:0,y:300 },{ x:-1,y:0 },{ x:NaN,y:0 }]) expect(classifyTapZone(100,300,point)).toBeNull();
  });
  it('gives an assigned double tap priority and suppresses the rest of a rapid burst across cancellation', () => {
    const sequence = new ZoneTapSequence();
    const tap = (at: number) => sequence.complete({x:10,y:10},at,at+30,'double-tap-left-top',settings);
    expect(tap(0)).toBeNull(); expect(tap(130)).toBe('double-tap-left-top');
    sequence.cancel(); expect(tap(260)).toBeNull(); expect(tap(390)).toBeNull(); expect(tap(520)).toBeNull();
    expect(tap(1100)).toBeNull(); expect(tap(1230)).toBe('double-tap-left-top');
  });
  it('keeps triple tap in unassigned regions and the center', () => {
    for (const zone of [null, 'double-tap-left-middle' as ZoneTap]) {
      const sequence = new ZoneTapSequence();
      const tap = (at:number) => sequence.complete({x:10,y:10},at,at+30,zone,settings);
      expect(tap(0)).toBeNull(); expect(tap(130)).toBeNull(); expect(tap(260)).toBe('triple-tap');
    }
  });
  it('starts over after slow taps, different regions, distance or cancellation', () => {
    const sequence = new ZoneTapSequence();
    const tap = (at:number, x=10, zone:ZoneTap='double-tap-left-top') => sequence.complete({x,y:10},at,at+30,zone,settings);
    expect(tap(0)).toBeNull(); expect(tap(400)).toBeNull(); expect(tap(500,10,'double-tap-right-top')).toBeNull();
    expect(tap(600,80,'double-tap-right-top')).toBeNull();
    sequence.cancel(); expect(tap(700,80,'double-tap-right-top')).toBeNull(); expect(tap(800,80,'double-tap-right-top')).toBe('double-tap-right-top');
  });
});
