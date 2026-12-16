import { describe, expect, it } from 'vitest';
import {
  getDocumentKindFromPath,
  isDocumentKind,
  stripDocumentReferenceSuffix,
} from './documents';

describe('getDocumentKindFromPath', () => {
  it('detects supported document kinds case-insensitively', () => {
    expect(getDocumentKindFromPath('notes.MD')).toBe('markdown');
    expect(getDocumentKindFromPath('image.PNG')).toBe('image');
    expect(getDocumentKindFromPath('photo.jpeg')).toBe('image');
    expect(getDocumentKindFromPath('manual.PDF')).toBe('pdf');
  });

  it('ignores query strings and fragments', () => {
    expect(getDocumentKindFromPath('./notes.md#section')).toBe('markdown');
    expect(getDocumentKindFromPath('manual.pdf?page=3')).toBe('pdf');
    expect(getDocumentKindFromPath('file:///D:/docs/image.webp#preview')).toBe('image');
  });

  it('rejects directories and unsupported files', () => {
    expect(getDocumentKindFromPath('docs')).toBeNull();
    expect(getDocumentKindFromPath('archive.zip')).toBeNull();
  });
});

describe('document helpers', () => {
  it('validates backend document kinds', () => {
    expect(isDocumentKind('markdown')).toBe(true);
    expect(isDocumentKind('image')).toBe(true);
    expect(isDocumentKind('pdf')).toBe(true);
    expect(isDocumentKind('directory')).toBe(false);
  });

  it('strips suffixes without decoding escaped path characters', () => {
    expect(stripDocumentReferenceSuffix('./manual.pdf#page=2')).toBe('./manual.pdf');
    expect(stripDocumentReferenceSuffix('./what%3Fnow.png?raw=1')).toBe('./what%3Fnow.png');
  });
});
