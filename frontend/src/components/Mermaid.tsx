import { useEffect, useRef, useState, type MouseEvent } from 'react';
import mermaid from 'mermaid';
import DOMPurify from 'dompurify';

// Mermaid's configuration is global; serialize render/configure pairs across diagrams.
let queue = Promise.resolve();
let sequence = 0;

export default function Mermaid({ chart, theme = 'dark', onLink }: { chart: string; theme?: 'dark' | 'light'; onLink?: (href: string, event: MouseEvent<HTMLElement>) => void }) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    let cancelled = false;
    const id = `mdv-mermaid-${++sequence}`;
    container.replaceChildren();
    setError('');
    queue = queue.then(async () => {
      if (cancelled) return;
      try {
        mermaid.initialize({ startOnLoad: false, theme: theme === 'light' ? 'default' : 'dark', securityLevel: 'strict', suppressErrorRendering: true, fontFamily: 'inherit' });
        const { svg, bindFunctions } = await mermaid.render(id, chart);
        if (cancelled) return;
        container.innerHTML = DOMPurify.sanitize(svg, {
          ADD_TAGS: ['foreignObject'],
          ADD_ATTR: ['dominant-baseline'],
          // Mermaid labels switch from SVG to HTML inside foreignObject.
          // Allowing the tag alone preserves an empty box but removes its text.
          HTML_INTEGRATION_POINTS: { foreignobject: true },
        });
        bindFunctions?.(container);
      } catch (reason) {
        if (!cancelled) setError(reason instanceof Error ? reason.message : String(reason));
      } finally {
        document.getElementById(`d${id}`)?.remove();
      }
    });
    return () => {
      cancelled = true;
      container.replaceChildren();
      document.querySelectorAll<HTMLElement>('.mermaidTooltip').forEach(tooltip => {
        tooltip.style.opacity = '0';
        if (!document.querySelector('.mermaid-render svg')) tooltip.remove();
      });
    };
  }, [chart, theme]);
  return <figure className="mermaid-figure">
    <div className="mermaid-render" ref={containerRef} onClick={event => {
      const link = (event.target as Element).closest('a');
      const href = link?.getAttribute('href') || link?.getAttribute('xlink:href');
      if (href) onLink?.(href, event);
    }} />
    {error && <div className="mermaid-error" role="alert"><strong>Unable to render Mermaid diagram</strong><pre>{error}</pre><details><summary>Diagram source</summary><pre>{chart}</pre></details></div>}
  </figure>;
}
