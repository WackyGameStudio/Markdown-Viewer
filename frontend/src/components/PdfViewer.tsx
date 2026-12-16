import { FormEvent, useEffect, useMemo, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  LockKeyhole,
  Maximize2,
  RotateCw,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { Document, Page, pdfjs } from 'react-pdf';
import 'react-pdf/dist/Page/AnnotationLayer.css';
import 'react-pdf/dist/Page/TextLayer.css';
import { GetPDFData } from '../../wailsjs/go/main/App';

pdfjs.GlobalWorkerOptions.workerSrc = new URL(
  'pdfjs-dist/build/pdf.worker.min.mjs',
  import.meta.url,
).toString();

const assetBaseUrl = new URL('./', window.location.href);
const pdfOptions = {
  cMapUrl: new URL('cmaps/', assetBaseUrl).toString(),
  cMapPacked: true,
  wasmUrl: new URL('wasm/', assetBaseUrl).toString(),
  standardFontDataUrl: new URL('standard_fonts/', assetBaseUrl).toString(),
};

export interface PDFViewState {
  pageNumber: number;
  zoom: number;
  rotation: number;
}

interface PdfViewerProps {
  filePath: string;
  initialState?: PDFViewState;
  onViewStateChange?: (state: PDFViewState) => void;
}

interface PasswordRequest {
  submit: (password: string) => void;
  reason: number;
}

type LoadState =
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: Uint8Array; size: number };

function decodeBase64(value: string) {
  const binary = window.atob(value);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index);
  }
  return bytes;
}

function getFileName(path: string) {
  return path.split(/[\\/]/).pop() || path;
}

function getErrorMessage(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}

