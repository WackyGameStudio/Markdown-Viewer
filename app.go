package main

import (
	"bytes"
	"context"
	"encoding/base64"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"

	"github.com/wailsapp/wails/v2/pkg/runtime"
)

// App struct
type App struct {
	ctx context.Context
}

type FileKind string

const (
	FileKindDirectory FileKind = "directory"
	FileKindMarkdown  FileKind = "markdown"
	FileKindImage     FileKind = "image"
	FileKindPDF       FileKind = "pdf"
)

// FileNode represents a supported document or directory in the tree.
type FileNode struct {
	Name     string      `json:"name"`
	Path     string      `json:"path"`
	IsDir    bool        `json:"isDir"`
	Kind     FileKind    `json:"kind"`
	Children []*FileNode `json:"children,omitempty"`
}

// ImageData contains an image encoded for frontend rendering.
type ImageData struct {
	DataURL  string `json:"dataUrl"`
	MimeType string `json:"mimeType"`
	Size     int64  `json:"size"`
}

// PDFData contains PDF bytes encoded for transport over the Wails bridge.
type PDFData struct {
	Base64   string `json:"base64"`
	MimeType string `json:"mimeType"`
	Size     int64  `json:"size"`
}

const maxImageDataBytes int64 = 20 * 1024 * 1024
const maxPDFDataBytes int64 = 50 * 1024 * 1024

var supportedImageMimeTypes = map[string]string{
	".png":  "image/png",
	".jpg":  "image/jpeg",
	".jpeg": "image/jpeg",
	".gif":  "image/gif",
	".webp": "image/webp",
	".svg":  "image/svg+xml",
	".bmp":  "image/bmp",
	".avif": "image/avif",
	".ico":  "image/x-icon",
}

// NewApp creates a new App application struct
func NewApp() *App {
	return &App{}
}

// startup is called when the app starts. The context is saved
// so we can call the runtime methods
func (a *App) startup(ctx context.Context) {
	a.ctx = ctx
}

// OpenDirectory opens a dialog to select a folder
func (a *App) OpenDirectory() (string, error) {
	options := runtime.OpenDialogOptions{
		Title: "문서 폴더 선택",
	}
	dir, err := runtime.OpenDirectoryDialog(a.ctx, options)
	if err != nil {
		return "", err
	}
	return dir, nil
}

// GetDocumentTree returns the directory tree containing supported documents.
func (a *App) GetDocumentTree(rootPath string) (*FileNode, error) {
	info, err := os.Stat(rootPath)
	if err != nil {
		return nil, err
	}

	if !info.IsDir() {
		return nil, fmt.Errorf("root path is not a directory")
	}

	root := &FileNode{
		Name:  filepath.Base(rootPath),
		Path:  rootPath,
		IsDir: true,
		Kind:  FileKindDirectory,
	}

	buildDocumentTree(root)

	return root, nil
}

func buildDocumentTree(node *FileNode) bool {
	entries, err := os.ReadDir(node.Path)
	if err != nil {
		return false
	}

	var children []*FileNode
	hasDocuments := false

	for _, entry := range entries {
		// 숨김 파일이나 디렉토리 무시
		if strings.HasPrefix(entry.Name(), ".") {
			continue
		}

		childPath := filepath.Join(node.Path, entry.Name())
		childNode := &FileNode{
			Name:  entry.Name(),
			Path:  childPath,
			IsDir: entry.IsDir(),
		}

		if entry.IsDir() {
			childNode.Kind = FileKindDirectory
			if buildDocumentTree(childNode) {
				children = append(children, childNode)
				hasDocuments = true
			}
		} else if kind, ok := getDocumentKind(entry.Name()); ok {
			childNode.Kind = kind
			children = append(children, childNode)
			hasDocuments = true
		}
	}

	node.Children = children
	return hasDocuments
}

func getDocumentKind(fileName string) (FileKind, bool) {
	ext := strings.ToLower(filepath.Ext(fileName))
	if ext == ".md" || ext == ".markdown" || ext == ".mdown" {
		return FileKindMarkdown, true
	}
	if _, ok := supportedImageMimeTypes[ext]; ok {
		return FileKindImage, true
	}
	if ext == ".pdf" {
		return FileKindPDF, true
	}
	return "", false
}

// GetMarkdownContent reads and returns the content of a markdown file
func (a *App) GetMarkdownContent(filePath string) (string, error) {
	document, err := a.GetMarkdownDocument(filePath, "auto")
	if err != nil {
		return "", err
	}
	return document.Content, nil
}

// GetImageData reads a supported image file and returns a base64 data URL.
func (a *App) GetImageData(imagePath string) (*ImageData, error) {
	ext := strings.ToLower(filepath.Ext(imagePath))
	mimeType, ok := supportedImageMimeTypes[ext]
	if !ok {
		return nil, fmt.Errorf("unsupported image type: %s", ext)
	}

	content, err := readRegularFile(imagePath, maxImageDataBytes, "image file too large")
	if err != nil {
		return nil, err
	}

	return &ImageData{
		DataURL:  "data:" + mimeType + ";base64," + base64.StdEncoding.EncodeToString(content),
		MimeType: mimeType,
		Size:     int64(len(content)),
	}, nil
}

// GetPDFData reads a PDF file and returns base64-encoded bytes.
func (a *App) GetPDFData(filePath string) (*PDFData, error) {
	if !strings.EqualFold(filepath.Ext(filePath), ".pdf") {
		return nil, fmt.Errorf("not a PDF file")
	}

	content, err := readRegularFile(filePath, maxPDFDataBytes, "PDF file too large")
	if err != nil {
		return nil, err
	}

	headerLength := len(content)
	if headerLength > 1024 {
		headerLength = 1024
	}
	if !bytes.Contains(content[:headerLength], []byte("%PDF-")) {
		return nil, fmt.Errorf("invalid PDF header")
	}

	return &PDFData{
		Base64:   base64.StdEncoding.EncodeToString(content),
		MimeType: "application/pdf",
		Size:     int64(len(content)),
	}, nil
}

func readRegularFile(filePath string, maxBytes int64, tooLargeMessage string) ([]byte, error) {
	info, err := os.Stat(filePath)
	if err != nil {
		return nil, err
	}
	if !info.Mode().IsRegular() {
		return nil, fmt.Errorf("not a regular file")
	}
	if info.Size() > maxBytes {
		return nil, fmt.Errorf("%s", tooLargeMessage)
	}

	file, err := os.Open(filePath)
	if err != nil {
		return nil, err
	}
	defer file.Close()

	content, err := io.ReadAll(io.LimitReader(file, maxBytes+1))
	if err != nil {
		return nil, err
	}
	if int64(len(content)) > maxBytes {
		return nil, fmt.Errorf("%s", tooLargeMessage)
	}
	return content, nil
}

// GetMarkdownTOC extracts headings for Table of Contents (can be done in frontend too, but basic extraction here if needed)
// Currently focusing on frontend TOC rendering via react-markdown, so this is optional.
