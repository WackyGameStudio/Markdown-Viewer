package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"golang.org/x/text/encoding/korean"
	"golang.org/x/text/encoding/unicode"
)

func TestMarkdownEncodings(t *testing.T) {
	text := "# 한글 제목\n본문입니다."
	utf16le, _ := unicode.UTF16(unicode.LittleEndian, unicode.UseBOM).NewEncoder().Bytes([]byte(text))
	utf16be, _ := unicode.UTF16(unicode.BigEndian, unicode.UseBOM).NewEncoder().Bytes([]byte(text))
	cp949, _ := korean.EUCKR.NewEncoder().Bytes([]byte(text))
	for _, test := range []struct {
		name     string
		data     []byte
		encoding string
	}{
		{"utf8", []byte(text), "utf-8"}, {"bom", append([]byte{0xef, 0xbb, 0xbf}, []byte(text)...), "utf-8"},
		{"utf16le", utf16le, "utf-16le"}, {"utf16be", utf16be, "utf-16be"}, {"cp949", cp949, "cp949"},
	} {
		t.Run(test.name, func(t *testing.T) {
			content, encoding, err := decodeMarkdown(test.data, "auto")
			if err != nil || content != text || encoding != test.encoding {
				t.Fatalf("decode: %q, %q, %v", content, encoding, err)
			}
		})
	}
	if _, _, err := decodeMarkdown(cp949, "utf-8"); err == nil {
		t.Fatal("invalid UTF-8 accepted")
	}
	if _, _, err := decodeMarkdown([]byte{0, 1, 2}, "auto"); err == nil {
		t.Fatal("binary data accepted")
	}
}

func TestMarkdownReadAndSearch(t *testing.T) {
	root := t.TempDir()
	path := filepath.Join(root, "100% literal%20.markdown")
	if err := os.WriteFile(path, []byte("# Title\n한글 검색\nsecond SEARCH line"), 0600); err != nil {
		t.Fatal(err)
	}
	app := NewApp()
	doc, err := app.GetMarkdownDocument(path, "auto")
	if err != nil || doc.Stamp == "" || !strings.Contains(doc.Content, "한글") {
		t.Fatalf("read: %v %v", doc, err)
	}
	result, err := app.SearchDocuments(root, "search")
	if err != nil || len(result.Matches) != 1 || result.Matches[0].Line != 3 {
		t.Fatalf("search: %v %v", result, err)
	}
	if err := os.WriteFile(path, []byte("new version"), 0600); err != nil {
		t.Fatal(err)
	}
	stamp, err := app.GetFileStamp(path)
	if err != nil || stamp == doc.Stamp {
		t.Fatalf("change not detected: %v", err)
	}
	info, err := app.GetPathInfo(path)
	if err != nil || info.Kind != FileKindMarkdown {
		t.Fatalf("path info: %v %v", info, err)
	}
}

func TestMarkdownLimitsAndSearchBounds(t *testing.T) {
	root := t.TempDir()
	path := filepath.Join(root, "large.mdown")
	if err := os.WriteFile(path, []byte(strings.Repeat("x", int(maxMarkdownBytes)+1)), 0600); err != nil {
		t.Fatal(err)
	}
	app := NewApp()
	if _, err := app.GetMarkdownDocument(path, "auto"); err == nil {
		t.Fatal("oversized Markdown accepted")
	}
	if err := os.WriteFile(filepath.Join(root, "matches.md"), []byte(strings.Repeat("find me\n", 250)), 0600); err != nil {
		t.Fatal(err)
	}
	result, err := app.SearchDocuments(root, "find")
	if err != nil || !result.Truncated || len(result.Matches) != 200 || result.Skipped != 1 {
		t.Fatalf("bounded search: %v %v", result, err)
	}
}
