import { useSyncExternalStore } from 'react';
import type { ViewerLanguage } from './i18n';
import type { Heading } from './markdown';
import { defaultReaderOptions, type ReaderOptions } from './reader';
import { RemoteScroller } from './remoteScroll';

export type ViewerKind = 'empty' | 'markdown' | 'image' | 'pdf' | 'word' | 'presentation';

export type ViewerGestureTrigger =
  | 'triple-tap'
  | 'three-finger-tap'
  | 'edge-left-in'
  | 'edge-right-in'
  | 'edge-top-in'
  | 'double-tap-left-top' | 'double-tap-left-middle' | 'double-tap-left-bottom'
  | 'double-tap-right-top' | 'double-tap-right-middle' | 'double-tap-right-bottom';

export interface ViewerGestureSettings {
  threeFingerTap: boolean;
  tripleTap: boolean;
  pinchZoom: boolean;
  edgeLeft: boolean;
  edgeRight: boolean;
  edgeTop: boolean;
  zoneTaps?: ViewerGestureTrigger[];
  doubleTapTimeout?: number;
  tapRadius?: number;
  touchSlop?: number;
  touchExploration?: boolean;
}

export type ViewerViewState =
  | { kind: 'markdown'; scrollTop: number; fontScale?: number }
  | { kind: 'image'; zoom: number; rotation: number }
  | { kind: 'pdf'; page: number; zoom: number; rotation: number }
  | { kind: 'word'; scrollTop: number; zoom: number }
  | { kind: 'presentation'; slide: number; zoom: number };

export interface ViewerPayload {
  language: ViewerLanguage;
  kind: ViewerKind;
  name: string;
  activePath: string;
  content: string;
  resourceUrl: string;
  contentWidth: number;
  legacyOffice: boolean;
  dark: boolean;
  focusMode: boolean;
  viewerControlsVisible: boolean;
  gestures: ViewerGestureSettings;
  viewState: ViewerViewState | null;
  fragment?: string | null;
  navigationId?: number;
  reader?: ReaderOptions;
  bookmarks?: { fragment: string; title: string }[];
  findQuery?: string;
}

interface AndroidBridge {
  ready(): void;
  resolveResource(activePath: string, reference: string): string;
  openDocument(activePath: string, reference: string): void;
  openExternal(url: string): void;
  saveViewState(activePath: string, serializedState: string): void;
  requestTrigger(trigger: ViewerGestureTrigger): void;
  reportOutline?(activePath: string, serialized: string): void;
  reportHeading?(activePath: string, id: string): void;
  updateReaderOptions?(serialized: string): void;
  copyText?(text: string): boolean;
  toggleDocumentBookmark?(activePath: string, fragment: string, title: string): void;
  printDocument?(): void;
  exportHtml?(activePath: string, html: string): void;
}

declare global {
  interface Window {
    AndroidBridge?: AndroidBridge;
    MarkdownViewer: {
      setDocument(payload: ViewerPayload): void;
      scrollToHeading(id: string): void;
      scrollDocument(direction: number, expectedPath: string, navigationId: number): boolean;
    };
  }
}

const emptyPayload: ViewerPayload = {
  language: 'ko',
  kind: 'empty',
  name: '',
  activePath: '',
  content: '',
  resourceUrl: '',
  contentWidth: 900,
  legacyOffice: false,
  dark: false,
  focusMode: false,
  viewerControlsVisible: true,
  gestures: {
    threeFingerTap: false,
    tripleTap: false,
    pinchZoom: false,
    edgeLeft: false,
    edgeRight: false,
    edgeTop: false,
  },
  viewState: null,
  reader: defaultReaderOptions,
  bookmarks: [],
};

let currentPayload = emptyPayload;
const remoteScroller = new RemoteScroller();
const listeners = new Set<(payload: ViewerPayload) => void>();

interface ViewTransitionHandle {
  finished: Promise<void>;
  skipTransition?: () => void;
}

interface ViewTransitionDocument {
  startViewTransition?: (update: () => void) => ViewTransitionHandle;
}

let activeViewTransition: ViewTransitionHandle | null = null;

