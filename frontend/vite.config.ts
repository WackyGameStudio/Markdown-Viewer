import path from 'node:path'
import { createRequire } from 'node:module'
import {defineConfig, normalizePath} from 'vite'
import react from '@vitejs/plugin-react'
import { viteStaticCopy } from 'vite-plugin-static-copy'

const require = createRequire(import.meta.url)
const pdfjsDistPath = path.dirname(require.resolve('pdfjs-dist/package.json'))

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [
    react(),
    viteStaticCopy({
      targets: ['cmaps', 'wasm', 'standard_fonts'].map((directory) => ({
        src: normalizePath(path.join(pdfjsDistPath, directory, '*')),
        dest: directory,
        rename: { stripBase: true },
      })),
    }),
  ]
})
