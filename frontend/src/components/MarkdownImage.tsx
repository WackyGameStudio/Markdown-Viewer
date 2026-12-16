import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ImgHTMLAttributes,
  type KeyboardEvent,
} from 'react';
import { GetImageData } from '../../wailsjs/go/main/App';
import { isDirectImageSource, resolveLocalImagePath } from '../utils/imagePaths';
import { getReferenceFragment } from '../utils/documents';

export const MarkdownLinkContext = createContext(false);

interface MarkdownImageProps extends ImgHTMLAttributes<HTMLImageElement> {
  activeFile: string;
  onOpenLightbox: (src: string, alt: string) => void;
}

type ImageState = 'ready' | 'loading' | 'error';

function getFallbackText(src?: string, alt?: string) {
  return alt || src || 'Image failed to load';
}

function getImageClassName(className: string | undefined, isInsideLink: boolean) {
  return ['markdown-image', !isInsideLink && 'markdown-image-interactive', className]
    .filter(Boolean)
    .join(' ');
}

function MarkdownImage({
  src,
  alt,
  activeFile,
  onOpenLightbox,
  className,
  onClick,
  onKeyDown,
  ...props
}: MarkdownImageProps) {
  const isInsideLink = useContext(MarkdownLinkContext);
  const [imageSrc, setImageSrc] = useState(src || '');
  const [imageState, setImageState] = useState<ImageState>(
    isDirectImageSource(src) ? 'ready' : 'loading'
  );

  useEffect(() => {
    if (isDirectImageSource(src)) {
      setImageSrc(src || '');
      setImageState('ready');
      return;
    }

    let isCancelled = false;
    const source = src || '';
    let resolvedPath = '';

    setImageState('loading');

    try {
      resolvedPath = resolveLocalImagePath(source, activeFile);
    } catch (error) {
      console.warn('Failed to resolve markdown image', { source, path: resolvedPath, error });
      setImageState('error');
      return;
    }

    GetImageData(resolvedPath)
      .then((image) => {
        if (isCancelled) return;
        const fragment = image.mimeType === 'image/svg+xml' ? getReferenceFragment(source) : undefined;
        setImageSrc(image.dataUrl + (fragment ? `#${encodeURIComponent(fragment)}` : ''));
        setImageState('ready');
      })
      .catch((error) => {
        if (isCancelled) return;
        console.warn('Failed to load markdown image', { source, path: resolvedPath, error });
        setImageState('error');
      });

    return () => {
      isCancelled = true;
    };
  }, [activeFile, src]);

  if (imageState === 'loading') {
    return <span className="markdown-image-state">Loading image...</span>;
  }

  if (imageState === 'error') {
    return (
      <span className="markdown-image-state markdown-image-error">
        {getFallbackText(src, alt)}
      </span>
    );
  }

  const openLightbox = () => {
    if (!isInsideLink) {
      onOpenLightbox(imageSrc, alt || '');
    }
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLImageElement>) => {
    onKeyDown?.(event);
    if (event.defaultPrevented || isInsideLink) return;

    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      openLightbox();
    }
  };

  return (
    <img
      {...props}
      style={{ ...props.style, ...(props.height && Number(props.height) > 0 ? { height: Number(props.height) } : {}) }}
      src={imageSrc}
      alt={alt}
      className={getImageClassName(className, isInsideLink)}
      role={isInsideLink ? undefined : 'button'}
      tabIndex={isInsideLink ? undefined : 0}
      onClick={(event) => {
        onClick?.(event);
        if (!event.defaultPrevented && !isInsideLink) {
          openLightbox();
        }
      }}
      onKeyDown={handleKeyDown}
      loading={props.loading || 'lazy'}
      onError={() => setImageState('error')}
    />
  );
}

export default MarkdownImage;
