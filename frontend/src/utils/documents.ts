export type DocumentKind = 'markdown' | 'image' | 'pdf';

export interface DocumentTarget {
  path: string;
  kind: DocumentKind;
  fragment?: string;
}

const imageExtensions = new Set([
  '.png',
  '.jpg',
  '.jpeg',
  '.gif',
  '.webp',
  '.svg',
  '.bmp',
  '.avif',
  '.ico',
]);

export function isDocumentKind(value: string): value is DocumentKind {
  return value === 'markdown' || value === 'image' || value === 'pdf';
}

export function stripDocumentReferenceSuffix(reference: string): string {
  const suffixIndex = reference.search(/[?#]/);
  return suffixIndex === -1 ? reference : reference.slice(0, suffixIndex);
}

export function getDocumentKindFromPath(path: string): DocumentKind | null {
  let filePath = stripDocumentReferenceSuffix(path).trim().toLowerCase();
  try { filePath = decodeURIComponent(filePath); } catch { /* Invalid references are reported when opened. */ }
  const extensionIndex = filePath.lastIndexOf('.');
  if (extensionIndex === -1) return null;

  const extension = filePath.slice(extensionIndex);
  if (['.md', '.markdown', '.mdown'].includes(extension)) return 'markdown';
  if (imageExtensions.has(extension)) return 'image';
  if (extension === '.pdf') return 'pdf';
  return null;
}

export function getReferenceFragment(reference: string): string | undefined {
  const index = reference.indexOf('#');
  if (index < 0) return undefined;
  const fragment = reference.slice(index + 1);
  try { return decodeURIComponent(fragment); } catch { return fragment; }
}

export function isSafeReference(reference: string, image = false): boolean {
  if (/[\u0000-\u001f\u007f]/.test(reference)) return false;
  if (/^[a-z]:[\\/]/i.test(reference)) return true;
  const scheme = reference.trim().match(/^([a-z][a-z\d+.-]*):/i)?.[1].toLowerCase();
  if (!scheme) return true;
  if (['http', 'https', 'file'].includes(scheme)) return true;
  if (image) return scheme === 'blob' || /^data:image\/(png|jpeg|gif|webp|svg\+xml|bmp|avif|x-icon)[;,]/i.test(reference);
  return scheme === 'mailto' || scheme === 'tel';
}

export function isExternalReference(reference: string): boolean {
  return /^(https?:)?\/\//i.test(reference) || /^(mailto|tel):/i.test(reference);
}
