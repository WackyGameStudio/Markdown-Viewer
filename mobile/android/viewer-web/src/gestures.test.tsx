// @vitest-environment jsdom
import { useRef } from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render } from '@testing-library/react';
import { useViewerGestures } from './gestures';
import { requestTrigger, type ViewerGestureSettings } from './bridge';
vi.mock('./bridge', () => ({ requestTrigger: vi.fn() }));
const settings: ViewerGestureSettings = { tripleTap:true, threeFingerTap:true, pinchZoom:false, edgeLeft:false, edgeRight:false, edgeTop:false, zoneTaps:['double-tap-left-top','double-tap-right-top'] };
let time = 0;
function Fixture({ config = settings, doc = 'one' }: { config?:ViewerGestureSettings; doc?:string }) {
  const root = useRef<HTMLDivElement>(null);
  useViewerGestures(root, config, doc);
  return <div ref={root}><div className="viewer-toolbar">Toolbar</div><div className="markdown-scroll"><p>Body</p><a href="#target">Link</a><button>Button</button><summary>Details</summary><img alt="Image"/><input/></div></div>;
}
function pointer(target:Element, type:string, x=110, y=160, id=1, pointerType='touch') {
  const event = new Event(type, { bubbles:true, cancelable:true });
  Object.assign(event, { clientX:x, clientY:y, pointerId:id, pointerType });
  fireEvent(target, event);
}
function tap(target:Element, x=110, y=160) { pointer(target,'pointerdown',x,y); time+=30; pointer(target,'pointerup',x,y); time+=100; }
beforeEach(() => {
  time = 0; vi.spyOn(performance,'now').mockImplementation(()=>time);
  vi.spyOn(HTMLElement.prototype,'getBoundingClientRect').mockReturnValue({left:100,top:100,width:400,height:600,right:500,bottom:700,x:100,y:100,toJSON:()=>({})});
});
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.clearAllMocks(); });
it('uses local viewport coordinates and keeps a sequence across equivalent settings payloads', () => {
  const ui=render(<Fixture/>), body=ui.container.querySelector('p')!;
  tap(body); ui.rerender(<Fixture config={{...settings}}/>); tap(body);
  expect(requestTrigger).toHaveBeenCalledExactlyOnceWith('double-tap-left-top');
  ui.rerender(<Fixture doc="two"/>); tap(body); tap(body);
  expect(requestTrigger).toHaveBeenCalledTimes(1);
});
it('cancels on drag, scroll, long press, multi-touch, pointer cancel and document change', () => {
  const ui=render(<Fixture/>), body=ui.container.querySelector('p')!;
  const reset = () => { time+=1000; vi.mocked(requestTrigger).mockClear(); };
  tap(body); pointer(body,'pointerdown'); pointer(body,'pointermove',130,160); pointer(body,'pointerup',110,160); tap(body); expect(requestTrigger).not.toHaveBeenCalled(); reset();
  tap(body); fireEvent.scroll(body); tap(body); expect(requestTrigger).not.toHaveBeenCalled(); reset();
  tap(body); pointer(body,'pointerdown'); time+=400; pointer(body,'pointerup'); tap(body); expect(requestTrigger).not.toHaveBeenCalled(); reset();
  tap(body); pointer(body,'pointerdown'); pointer(body,'pointerdown',120,160,2); pointer(body,'pointerup',120,160,2); pointer(body,'pointerup'); tap(body); expect(requestTrigger).not.toHaveBeenCalled(); reset();
  tap(body); pointer(body,'pointercancel'); tap(body); expect(requestTrigger).not.toHaveBeenCalled(); reset();
  tap(body); ui.rerender(<Fixture doc="two"/>); tap(body); expect(requestTrigger).not.toHaveBeenCalled();
});
it('excludes controls, links, images, mouse, dialogs and accessibility touch exploration', () => {
  const ui=render(<Fixture/>);
  for (const node of ui.container.querySelectorAll('a,button,summary,img,input,.viewer-toolbar')) { tap(node); tap(node); tap(node); time+=1000; }
  const body=ui.container.querySelector('p')!;
  for(let n=0;n<3;n++) { pointer(body,'pointerdown',110,160,1,'mouse'); pointer(body,'pointerup',110,160,1,'mouse'); }
  const dialog=document.createElement('div'); dialog.setAttribute('role','dialog'); ui.container.firstElementChild!.append(dialog);
  tap(body); tap(body); dialog.remove();
  ui.rerender(<Fixture config={{...settings,touchExploration:true}}/>); tap(body); tap(body);
  expect(requestTrigger).not.toHaveBeenCalled();
});
it('keeps triple tap in the center and supports reassignment to the bottom right', () => {
  const ui=render(<Fixture/>), body=ui.container.querySelector('p')!;
  tap(body,300,300); tap(body,300,300); tap(body,300,300);
  expect(requestTrigger).toHaveBeenLastCalledWith('triple-tap'); time+=1000;
  ui.rerender(<Fixture config={{...settings,zoneTaps:['double-tap-right-bottom']}}/>);
  tap(body,480,650); tap(body,480,650);
  expect(requestTrigger).toHaveBeenLastCalledWith('double-tap-right-bottom');
});
it('preserves inward edge swipes on images while excluding their double taps', () => {
  const ui=render(<Fixture config={{...settings,edgeLeft:true}}/>), img=ui.container.querySelector('img')!;
  tap(img); tap(img); expect(requestTrigger).not.toHaveBeenCalled();
  const touch = (type:string,x:number) => {
    const event=new Event(type,{bubbles:true,cancelable:true});
    Object.assign(event,{touches:{length:1,item:()=>({clientX:x,clientY:300})}});
    fireEvent(img,event); return event;
  };
  touch('touchstart',110);
  expect(touch('touchmove',120).defaultPrevented).toBe(true);
  touch('touchmove',210);
  expect(requestTrigger).toHaveBeenCalledExactlyOnceWith('edge-left-in');
});
