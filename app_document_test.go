package main

import (
	"encoding/base64"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestGetDocumentTreeIncludesSupportedFiles(t *testing.T) {
	app := NewApp()
	root := t.TempDir()
	nested := filepath.Join(root, "nested")
	empty := filepath.Join(root, "empty")

	if err := os.Mkdir(nested, 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.Mkdir(empty, 0o755); err != nil {
		t.Fatal(err)
	}

	files := map[string][]byte{
		"notes.md":          []byte("# Notes"),
		"diagram.PNG":       []byte("png"),
		"manual.PDF":        []byte("%PDF-1.7"),
		"ignored.txt":       []byte("ignored"),
		".hidden.md":        []byte("hidden"),
		"nested/photo.webp": []byte("webp"),
	}
	for name, content := range files {
		if err := os.WriteFile(filepath.Join(root, filepath.FromSlash(name)), content, 0o644); err != nil {
			t.Fatal(err)
		}
	}

	tree, err := app.GetDocumentTree(root)
	if err != nil {
		t.Fatalf("GetDocumentTree() error = %v", err)
	}
	if tree.Kind != FileKindDirectory {
		t.Fatalf("root kind = %q, want %q", tree.Kind, FileKindDirectory)
	}

	children := nodesByName(tree.Children)
	assertNodeKind(t, children, "notes.md", FileKindMarkdown)
	assertNodeKind(t, children, "diagram.PNG", FileKindImage)
	assertNodeKind(t, children, "manual.PDF", FileKindPDF)
	assertNodeKind(t, children, "nested", FileKindDirectory)

	if _, ok := children["ignored.txt"]; ok {
		t.Fatal("unsupported file was included")
	}
	if _, ok := children[".hidden.md"]; ok {
		t.Fatal("hidden file was included")
	}
	if _, ok := children["empty"]; ok {
		t.Fatal("empty directory was included")
	}

	nestedChildren := nodesByName(children["nested"].Children)
	assertNodeKind(t, nestedChildren, "photo.webp", FileKindImage)
}

func TestGetPDFData(t *testing.T) {
	app := NewApp()
	content := []byte("%PDF-1.7\nexample")
	path := filepath.Join(t.TempDir(), "manual.pdf")
	if err := os.WriteFile(path, content, 0o644); err != nil {
		t.Fatal(err)
	}

	data, err := app.GetPDFData(path)
	if err != nil {
		t.Fatalf("GetPDFData() error = %v", err)
	}
	if data.MimeType != "application/pdf" {
		t.Fatalf("MimeType = %q, want application/pdf", data.MimeType)
	}
	if data.Size != int64(len(content)) {
		t.Fatalf("Size = %d, want %d", data.Size, len(content))
	}
	decoded, err := base64.StdEncoding.DecodeString(data.Base64)
	if err != nil {
		t.Fatalf("DecodeString() error = %v", err)
	}
	if string(decoded) != string(content) {
		t.Fatalf("decoded content = %q, want %q", decoded, content)
	}
}

func TestGetPDFDataRejectsInvalidFiles(t *testing.T) {
	app := NewApp()
	dir := t.TempDir()

	tests := []struct {
		name       string
		fileName   string
		content    []byte
		wantErrMsg string
	}{
		{name: "extension", fileName: "manual.txt", content: []byte("%PDF-1.7"), wantErrMsg: "not a PDF file"},
		{name: "header", fileName: "manual.pdf", content: []byte("not a PDF"), wantErrMsg: "invalid PDF header"},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			path := filepath.Join(dir, tt.fileName)
			if err := os.WriteFile(path, tt.content, 0o644); err != nil {
				t.Fatal(err)
			}

			_, err := app.GetPDFData(path)
			if err == nil || !strings.Contains(err.Error(), tt.wantErrMsg) {
				t.Fatalf("GetPDFData() error = %v, want %q", err, tt.wantErrMsg)
			}
		})
	}
}

func TestGetPDFDataRejectsOversizedFile(t *testing.T) {
	app := NewApp()
	path := filepath.Join(t.TempDir(), "large.pdf")
	file, err := os.Create(path)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := file.WriteString("%PDF-1.7"); err != nil {
		file.Close()
		t.Fatal(err)
	}
	if err := file.Truncate(maxPDFDataBytes + 1); err != nil {
		file.Close()
		t.Fatal(err)
	}
	if err := file.Close(); err != nil {
		t.Fatal(err)
	}

	_, err = app.GetPDFData(path)
	if err == nil || !strings.Contains(err.Error(), "PDF file too large") {
		t.Fatalf("GetPDFData() error = %v, want PDF file too large", err)
	}
}

func nodesByName(nodes []*FileNode) map[string]*FileNode {
	result := make(map[string]*FileNode, len(nodes))
	for _, node := range nodes {
		result[node.Name] = node
	}
	return result
}

func assertNodeKind(t *testing.T, nodes map[string]*FileNode, name string, want FileKind) {
	t.Helper()
	node, ok := nodes[name]
	if !ok {
		t.Fatalf("node %q not found", name)
	}
	if node.Kind != want {
		t.Fatalf("node %q kind = %q, want %q", name, node.Kind, want)
	}
}
