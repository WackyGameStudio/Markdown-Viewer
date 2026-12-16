import { useEffect, useState } from 'react';
import { Maximize2, RotateCw, ZoomIn, ZoomOut } from 'lucide-react';
import { GetImageData } from '../../wailsjs/go/main/App';

interface StandaloneImageViewerProps {
  filePath: string;
  onOpenLightbox: (src: string, alt: string) => void;
}

type LoadState =
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'ready'; src: string; size: number };

function getFileName(path: string) {
  return path.split(/[\\/]/).pop() || path;
}

function getErrorMessage(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}

function formatBytes(size: number) {
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / (1024 * 1024)).toFixed(1)} MB`;
}

function StandaloneImageViewer({ filePath, onOpenLightbox }: StandaloneImageViewerProps) {
  const [loadState, setLoadState] = useState<LoadState>({ status: 'loading' });
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);
  const fileName = getFileName(filePath);

  useEffect(() => {
    let cancelled = false;
    setLoadState({ status: 'loading' });
    setZoom(1);
    setRotation(0);

    GetImageData(filePath)
      .then((image) => {
        if (!cancelled) {
          setLoadState({ status: 'ready', src: image.dataUrl, size: image.size });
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

  const adjustZoom = (delta: number) => {
    setZoom((current) => Math.min(4, Math.max(0.25, current + delta)));
  };

  return (
    <section className="document-viewer image-document-viewer" aria-label={`Image: ${fileName}`}>
      <div className="document-toolbar">
        <div className="document-toolbar-title" title={filePath}>{fileName}</div>
        {loadState.status === 'ready' && (
          <div className="document-toolbar-controls">
            <span className="document-meta">{formatBytes(loadState.size)}</span>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Zoom out"
              title="Zoom out"
              disabled={zoom <= 0.25}
              onClick={() => adjustZoom(-0.25)}
            >
              <ZoomOut size={18} />
            </button>
            <span className="viewer-zoom-label">{Math.round(zoom * 100)}%</span>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Zoom in"
              title="Zoom in"
              disabled={zoom >= 4}
              onClick={() => adjustZoom(0.25)}
            >
              <ZoomIn size={18} />
            </button>
            <button
              type="button"
              className="viewer-icon-button"
              aria-label="Fit image"
              title="Fit image"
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

      <div className="image-viewer-stage">
        {loadState.status === 'loading' && <div className="viewer-status">Loading image...</div>}
        {loadState.status === 'error' && (
          <div className="viewer-status viewer-status-error">
            <strong>Unable to open image</strong>
            <span>{loadState.message}</span>
          </div>
        )}
        {loadState.status === 'ready' && (
          <img
            className="standalone-image"
            src={loadState.src}
            alt={fileName}
            style={{ zoom, transform: `rotate(${rotation}deg)` }}
            onDoubleClick={() => onOpenLightbox(loadState.src, fileName)}
          />
        )}
      </div>
    </section>
  );
}

export default StandaloneImageViewer;
