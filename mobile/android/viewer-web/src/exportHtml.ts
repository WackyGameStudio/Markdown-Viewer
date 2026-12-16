import baseCSS from './styles.css?inline';
import readerCSS from './reader.css?inline';
import katexCSS from 'katex/dist/katex.min.css?inline';

function asDataURL(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(String(reader.result)); reader.onerror = reject; reader.readAsDataURL(blob); });
}

export async function createReaderHtml(body: HTMLElement, name: string, dark: boolean): Promise<string> {
  const clone = body.cloneNode(true) as HTMLElement;
  clone.querySelectorAll('.code-copy').forEach(node => node.remove());
  clone.querySelectorAll('details').forEach(node => { node.open = true; });
  // Only embed assets already authorized by Android's document resource boundary.
  for (const image of clone.querySelectorAll('img')) {
    image.loading = 'eager'; image.removeAttribute('role'); image.removeAttribute('tabindex');
    const url = new URL(image.src, window.location.href);
    if (url.origin === window.location.origin && !url.protocol.startsWith('data')) {
      const response = await fetch(url);
      if (!response.ok) throw new Error('Image unavailable');
      const blob = await response.blob();
      if (blob.size > 20 * 1024 * 1024) throw new Error('Image too large');
      image.src = await asDataURL(blob) + url.hash;
    }
  }
  let css = baseCSS + '\n' + readerCSS + '\n' + katexCSS;
  const urls = [...new Set([...css.matchAll(/url\(\s*["']?([^\s"')]+)["']?\s*\)/g)].map(match => match[1]))].filter(url => !url.startsWith('data:') && !url.startsWith('#'));
  for (const url of urls) {
    const response = await fetch(new URL(url, window.location.href));
    if (!response.ok) throw new Error('Font unavailable');
    css = css.split(url).join(await asDataURL(await response.blob()));
  }
  const title = document.createElement('title'); title.textContent = name;
  const html = `<!doctype html><html lang="${document.documentElement.lang || 'ko'}" data-theme="${dark ? 'dark' : 'light'}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">${title.outerHTML}<style>${css.replace(/<\/style/gi, '<\\/style')}\nhtml,body{height:auto;min-height:0;overflow:visible}body{padding:24px}.markdown-body{width:100%;max-width:1000px}img{cursor:auto!important}</style></head><body>${clone.outerHTML}</body></html>`;
  if (html.length > 40_000_000) throw new Error('Export too large');
  return html;
}
