import readerCSS from '../App.css?inline';
import documentCSS from '../reader.css?inline';
import katexCSS from 'katex/dist/katex.min.css?inline';
import { isExternalReference, stripDocumentReferenceSuffix, getReferenceFragment } from './documents';
import { resolveLocalDocumentPath } from './imagePaths';

function asDataURL(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(String(reader.result)); reader.onerror = reject; reader.readAsDataURL(blob); });
}

export async function createHTMLExport(body: HTMLElement, source: string, theme: string): Promise<string> {
  if (body.querySelector('.markdown-image-state:not(.markdown-image-error)')) throw new Error('Images are still loading. Try exporting again in a moment.');
  const clone = body.cloneNode(true) as HTMLElement;
  clone.querySelectorAll('.code-copy').forEach(button => button.remove());
  clone.querySelectorAll('details').forEach(details => { details.open = true; });
  clone.querySelectorAll('img').forEach(image => { image.loading = 'eager'; image.removeAttribute('role'); image.removeAttribute('tabindex'); });
  clone.querySelectorAll<HTMLAnchorElement>('a[href]').forEach(link => {
    const href = link.getAttribute('href') || '';
    if (href.startsWith('#') || isExternalReference(href)) return;
    try {
      const path = resolveLocalDocumentPath(stripDocumentReferenceSuffix(href), source).replace(/\\/g, '/');
      const encoded = path.split('/').map((part, index) => index === 0 && /^[a-z]:$/i.test(part) ? part : encodeURIComponent(part)).join('/');
      const fragment = getReferenceFragment(href);
      link.href = `${path.startsWith('//') ? 'file:' : 'file:///'}${encoded}${fragment ? '#' + encodeURIComponent(fragment) : ''}`;
    } catch { link.removeAttribute('href'); }
  });
  let css = readerCSS + '\n' + documentCSS + '\n' + katexCSS;
  const urls = [...new Set([...css.matchAll(/url\(\s*["']?([^\s"')]+)["']?\s*\)/g)].map(match => match[1]))].filter(url => !url.startsWith('data:') && !url.startsWith('#'));
  const assets = await Promise.all(urls.map(async url => {
    const response = await fetch(new URL(url, window.location.href));
    if (!response.ok) throw new Error('Unable to embed export font assets');
    return [url, await asDataURL(await response.blob())] as const;
  }));
  for (const [url, data] of assets) css = css.split(url).join(data);
  const title = document.createElement('title'); title.textContent = source.split(/[\\/]/).pop() || 'Markdown document';
  const variables = getComputedStyle(body);
  const fontSize = variables.fontSize;
  const lineHeight = variables.lineHeight;
  return `<!doctype html><html lang="en" data-theme="${theme === 'light' ? 'light' : 'dark'}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">${title.outerHTML}<style>${css.replace(/<\/style/gi, '<\\/style')}\nbody{margin:0;padding:32px;background:var(--bg-primary);color:var(--text-primary);font-family:var(--font-main)}.markdown-body{font-size:${fontSize};line-height:${lineHeight};max-width:1000px;margin:auto}.markdown-body img{cursor:auto}@media print{body{padding:0}}</style></head><body>${clone.outerHTML}</body></html>`;
}
