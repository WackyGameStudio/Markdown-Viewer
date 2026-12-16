// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { findTextRanges, loadSettings } from './reader';
import { resolveLocalImagePath } from './imagePaths';
import { getDocumentKindFromPath, isSafeReference } from './documents';

describe('reader regressions', () => {
  it('finds Korean text across inline formatting but does not join separate paragraphs or include controls', () => {
    const root = document.createElement('div');
    root.innerHTML = '<p>문서 <strong>이동</strong> 기능</p><p>다음 문장</p><button>문서 이동</button><pre>문서 이동</pre>';
    expect(findTextRanges(root, '문서 이동').map(range => range.toString())).toEqual(['문서 이동', '문서 이동']);
    expect(findTextRanges(root, '기능다음')).toHaveLength(0);
  });
  it('keeps literal percent characters in native directories and resolves URL suffixes once', () => {
    expect(resolveLocalImagePath('./a%20b.svg?raw=1#icon', 'D:\\100%\\literal%20\\note.md')).toBe('D:\\100%\\literal%20\\a b.svg');
    expect(resolveLocalImagePath('./100%.png', 'D:\\docs\\note.md')).toBe('D:\\docs\\100%.png');
    expect(resolveLocalImagePath('/image.png', 'D:\\docs\\note.md')).toBe('D:\\image.png');
  });
  it('supports encoded Markdown extensions while rejecting executable link schemes', () => {
    expect(getDocumentKindFromPath('notes%2Emarkdown#s')).toBe('markdown');
    for (const reference of ['javascript:alert(1)', 'data:text/html,hi', 'java\nscript:alert(1)']) expect(isSafeReference(reference)).toBe(false);
    expect(isSafeReference('C:/docs/a.md')).toBe(true); expect(isSafeReference('data:image/png;base64,abc', true)).toBe(true);
  });
  it('recovers reading preferences from corrupt storage and clamps invalid sizes', () => {
    localStorage.setItem('mdv_reader_settings', '{broken'); expect(loadSettings().fontSize).toBe(16);
    localStorage.setItem('mdv_reader_settings', JSON.stringify({ fontSize: 1000, theme: 'invalid' }));
    expect(loadSettings().fontSize).toBe(28); expect(loadSettings().theme).toBe('dark'); localStorage.clear();
  });
});
