import { Children, isValidElement, lazy, memo, Suspense, useLayoutEffect, useMemo, useRef, useState, type ReactNode, type MouseEvent } from 'react';
import ReactMarkdown from 'react-markdown';
import rehypeHighlight from 'rehype-highlight';
import rehypeRaw from 'rehype-raw';
import rehypeSanitize from 'rehype-sanitize';
import rehypeKatex from 'rehype-katex';
import remarkGfm from 'remark-gfm';
import remarkMath from 'remark-math';
import remarkFrontmatter from 'remark-frontmatter';
import remarkEmoji from 'remark-emoji';
import remarkWikiLink from 'remark-wiki-link';
import { remarkDefinitionList, defListHastHandlers } from 'remark-definition-list';
import type { PluggableList } from 'unified';
import { BrowserOpenURL, ClipboardSetText } from '../../wailsjs/runtime/runtime';
import MarkdownImage, { MarkdownLinkContext } from './MarkdownImage';
import { getDocumentKindFromPath, getReferenceFragment, isExternalReference, isSafeReference, stripDocumentReferenceSuffix, type DocumentTarget } from '../utils/documents';
import { resolveLocalDocumentPath } from '../utils/imagePaths';
import { markdownSchema, rehypeDocument, remarkDocument, wikiReference, type Heading } from '../utils/markdown';
import 'katex/dist/katex.min.css';

const Mermaid = lazy(() => import('./Mermaid'));

interface MarkdownDocumentViewerProps {
  activeFile: string;
  content: string;
  extended?: boolean;
  theme?: 'light' | 'dark';
  wrapCode?: boolean;
  onNavigate: (target: DocumentTarget) => void;
  onOpenLightbox: (src: string, alt: string) => void;
  onOutline?: (headings: Heading[]) => void;
  onNotice?: (message: string) => void;
}

function plainText(children: ReactNode): string {
  return Children.toArray(children).map(child => isValidElement<{ children?: ReactNode }>(child) ? plainText(child.props.children) : String(child)).join('');
}

function CodeBlock({ children, wrap }: { children: ReactNode; wrap: boolean }) {
  const [message, setMessage] = useState('Copy');
  return <div className={`code-block ${wrap ? 'code-wrap' : ''}`}>
    <button className="code-copy" onClick={async () => {
      try {
        const value = plainText(children).replace(/\n$/, '');
        if ('runtime' in window) {
          if (!await ClipboardSetText(value)) throw new Error('Clipboard unavailable');
        } else await navigator.clipboard.writeText(value);
        setMessage('Copied');
      } catch { setMessage('Copy failed'); }
    }}>{message}</button>
    <pre>{children}</pre>
  </div>;
}

function MarkdownDocumentViewer({ activeFile, content, extended = false, theme = 'dark', wrapCode = false, onNavigate, onOpenLightbox, onOutline, onNotice }: MarkdownDocumentViewerProps) {
  const bodyRef = useRef<HTMLDivElement>(null);
  const callbacks = useRef({ onNavigate, onOpenLightbox, onOutline, onNotice });
  callbacks.current = { onNavigate, onOpenLightbox, onOutline, onNotice };
  useLayoutEffect(() => {
    const headings = [...(bodyRef.current?.querySelectorAll<HTMLElement>('[data-heading-text]') || [])].map(node => ({
      id: node.id, text: node.dataset.headingText || '', level: Number(node.tagName[1]),
    }));
    callbacks.current.onOutline?.(headings);
  }, [activeFile, content, extended]);

  const rendered = useMemo(() => {
    const followLink = (href: string, event: MouseEvent<HTMLElement>) => {
      if (!href || !isSafeReference(href)) { event.preventDefault(); return; }
      if (isExternalReference(href)) {
        if ('runtime' in window) { event.preventDefault(); BrowserOpenURL(href.startsWith('//') ? `https:${href}` : href); }
        return;
      }
      event.preventDefault();
      if (href.startsWith('#')) {
        callbacks.current.onNavigate({ path: activeFile, kind: 'markdown', fragment: getReferenceFragment(href) || '' }); return;
      }
      const kind = getDocumentKindFromPath(href);
      if (!kind) { callbacks.current.onNotice?.(`Unsupported document link: ${href}`); return; }
      try {
        callbacks.current.onNavigate({ path: resolveLocalDocumentPath(stripDocumentReferenceSuffix(href), activeFile), kind, fragment: getReferenceFragment(href) });
      } catch (error) { callbacks.current.onNotice?.(`Cannot open link: ${String(error)}`); }
    };
    const remarkPlugins: PluggableList = [
      [remarkGfm, { singleTilde: !extended }], remarkFrontmatter, remarkMath,
      [remarkEmoji, { accessible: true }], remarkDefinitionList,
      ...(extended ? [[remarkWikiLink, { pageResolver: (name: string) => [name], hrefTemplate: wikiReference, aliasDivider: '|', wikiLinkClassName: 'wiki-link', newClassName: 'wiki-link' }] as PluggableList[number]] : []),
      [remarkDocument, { extended }],
    ];
    return <ReactMarkdown remarkPlugins={remarkPlugins}
      remarkRehypeOptions={{ handlers: defListHastHandlers }}
      rehypePlugins={[rehypeRaw, [rehypeSanitize, markdownSchema], rehypeDocument, [rehypeHighlight, { detect: false }], [rehypeKatex, { strict: false, throwOnError: false }]]}
      urlTransform={(url, key) => isSafeReference(url, key === 'src') ? url : undefined}
      components={{
        img: ({ node, ...props }) => <MarkdownImage {...props} activeFile={activeFile} onOpenLightbox={(src, alt) => callbacks.current.onOpenLightbox(src, alt)} />,
        table: ({ node, ...props }) => <div className="markdown-table-scroll" role="region" aria-label="Table" tabIndex={0}><table {...props} /></div>,
        pre: ({ node, children }) => {
          const code = Children.toArray(children)[0];
          if (isValidElement<{ className?: string; children?: ReactNode }>(code) && /(?:^|\s)language-mermaid(?:\s|$)/.test(code.props.className || '')) {
            return <Suspense fallback={<div role="status">Rendering diagram…</div>}><Mermaid chart={plainText(code.props.children).replace(/\n$/, '')} theme={theme} onLink={followLink} /></Suspense>;
          }
          return <CodeBlock wrap={wrapCode}>{children}</CodeBlock>;
        },
        a: ({ node, children, ...props }) => {
          const href = props.href || '';
          const external = isExternalReference(href);
          return <a {...props} target={external ? '_blank' : undefined} rel={external ? 'noopener noreferrer' : undefined} onClick={event => followLink(href, event)}><MarkdownLinkContext.Provider value={true}>{children}</MarkdownLinkContext.Provider></a>;
        },
      }}>{content}</ReactMarkdown>;
  }, [activeFile, content, extended, theme, wrapCode]);

  return <div className="markdown-container"><div className="markdown-body" ref={bodyRef}>{rendered}</div></div>;
}

export default memo(MarkdownDocumentViewer);
