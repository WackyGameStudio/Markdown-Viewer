import { slug } from 'github-slugger';
import { toText } from 'hast-util-to-text';
import type { Root } from 'hast';
import type { Root as MarkdownRoot, RootContent, Text } from 'mdast';
import type { Plugin } from 'unified';
import type { VFile } from 'vfile';
import { visit } from 'unist-util-visit';
import { defaultSchema, type Options as SanitizeSchema } from 'rehype-sanitize';
import { getDocumentKindFromPath, getReferenceFragment, stripDocumentReferenceSuffix } from './documents';

export interface Heading { id: string; text: string; level: number }
export const anchorPrefix = 'mdv-';
const driveProtocols = Array.from({ length: 26 }, (_, index) => String.fromCharCode(97 + index));

export const markdownSchema: SanitizeSchema = {
  ...defaultSchema,
  clobberPrefix: anchorPrefix,
  tagNames: [...(defaultSchema.tagNames || []), 'mark', 'sub', 'sup', 'kbd'],
  attributes: {
    ...defaultSchema.attributes,
    div: [...(defaultSchema.attributes?.div || []), ['className', 'markdown-inline-toc', /^markdown-alert/]],
    p: [...(defaultSchema.attributes?.p || []), ['className', 'markdown-alert-title']],
    code: [['className', /^language-./, 'math-inline', 'math-display']],
    a: [...(defaultSchema.attributes?.a || []), ['className', 'wiki-link']],
    img: [...(defaultSchema.attributes?.img || []), 'width', 'height'],
  },
  protocols: {
    ...defaultSchema.protocols,
    href: ['http', 'https', 'mailto', 'tel', 'file', ...driveProtocols],
    src: ['http', 'https', 'data', 'blob', 'file', ...driveProtocols],
  },
};

export function wikiReference(value: string): string {
  if (value.startsWith('#')) return value;
  const file = stripDocumentReferenceSuffix(value);
  const suffix = value.slice(file.length);
  return `${file}${getDocumentKindFromPath(file) ? '' : '.md'}${suffix}`;
}

