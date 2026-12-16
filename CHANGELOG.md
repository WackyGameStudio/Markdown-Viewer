# Changelog

## [Unreleased]

## [0.2.0] - 2026-12-17

### Fixed

- Preserved Mermaid node and edge labels inside SVG foreignObject elements during sanitization, including Korean text and line breaks, while retaining script and event-handler filtering.

### Added

- Windows Markdown reading tools for find, folder-wide text search, section bookmarks, reading preferences, HTML export, and printing.
- Windows and Android Markdown support for KaTeX, additional syntax, allowlisted inline HTML, and UTF-8, UTF-16, or CP949 text.
- Standalone image viewer with zoom, fit, rotation, and lightbox controls.
- Local PDF viewer with page navigation, zoom, fit, rotation, text selection, annotations, and password prompts.
- Bundled PDF.js worker, CMaps, standard fonts, and WASM assets for offline PDF rendering.
- Backend PDF loading API with header validation and a 50 MB limit.
- Document tree and path resolver tests covering Markdown, image, and PDF files.
- Android SMB server profiles, share discovery, reusable folder shortcuts, and offline copies with manual sync.
- Android Markdown reading tools, single-file opening and sharing, configurable double-tap zones, supported pen scrolling, and screen timeout controls.

### Changed

- Expanded the folder explorer and navigation history to include supported image and PDF files.
- Local links in Markdown can now open Markdown, image, and PDF documents inside the app.
- Kept per-file PDF page, zoom, and rotation state while navigating.
- Windows and Android tables of contents follow rendered headings and preserve section links and reading positions across document navigation.

## [0.1.0] - 2026-06-05

### Added

- Initial Windows release.
- Folder-based Markdown explorer.
- Recent folders and folder bookmarks.
- Markdown rendering with GFM and code highlighting.
- Mermaid diagram rendering.
- Table of contents sidebar.
- Scroll position restoration.
- Local `.md` link navigation.
- Local image rendering for relative paths, absolute Windows paths, and `file://` URLs.
- Image lightbox.
- Broken image placeholder.
- Backend image loading API with MIME allowlist and 20 MB limit.
- Path resolver tests for local image handling.

### Changed

- Preserved raw Markdown image `src` values so `file://` and absolute image paths reach the image loader.

### Known Issues

- Wails CLI `v2.12.0` prints a warning because `go.mod` uses Wails `v2.11.0`.
- Vite emits a large chunk warning.
- `npm audit` reports dependency vulnerabilities.
- SVG/data images assume trusted local input.
