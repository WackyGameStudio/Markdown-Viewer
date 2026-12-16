package main

import (
	"bytes"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/wailsapp/wails/v2/pkg/runtime"
	"golang.org/x/text/encoding/korean"
	"golang.org/x/text/encoding/unicode"
)

const maxMarkdownBytes int64 = 5 * 1024 * 1024

type MarkdownDocument struct {
	Content  string `json:"content"`
	Encoding string `json:"encoding"`
	Stamp    string `json:"stamp"`
}

func decodeMarkdown(data []byte, encoding string) (string, string, error) {
	if encoding == "auto" || encoding == "" {
		switch {
		case bytes.HasPrefix(data, []byte{0xff, 0xfe}):
			encoding = "utf-16le"
		case bytes.HasPrefix(data, []byte{0xfe, 0xff}):
			encoding = "utf-16be"
		case utf8.Valid(data):
			encoding = "utf-8"
		default:
			encoding = "cp949"
		}
	}
	var decoded []byte
	var err error
	switch encoding {
	case "utf-8":
		if !utf8.Valid(data) {
			return "", encoding, fmt.Errorf("invalid UTF-8; choose another encoding in Reading settings")
		}
		decoded = bytes.TrimPrefix(data, []byte{0xef, 0xbb, 0xbf})
	case "utf-16le":
		decoded, err = unicode.UTF16(unicode.LittleEndian, unicode.UseBOM).NewDecoder().Bytes(data)
	case "utf-16be":
		decoded, err = unicode.UTF16(unicode.BigEndian, unicode.UseBOM).NewDecoder().Bytes(data)
	case "cp949":
		decoded, err = korean.EUCKR.NewDecoder().Bytes(data)
	default:
		return "", encoding, fmt.Errorf("unsupported text encoding: %s", encoding)
	}
	if err != nil {
		return "", encoding, err
	}
	if encoding != "utf-8" && bytes.Contains(decoded, []byte("\ufffd")) {
		return "", encoding, fmt.Errorf("cannot decode file as %s; choose another encoding in Reading settings", encoding)
	}
	if bytes.ContainsRune(decoded, 0) {
		return "", encoding, fmt.Errorf("file contains binary data; check its encoding")
	}
	return string(decoded), encoding, nil
}

func (a *App) GetFileStamp(path string) (string, error) {
	info, err := os.Stat(path)
	if err != nil {
		return "", err
	}
	if !info.Mode().IsRegular() {
		return "", fmt.Errorf("not a regular file")
	}
	return fmt.Sprintf("%d:%d", info.ModTime().UnixNano(), info.Size()), nil
}

func (a *App) GetMarkdownDocument(path, encoding string) (*MarkdownDocument, error) {
	if kind, ok := getDocumentKind(path); !ok || kind != FileKindMarkdown {
		return nil, fmt.Errorf("not a Markdown file")
	}
	// Capture the stamp before reading, so a concurrent edit is noticed by the next refresh.
	stamp, err := a.GetFileStamp(path)
	if err != nil {
		return nil, err
	}
	data, err := readRegularFile(path, maxMarkdownBytes, "Markdown exceeds the 5 MB viewing limit")
	if err != nil {
		return nil, err
	}
	content, detected, err := decodeMarkdown(data, encoding)
	if err != nil {
		return nil, err
	}
	return &MarkdownDocument{Content: content, Encoding: detected, Stamp: stamp}, nil
}

func (a *App) OpenDocumentFile() (string, error) {
	return runtime.OpenFileDialog(a.ctx, runtime.OpenDialogOptions{Title: "Open document", Filters: []runtime.FileFilter{{DisplayName: "Documents", Pattern: "*.md;*.markdown;*.mdown;*.pdf;*.png;*.jpg;*.jpeg;*.gif;*.webp;*.svg;*.bmp;*.avif;*.ico"}}})
}

func (a *App) GetPathInfo(path string) (*FileNode, error) {
	absolute, err := filepath.Abs(path)
	if err != nil {
		return nil, err
	}
	info, err := os.Stat(absolute)
	if err != nil {
		return nil, err
	}
	kind := FileKindDirectory
	if !info.IsDir() {
		var ok bool
		kind, ok = getDocumentKind(absolute)
		if !ok || !info.Mode().IsRegular() {
			return nil, fmt.Errorf("unsupported document: %s", absolute)
		}
	}
	return &FileNode{Name: info.Name(), Path: absolute, IsDir: info.IsDir(), Kind: kind}, nil
}

func (a *App) GetStartupDocument() string {
	for _, arg := range os.Args[1:] {
		if strings.HasPrefix(arg, "-") {
			continue
		}
		if info, err := a.GetPathInfo(arg); err == nil {
			return info.Path
		}
	}
	return ""
}

func (a *App) SaveHTML(name, content string) (string, error) {
	if len(content) > 100*1024*1024 {
		return "", fmt.Errorf("HTML export exceeds 100 MB")
	}
	path, err := runtime.SaveFileDialog(a.ctx, runtime.SaveDialogOptions{Title: "Export HTML", DefaultFilename: filepath.Base(name), Filters: []runtime.FileFilter{{DisplayName: "HTML", Pattern: "*.html"}}})
	if err != nil || path == "" {
		return "", err
	}
	if filepath.Ext(path) == "" {
		path += ".html"
	}
	if err := os.WriteFile(path, []byte(content), 0644); err != nil {
		return "", err
	}
	return path, nil
}

type SearchMatch struct {
	Path    string `json:"path"`
	Line    int    `json:"line"`
	Preview string `json:"preview"`
}

type SearchResult struct {
	Matches   []SearchMatch `json:"matches"`
	Truncated bool          `json:"truncated"`
	Skipped   int           `json:"skipped"`
}

func (a *App) SearchDocuments(root, query string) (*SearchResult, error) {
	query = strings.ToLower(strings.TrimSpace(query))
	result := &SearchResult{Matches: []SearchMatch{}}
	if query == "" {
		return result, nil
	}
	info, err := os.Stat(root)
	if err != nil {
		return nil, err
	}
	if !info.IsDir() {
		return nil, fmt.Errorf("search root is not a directory")
	}
	deadline := time.Now().Add(5 * time.Second)
	visited := 0
	err = filepath.WalkDir(root, func(path string, entry fs.DirEntry, walkErr error) error {
		visited++
		if len(result.Matches) >= 200 || visited > 10000 || time.Now().After(deadline) {
			result.Truncated = true
			return fs.SkipAll
		}
		if walkErr != nil {
			result.Skipped++
			return nil
		}
		if entry.IsDir() {
			if path != root && (strings.HasPrefix(entry.Name(), ".") || entry.Name() == "node_modules") {
				return fs.SkipDir
			}
			return nil
		}
		if kind, ok := getDocumentKind(path); !ok || kind != FileKindMarkdown || entry.Type()&os.ModeSymlink != 0 {
			return nil
		}
		document, readErr := a.GetMarkdownDocument(path, "auto")
		if readErr != nil {
			result.Skipped++
			return nil
		}
		for index, line := range strings.Split(document.Content, "\n") {
			if !strings.Contains(strings.ToLower(line), query) {
				continue
			}
			runes := []rune(strings.TrimSpace(line))
			if len(runes) > 240 {
				runes = append(runes[:240], '…')
			}
			result.Matches = append(result.Matches, SearchMatch{Path: path, Line: index + 1, Preview: string(runes)})
			if len(result.Matches) >= 200 {
				result.Truncated = true
				return fs.SkipAll
			}
		}
		return nil
	})
	return result, err
}
