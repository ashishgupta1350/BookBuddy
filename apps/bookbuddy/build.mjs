import { build } from 'esbuild';
import { readFileSync, copyFileSync, mkdirSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
const out = 'src/main/assets/';
mkdirSync(out, { recursive: true });
for (const file of ['index.html', 'style.css']) copyFileSync('web/' + file, out + file);
for (const file of ['gutenberg.tsv', 'open-audio.tsv']) copyFileSync('catalog/' + file, out + file);
copyFileSync(
  'node_modules/@fontsource-variable/dm-sans/files/dm-sans-latin-wght-normal.woff2',
  out + 'sans.woff2',
);
copyFileSync('node_modules/@fontsource/lora/files/lora-latin-600-normal.woff2', out + 'serif.woff2');
copyFileSync('../../LICENSE', out + 'license.txt');
let notices = readFileSync('NOTICE.md', 'utf8');
for (const dep of [
  '../../packages/foliate-js',
  'node_modules/@fontsource/lora',
  'node_modules/@fontsource-variable/dm-sans',
  'node_modules/lucide',
  'node_modules/tinycolor2',
  'node_modules/construct-style-sheets-polyfill',
]) {
  for (const file of ['LICENSE', 'LICENSE.md', 'LICENSE.txt', 'OFL.txt'])
    try {
      notices += '\n\n' + dep + '\n' + readFileSync(dep + '/' + file, 'utf8');
      break;
    } catch {}
}
for (const name of ['libtorrent4j', 'libtorrent', 'fflate', 'jsoup', 'zip.js', 'LICENSE-2.0.txt'])
  notices += '\n\n' + name + '\n' + readFileSync('notices/' + name + '.txt', 'utf8');
writeFileSync(out + 'notices.txt', notices);
await build({
  entryPoints: ['web/main.js'],
  bundle: true,
  minify: true,
  legalComments: 'inline',
  target: 'chrome100',
  outfile: out + 'bundle.js',
  nodePaths: [resolve('node_modules')],
  define: { 'process.env.NEXT_PUBLIC_APP_PLATFORM': '"android"' },
  tsconfigRaw: { compilerOptions: { useDefineForClassFields: true } },
  alias: {
    'foliate-js': resolve('../../packages/foliate-js'),
    '@/utils/zip': resolve('../readest-app/src/utils/zip.ts'),
  },
  plugins: [
    {
      name: 'android-reader',
      setup(b) {
        // Use Readest's document loader with Android local files. The catalog and picker
        // accept only binary books, so web-page and text conversion modules are excluded.
        b.onResolve(
          {
            filter:
              /^(@\/(utils\/(md|txt|html|misc|path|spread|tauriEpubBridge)|libs\/pdfImageShrink)|@pdfjs\/pdf.min.mjs|foliate-js\/pdf.js)$/,
          },
          () => ({ path: resolve('web/platform.js') }),
        );
        // Android PdfRenderer handles PDFs. Do not allow scripts in book frames.
        b.onResolve({ filter: /^\.\/pdf\.js$/ }, () => ({ path: 'pdf', namespace: 'pdf' }));
        b.onLoad({ filter: /.*/, namespace: 'pdf' }, () => ({
          contents: 'export function makePDF(){ throw Error("Use the PDF viewer") }',
        }));
        b.onLoad({ filter: /foliate-js[\\/].*\.js$/ }, ({ path }) => ({
          contents: readFileSync(path, 'utf8')
            .replaceAll('allow-same-origin allow-scripts', 'allow-same-origin')
            .replaceAll('allow-scripts allow-same-origin', 'allow-same-origin'),
        }));
      },
    },
  ],
});