function formatBytes(size: number) {
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / (1024 * 1024)).toFixed(1)} MB`;
}

function PdfViewer({ filePath, initialState, onViewStateChange }: PdfViewerProps) {
  const stageRef = useRef<HTMLDivElement>(null);
  const [loadState, setLoadState] = useState<LoadState>({ status: 'loading' });
  const [numPages, setNumPages] = useState(0);
  const [pageNumber, setPageNumber] = useState(initialState?.pageNumber ?? 1);
  const [pageInput, setPageInput] = useState(String(initialState?.pageNumber ?? 1));
  const [zoom, setZoom] = useState(initialState?.zoom ?? 1);
  const [rotation, setRotation] = useState(initialState?.rotation ?? 0);
  const [stageWidth, setStageWidth] = useState(800);
  const [documentError, setDocumentError] = useState('');
  const [passwordRequest, setPasswordRequest] = useState<PasswordRequest | null>(null);
  const [password, setPassword] = useState('');
  const fileName = getFileName(filePath);

  useEffect(() => {
    let cancelled = false;
    setLoadState({ status: 'loading' });
    setDocumentError('');
    setNumPages(0);
    setPasswordRequest(null);
    setPassword('');
    setPageNumber(initialState?.pageNumber ?? 1);
    setPageInput(String(initialState?.pageNumber ?? 1));
    setZoom(initialState?.zoom ?? 1);
    setRotation(initialState?.rotation ?? 0);

    GetPDFData(filePath)
      .then((pdf) => {
        if (!cancelled) {
          setLoadState({ status: 'ready', data: decodeBase64(pdf.base64), size: pdf.size });
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setLoadState({ status: 'error', message: getErrorMessage(error) });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [filePath]);

  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;

    const updateWidth = () => setStageWidth(stage.clientWidth);
    updateWidth();
    const observer = new ResizeObserver(updateWidth);
    observer.observe(stage);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    onViewStateChange?.({ pageNumber, zoom, rotation });
  }, [onViewStateChange, pageNumber, rotation, zoom]);

  const pdfFile = useMemo(
    () => loadState.status === 'ready' ? { data: loadState.data } : null,
    [loadState],
  );
  const pageWidth = Math.max(280, Math.floor(stageWidth - 56));

  const goToPage = (nextPage: number) => {
    const clampedPage = Math.min(Math.max(nextPage, 1), Math.max(numPages, 1));
    setPageNumber(clampedPage);
    setPageInput(String(clampedPage));
  };

  const commitPageInput = () => {
    const requestedPage = Number.parseInt(pageInput, 10);
    if (Number.isNaN(requestedPage)) {
      setPageInput(String(pageNumber));
      return;
    }
    goToPage(requestedPage);
  };

  const adjustZoom = (delta: number) => {
    setZoom((current) => Math.min(2.5, Math.max(0.5, current + delta)));
  };

  const submitPassword = (event: FormEvent) => {
    event.preventDefault();
    if (!passwordRequest || !password) return;
    passwordRequest.submit(password);
    setPasswordRequest(null);
    setPassword('');
  };

  return (
    <section className="document-viewer pdf-document-viewer" aria-label={`PDF: ${fileName}`}>
      <div className="document-toolbar">
        <div className="document-toolbar-title" title={filePath}>{fileName}</div>
        {loadState.status === 'ready' && (
          <div className="document-toolbar-controls">
            <span className="document-meta">{formatBytes(loadState.size)}</span>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Previous page"
              title="Previous page"
              disabled={pageNumber <= 1}
              onClick={() => goToPage(pageNumber - 1)}
            >
              <ChevronLeft size={18} />
            </button>
            <input
              className="pdf-page-input"
              aria-label="Page number"
              inputMode="numeric"
              value={pageInput}
              onChange={(event) => setPageInput(event.target.value)}
              onBlur={commitPageInput}
              onKeyDown={(event) => {
                if (event.key === 'Enter') event.currentTarget.blur();
              }}
            />
            <span className="pdf-page-total">/ {numPages || '-'}</span>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Next page"
              title="Next page"
              disabled={!numPages || pageNumber >= numPages}
              onClick={() => goToPage(pageNumber + 1)}
            >
              <ChevronRight size={18} />
            </button>
            <div className="document-toolbar-separator" />
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Zoom out"
              title="Zoom out"
              disabled={zoom <= 0.5}
              onClick={() => adjustZoom(-0.1)}
            >
              <ZoomOut size={18} />
            </button>
            <span className="viewer-zoom-label">{Math.round(zoom * 100)}%</span>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Zoom in"
              title="Zoom in"
              disabled={zoom >= 2.5}
              onClick={() => adjustZoom(0.1)}
            >
              <ZoomIn size={18} />
            </button>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Fit width"
              title="Fit width"
              onClick={() => setZoom(1)}
            >
              <Maximize2 size={18} />
            </button>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Rotate clockwise"
              title="Rotate clockwise"
              onClick={() => setRotation((current) => (current + 90) % 360)}
            >
              <RotateCw size={18} />
            </button>
          </div>
        )}
      </div>

      <div className="pdf-viewer-stage" ref={stageRef}>
        {loadState.status === 'loading' && <div className="viewer-status">Loading PDF...</div>}
        {loadState.status === 'error' && (
          <div className="viewer-status viewer-status-error">
            <strong>Unable to open PDF</strong>
            <span>{loadState.message}</span>
          </div>
        )}
        {loadState.status === 'ready' && pdfFile && (
          <Document
            key={filePath}
            className="pdf-document"
            file={pdfFile}
            options={pdfOptions}
            loading={<div className="viewer-status">Parsing PDF...</div>}
            error={(
              <div className="viewer-status viewer-status-error">
                <strong>Unable to render PDF</strong>
                <span>{documentError || 'The PDF could not be parsed.'}</span>
              </div>
            )}
            onLoadSuccess={({ numPages: loadedPages }) => {
              setNumPages(loadedPages);
              const restoredPage = Math.min(Math.max(pageNumber, 1), loadedPages);
              setPageNumber(restoredPage);
              setPageInput(String(restoredPage));
              setDocumentError('');
            }}
            onLoadError={(error) => setDocumentError(getErrorMessage(error))}
            onPassword={(submit, reason) => {
              setPasswordRequest({ submit, reason });
              setPassword('');
            }}
          >
            {documentError ? (
              <div className="viewer-status viewer-status-error">
                <strong>Unable to render PDF</strong>
                <span>{documentError}</span>
              </div>
            ) : (
              <Page
                pageNumber={pageNumber}
                width={pageWidth}
                scale={zoom}
                rotate={rotation}
                renderTextLayer
                renderAnnotationLayer
              />
            )}
          </Document>
        )}

        {passwordRequest && (
          <form className="pdf-password-dialog" onSubmit={submitPassword}>
            <LockKeyhole size={24} />
            <strong>Password required</strong>
            <span>{passwordRequest.reason === 2 ? 'Incorrect password. Try again.' : 'Enter the PDF password.'}</span>
            <input
              type="password"
              value={password}
              autoFocus
              aria-label="PDF password"
              onChange={(event) => setPassword(event.target.value)}
            />
            <button type="submit" className="viewer-command-button" disabled={!password}>
              Open PDF
            </button>
          </form>
        )}
      </div>
    </section>
  );
}

export default PdfViewer;
