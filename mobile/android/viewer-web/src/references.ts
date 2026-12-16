export type DocumentKind =
  | 'markdown'
  | 'image'
  | 'pdf'
  | 'video'
  | 'word'
  | 'presentation'
  | 'html';

export function documentKindFromReference(reference: string): DocumentKind | null {
  let path = stripDocumentReferenceSuffix(reference).toLowerCase();
  try { path = decodeURIComponent(path).toLowerCase(); } catch { /* Keep literal percent filenames. */ }
  if (/\.(md|markdown|mdown)$/.test(path)) return 'markdown';
  if (/\.(png|jpe?g|gif|webp|svg|bmp|avif|ico)$/.test(path)) return 'image';
  if (path.endsWith('.pdf')) return 'pdf';
  if (/\.(mp4|m4v|webm|mkv|mov)$/.test(path)) return 'video';
  if (/\.(doc|docx)$/.test(path)) return 'word';
  if (/\.(ppt|pptx)$/.test(path)) return 'presentation';
  if (/\.(html?|xhtml)$/.test(path)) return 'html';
  return null;
}

export function isExternalReference(reference: string): boolean {
  return /^(https?:|mailto:|tel:)/i.test(reference) || reference.startsWith('//');
}

export function isDirectImageSource(reference: string): boolean {
  return /^(https?:|blob:|data:image\/)/i.test(reference) || reference.startsWith('//');
}

export function stripDocumentReferenceSuffix(value: string): string { return value.split(/[?#]/, 1)[0]; }

export function getReferenceFragment(value: string): string | undefined {
  const index = value.indexOf('#');
  if (index < 0) return undefined;
  const fragment = value.slice(index + 1);
  try { return decodeURIComponent(fragment); } catch { return fragment; }
}

export function isSafeReference(value: string, image = false): boolean {
  if (/[\u0000-\u001f\u007f]/.test(value)) return false;
  const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(value.trim())?.[1]?.toLowerCase();
  if (!scheme) return true;
  if (image) return ['http', 'https', 'blob'].includes(scheme) || /^data:image\/(?:png|jpeg|gif|webp|avif|svg\+xml|x-icon);/i.test(value);
  return ['http', 'https', 'mailto', 'tel'].includes(scheme);
}