// These transformations operate on parsed Markdown, so fenced code and inline code remain literal.
export const remarkDocument: Plugin<[{ extended?: boolean }?], MarkdownRoot> = (options = {}) => (tree, file) => {
  visit(tree, 'heading', (node) => {
    const last = node.children.at(-1);
    if (last?.type !== 'text') return;
    const match = last.value.match(/\s+\{#([^\s}]+)\}$/);
    if (!match) return;
    last.value = last.value.slice(0, match.index);
    node.data = { ...node.data, hProperties: { ...node.data?.hProperties, id: match[1] } };
  });
  visit(tree, 'blockquote', (node) => {
    const first = node.children[0];
    if (first?.type !== 'paragraph' || first.children[0]?.type !== 'text') return;
    const text = first.children[0];
    const match = text.value.match(/^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)\](?:\n|$)/);
    if (!match) return;
    text.value = text.value.slice(match[0].length);
    node.data = { hName: 'div', hProperties: { className: ['markdown-alert', `markdown-alert-${match[1].toLowerCase()}`] } };
    node.children.unshift({ type: 'paragraph', data: { hProperties: { className: ['markdown-alert-title'] } }, children: [{ type: 'text', value: match[1] }] });
  });
  visit(tree, 'paragraph', (node) => {
    const first = node.children[0] as { type: string; value?: string } | undefined;
    if (node.children.length === 1 && ((first?.type === 'text' && /^\[(?:TOC|\[toc\])\]$/i.test(first.value?.trim() || '')) || (first?.type === 'wikiLink' && first.value?.toLowerCase() === 'toc'))) {
      node.data = { hName: 'div', hProperties: { className: ['markdown-inline-toc'] } };
      node.children = [];
    }
  });
  if (!options.extended) return;
  visit(tree, 'text', (node, index, parent) => {
    if (index === undefined || !parent) return;
    const original = node.position ? String(file).slice(node.position.start.offset, node.position.end.offset) : '';
    if (/\\!\[\[/.test(original)) return;
    const children: RootContent[] = [];
    let offset = 0;
    for (const match of node.value.matchAll(/!\[\[([^\]\n]+)\]\]/g)) {
      const [source, alias] = match[1].split('|');
      if (getDocumentKindFromPath(source) !== 'image') continue;
      if (match.index! > offset) children.push({ type: 'text', value: node.value.slice(offset, match.index) });
      children.push({ type: 'image', url: source, alt: alias || source });
      offset = match.index! + match[0].length;
    }
    if (!children.length) return;
    if (offset < node.value.length) children.push({ type: 'text', value: node.value.slice(offset) });
    parent.children.splice(index, 1, ...(children as typeof parent.children));
    return index + children.length;
  });
  visit(tree, (node, index, parent) => {
    if ((node as { type: string }).type !== 'wikiLink' || index === undefined || !parent) return;
    const wiki = node as unknown as { value: string; data: { alias: string; hName: string; hProperties: Record<string, unknown>; hChildren: unknown[] } };
    const previous = parent.children[index - 1];
    const rawPrevious = previous?.position ? String(file).slice(previous.position.start.offset, previous.position.end.offset) : '';
    if (previous?.type === 'text' && previous.value.endsWith('!') && /(^|[^\\])!$/.test(rawPrevious)) {
      const kind = getDocumentKindFromPath(wiki.value);
      if (kind === 'image') {
        previous.value = previous.value.slice(0, -1);
        wiki.data.hName = 'img';
        wiki.data.hProperties = { src: wiki.value, alt: wiki.data.alias };
        wiki.data.hChildren = [];
      }
    }
  });
  transformExtendedText(tree, file);
};

function transformExtendedText(tree: MarkdownRoot, file: VFile) {
  visit(tree, 'text', (node: Text, index, parent) => {
    if (index === undefined || !parent) return;
    // An escaped delimiter must stay escaped, even though the parser has removed its backslash.
    const original = node.position ? String(file).slice(node.position.start.offset, node.position.end.offset) : '';
    if (/\\[=~^]/.test(original)) return;
    const pattern = /(==)([^=\n]+)==|(?<!\^)\^([^\s^]+)\^(?!\^)|(?<!~)~([^\s~]+)~(?!~)/g;
    const children: RootContent[] = [];
    let offset = 0;
    for (const match of node.value.matchAll(pattern)) {
      if (match.index! > offset) children.push({ type: 'text', value: node.value.slice(offset, match.index) });
      children.push({ type: 'emphasis', data: { hName: match[1] ? 'mark' : match[3] ? 'sup' : 'sub' }, children: [{ type: 'text', value: match[2] || match[3] || match[4] }] });
      offset = match.index! + match[0].length;
    }
    if (!children.length) return;
    if (offset < node.value.length) children.push({ type: 'text', value: node.value.slice(offset) });
    parent.children.splice(index, 1, ...(children as typeof parent.children));
    return index + children.length;
  });
}

export const rehypeDocument: Plugin<[], Root> = () => (tree) => {
  const used = new Set<string>();
  const headingIds = new Set<string>();
  const headings: Heading[] = [];
  visit(tree, 'element', (node) => {
    if (node.properties.id) used.add(String(node.properties.id));
    if (node.properties.name) used.add(String(node.properties.name));
  });
  visit(tree, 'element', (node) => {
    if (!/^h[1-6]$/.test(node.tagName) || String(node.properties.id || '').endsWith('footnote-label')) return;
    const text = toText(node);
    if (!node.properties.id || headingIds.has(String(node.properties.id))) {
      const base = node.properties.id ? String(node.properties.id) : anchorPrefix + (slug(text) || 'section');
      let id = base;
      for (let count = 1; used.has(id); count++) id = `${base}-${count}`;
      node.properties.id = id;
      used.add(id);
    }
    headingIds.add(String(node.properties.id));
    node.properties.dataHeadingText = text;
    headings.push({ id: String(node.properties.id), text, level: Number(node.tagName[1]) });
  });
  visit(tree, 'element', (node) => {
    const href = node.properties.href;
    if (typeof href === 'string' && href.startsWith('#')) {
      const fragment = getReferenceFragment(href) || '';
      node.properties.href = fragment ? '#' + encodeURIComponent(used.has(fragment) ? fragment : anchorPrefix + fragment) : '#';
    }
    for (const key of ['ariaDescribedBy', 'ariaLabelledBy']) {
      const values = node.properties[key];
      if (Array.isArray(values)) node.properties[key] = values.map(value => used.has(String(value)) ? value : used.has(anchorPrefix + value) ? anchorPrefix + value : value);
    }
    if ((node.properties.className as string[] | undefined)?.includes('markdown-inline-toc')) {
      node.children = [{ type: 'element', tagName: 'ul', properties: {}, children: headings.map(heading => ({
        type: 'element', tagName: 'li', properties: { className: [`toc-level-${heading.level}`] }, children: [{
          type: 'element', tagName: 'a', properties: { href: `#${encodeURIComponent(heading.id)}` }, children: [{ type: 'text', value: heading.text }],
        }],
      })) }];
    }
  });
};

export function findFragment(container: HTMLElement, fragment: string): HTMLElement | undefined {
  const elements = [...container.querySelectorAll<HTMLElement>('[id],a[name]')];
  const exact = elements.find(element => [fragment, anchorPrefix + fragment].some(id => element.id === id || element.getAttribute('name') === id));
  if (exact) return exact;
  let decoded = fragment.replace(/^#/, '');
  try { decoded = decodeURIComponent(decoded); } catch { /* Match malformed escapes literally. */ }
  return elements.find(element =>
    [decoded, anchorPrefix + decoded].some(id => element.id === id || element.getAttribute('name') === id));
}

export function scrollToFragment(container: HTMLElement, fragment: string, behavior: ScrollBehavior = 'smooth'): boolean {
  if (!fragment) { container.scrollTo({ top: 0, behavior }); return true; }
  const target = findFragment(container, fragment);
  if (!target) return false;
  for (let parent = target.parentElement; parent && parent !== container; parent = parent.parentElement) {
    if (parent instanceof HTMLDetailsElement) parent.open = true;
  }
  const top = container.scrollTop + target.getBoundingClientRect().top - container.getBoundingClientRect().top - 12;
  container.scrollTo({ top, behavior });
  target.setAttribute('tabindex', '-1');
  target.focus({ preventScroll: true });
  return true;
}