function syncViewportHeight(): void {
  if (typeof document === 'undefined' || typeof window === 'undefined') return;
  document.documentElement.style.setProperty('--viewer-height', `${window.innerHeight}px`);
}

if (typeof window !== 'undefined' && typeof document !== 'undefined') {
  syncViewportHeight();
  window.addEventListener('resize', syncViewportHeight);

  window.MarkdownViewer = {
    setDocument(payload) {
      remoteScroller.cancel();
      syncViewportHeight();
      document.querySelector('.markdown-scroll')?.dispatchEvent(new Event('reader-save'));
      const nextPayload = { ...emptyPayload, ...payload };
      let committed = false;
      const commit = () => {
        if (committed) return;
        committed = true;
        currentPayload = nextPayload;
        const selectedTheme = currentPayload.reader?.theme;
        document.documentElement.dataset.theme = selectedTheme && selectedTheme !== 'system' ? selectedTheme : currentPayload.dark ? 'dark' : 'light';
        listeners.forEach((listener) => listener(currentPayload));
      };
      const transitionDocument = document as unknown as ViewTransitionDocument;
      const shouldAnimate =
        currentPayload.activePath.length > 0 &&
        nextPayload.activePath.length > 0 &&
        currentPayload.activePath !== nextPayload.activePath &&
        typeof transitionDocument.startViewTransition === 'function';
      if (!shouldAnimate) {
        commit();
        return;
      }
      activeViewTransition?.skipTransition?.();
      try {
        const transition = transitionDocument.startViewTransition!.call(document, commit);
        activeViewTransition = transition;
        void transition.finished
          .catch(() => undefined)
          .finally(() => {
            if (activeViewTransition === transition) activeViewTransition = null;
          });
      } catch {
        commit();
      }
    },
    scrollToHeading(id) {
      remoteScroller.cancel();
      const pane = document.querySelector<HTMLElement>('.markdown-scroll');
      if (!pane) return;
      pane.dispatchEvent(new CustomEvent('reader-fragment', { detail: id }));
    },
    scrollDocument(direction, expectedPath, navigationId) {
      const root = document.querySelector<HTMLElement>('.viewer-root');
      if (!root || currentPayload.activePath !== expectedPath || root.dataset.activePath !== expectedPath ||
        Number(root.dataset.navigationId) !== navigationId) return false;
      return remoteScroller.scroll(root, currentPayload.kind, direction);
    },
  };
}

export function useViewerPayload(): ViewerPayload {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
    () => currentPayload,
    () => currentPayload,
  );
}

export function resolveResource(activePath: string, reference: string): string {
  return typeof window !== 'undefined' ? (window.AndroidBridge?.resolveResource(activePath, reference) ?? '') : '';
}

export function openDocument(activePath: string, reference: string): void {
  if (typeof window !== 'undefined') window.AndroidBridge?.openDocument(activePath, reference);
}

export function openExternal(url: string): void {
  if (typeof window !== 'undefined') window.AndroidBridge?.openExternal(url);
}

export function saveViewState(activePath: string, viewState: ViewerViewState): void {
  if (typeof window !== 'undefined') {
    window.AndroidBridge?.saveViewState(activePath, JSON.stringify(viewState));
  }
}

export function requestTrigger(trigger: ViewerGestureTrigger): void {
  if (typeof window !== 'undefined') {
    document.querySelector('.markdown-scroll')?.dispatchEvent(new Event('reader-save'));
    window.AndroidBridge?.requestTrigger(trigger);
  }
}

export function reportOutline(activePath: string, headings: Heading[]) {
  window.AndroidBridge?.reportOutline?.(activePath, JSON.stringify(headings));
}

export function reportHeading(activePath: string, id: string) {
  window.AndroidBridge?.reportHeading?.(activePath, id);
}

export function updateReaderOptions(options: ReaderOptions) {
  window.AndroidBridge?.updateReaderOptions?.(JSON.stringify(options));
}

export async function copyText(value: string) {
  if (window.AndroidBridge?.copyText) {
    if (!window.AndroidBridge.copyText(value)) throw new Error('Clipboard unavailable');
  } else await navigator.clipboard.writeText(value);
}
