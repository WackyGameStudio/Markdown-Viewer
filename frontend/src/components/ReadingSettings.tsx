import type { ReaderSettings } from '../utils/reader';

export default function ReadingSettings({ value, onChange }: { value: ReaderSettings; onChange: (value: ReaderSettings) => void }) {
  const update = <K extends keyof ReaderSettings>(key: K, next: ReaderSettings[K]) => onChange({ ...value, [key]: next });
  return <div className="dropdown-menu reading-settings" aria-label="Reading settings">
    <label>Theme<select value={value.theme} onChange={event => update('theme', event.target.value as ReaderSettings['theme'])}><option value="dark">Dark</option><option value="light">Light</option></select></label>
    <label>Text size <output>{value.fontSize}px</output><input aria-label="Text size" type="range" min={12} max={28} value={value.fontSize} onChange={event => update('fontSize', +event.target.value)} /></label>
    <label>Line height <output>{value.lineHeight.toFixed(2)}</output><input aria-label="Line height" type="range" min={1.3} max={2.4} step={0.05} value={value.lineHeight} onChange={event => update('lineHeight', +event.target.value)} /></label>
    <label>Content width <output>{value.width}px</output><input aria-label="Content width" type="range" min={600} max={1600} step={50} value={value.width} onChange={event => update('width', +event.target.value)} /></label>
    <label className="check-setting"><input type="checkbox" checked={value.wrapCode} onChange={event => update('wrapCode', event.target.checked)} />Wrap code lines</label>
    <label className="check-setting"><input type="checkbox" checked={value.autoRefresh} onChange={event => update('autoRefresh', event.target.checked)} />Reload changed files automatically</label>
    <label className="check-setting"><input type="checkbox" checked={value.extended} onChange={event => update('extended', event.target.checked)} />Extended Markdown</label>
    <p className="setting-hint">Wiki links [[file|label]], image embeds ![[image.png]], ==highlight==, ^superscript^ and ~subscript~. Use ~~text~~ for strikethrough in this mode.</p>
    <label>Text encoding<select value={value.encoding} onChange={event => update('encoding', event.target.value as ReaderSettings['encoding'])}>
      <option value="auto">Auto (UTF / CP949)</option><option value="utf-8">UTF-8</option><option value="utf-16le">UTF-16 LE</option><option value="utf-16be">UTF-16 BE</option><option value="cp949">CP949 / EUC-KR</option>
    </select></label>
  </div>;
}
