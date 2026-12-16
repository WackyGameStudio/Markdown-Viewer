// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import mermaid from 'mermaid';
import Mermaid from './Mermaid';
vi.mock('mermaid', () => ({ default: { initialize: vi.fn(), render: vi.fn() } }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });
it('reports asynchronous render failures and displays escaped diagram source', async () => {
  vi.mocked(mermaid.render).mockRejectedValue(new Error('Invalid <script> diagram'));
  const { container } = render(<Mermaid chart={'<script>bad</script>'} />);
  expect((await screen.findByRole('alert')).textContent).toContain('Invalid <script> diagram');
  expect(container.querySelector('script')).toBeNull();
});
it('binds diagram interactions after sanitizing the SVG', async () => {
  const bindFunctions = vi.fn();
  vi.mocked(mermaid.render).mockResolvedValue({ svg: '<svg><g id="ok"></g><script>bad()</script></svg>', diagramType: 'flowchart', bindFunctions });
  const { container } = render(<Mermaid chart="flowchart LR\nA-->B" />);
  await waitFor(() => expect(bindFunctions).toHaveBeenCalledTimes(1));
  expect(container.querySelector('svg #ok')).toBeTruthy(); expect(container.querySelector('script')).toBeNull();
});
it.each(['dark', 'light'] as const)('preserves HTML node and edge labels in the %s theme while removing active content', async theme => {
  const bindFunctions = vi.fn();
  vi.mocked(mermaid.render).mockResolvedValue({
    svg: `<svg xmlns="http://www.w3.org/2000/svg" id="diagram">
      <style>#diagram .nodeLabel { color: #111; } #diagram rect { fill: #eee; }</style>
      <g class="node"><rect width="160" height="60"/><foreignObject width="160" height="60">
        <div xmlns="http://www.w3.org/1999/xhtml"><span class="nodeLabel"><p>문서 <strong>열기</strong><br/>다음 단계</p></span>
          <script>bad()</script><img src="safe.png" onerror="bad()"/><a href="javascript:bad()">unsafe link</a>
        </div>
      </foreignObject></g>
      <g class="edgeLabel"><foreignObject width="40" height="20"><div xmlns="http://www.w3.org/1999/xhtml"><span>예</span></div></foreignObject></g>
    </svg>`, diagramType: 'flowchart', bindFunctions,
  });
  const { container } = render(<Mermaid chart="flowchart TD\nA-->B" theme={theme} />);
  await waitFor(() => expect(bindFunctions).toHaveBeenCalledTimes(1));
  expect(container.querySelector('.nodeLabel')?.textContent).toBe('문서 열기다음 단계');
  expect(container.querySelector('.nodeLabel strong')?.textContent).toBe('열기');
  expect(container.querySelector('.nodeLabel br')).not.toBeNull();
  expect(container.querySelector('.edgeLabel')?.textContent).toBe('예');
  expect(container.querySelector('style')?.textContent).toContain('fill: #eee');
  expect(container.querySelector('script, [onerror], a[href^="javascript:"]')).toBeNull();
  expect(mermaid.initialize).toHaveBeenCalledWith(expect.objectContaining({ theme: theme === 'dark' ? 'dark' : 'default', securityLevel: 'strict' }));
});
it('removes the global tooltip when leaving the last diagram', async () => {
  const bindFunctions = () => { const tooltip = document.createElement('div'); tooltip.className = 'mermaidTooltip'; tooltip.textContent = 'Temporary tooltip'; document.body.append(tooltip); };
  vi.mocked(mermaid.render).mockResolvedValue({ svg: '<svg><g /></svg>', diagramType: 'flowchart', bindFunctions });
  const { unmount } = render(<Mermaid chart="flowchart LR\nA-->B" />);
  await screen.findByText('Temporary tooltip');
  unmount(); expect(document.querySelector('.mermaidTooltip')).toBeNull();
});
