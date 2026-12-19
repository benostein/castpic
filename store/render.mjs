// Renders every slide in config.js to out/ at Play Store sizes.
//   node render.mjs            render everything
//   node render.mjs 02-zoom    render matching slides only
//   node render.mjs --serve    just serve the preview at http://localhost:4321/store/
//
// Uses your installed Google Chrome through playwright-core (no browser download).

import { createServer } from 'node:http';
import { readFile, mkdir } from 'node:fs/promises';
import { extname, join, normalize, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..'); // serve the repo root so the page can reach receiver/logo.svg and the font
const out = join(here, 'out');
const PORT = 4321;

const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.jpg': 'image/jpeg', '.png': 'image/png', '.ttf': 'font/ttf' };

function serve() {
  const server = createServer(async (req, res) => {
    const path = normalize(decodeURIComponent(new URL(req.url, 'http://x').pathname)).replace(/^(\.\.[/\\])+/, '');
    try {
      const file = join(root, path.endsWith('/') ? path + 'index.html' : path);
      if (!file.startsWith(root)) throw new Error('outside root');
      const body = await readFile(file);
      res.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream', 'cache-control': 'no-store' });
      res.end(body);
    } catch {
      res.writeHead(404).end();
    }
  });
  return new Promise((ok) => server.listen(PORT, () => ok(server)));
}

// Read config.js without a browser, to know which slides and sizes exist.
async function loadConfig() {
  const ctx = { window: {} };
  vm.runInNewContext(await readFile(join(here, 'config.js'), 'utf8'), ctx);
  return ctx.window.STORE;
}

const args = process.argv.slice(2);
const server = await serve();

if (args.includes('--serve')) {
  console.log(`Preview: http://localhost:${PORT}/store/  (Ctrl+C to stop)`);
} else {
  const { chromium } = await import('playwright-core');
  const S = await loadConfig();
  const jobs = [
    ...S.slides.map((s) => ({ id: s.id, size: S.sizes.phone, file: `phone/${s.id}.png` })),
    { id: S.feature.id, size: S.sizes.feature, file: `${S.feature.id}.png` },
    { id: S.icon.id, size: S.sizes.icon, file: `${S.icon.id}.png` },
  ].filter((j) => !args.length || args.some((a) => j.id.includes(a)));

  await mkdir(join(out, 'phone'), { recursive: true });
  const browser = await chromium.launch({ channel: 'chrome' });
  try {
    for (const j of jobs) {
      const page = await browser.newPage({ viewport: { width: j.size.width, height: j.size.height }, deviceScaleFactor: j.size.scale });
      const errors = [];
      page.on('pageerror', (e) => errors.push(e.message));
      await page.goto(`http://localhost:${PORT}/store/index.html?slide=${encodeURIComponent(j.id)}`);
      const broken = await page.evaluate(async () => {
        await document.fonts.ready;
        await Promise.all([...document.images].map((i) => i.decode().catch(() => {})));
        return [...document.images].filter((i) => !i.naturalWidth).map((i) => i.getAttribute('src'));
      });
      if (broken.length) errors.push(`missing images: ${[...new Set(broken)].join(', ')}`);
      if (errors.length) throw new Error(`${j.id}: ${errors.join('; ')}`);
      // JPEG-free and opaque: Play rejects PNGs with an alpha channel, and the canvas is opaque anyway.
      await page.locator('#canvas').screenshot({ path: join(out, j.file), omitBackground: false });
      await page.close();
      console.log(`  ${j.file}  ${j.size.width * j.size.scale} x ${j.size.height * j.size.scale}`);
    }
  } finally {
    await browser.close();
    server.close();
  }
}
