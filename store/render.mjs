// Renders every slide in config.js to out/ at Play Store sizes.
//   node render.mjs            render everything
//   node render.mjs 02-zoom    render matching slides only
//   node render.mjs --readme   render the GitHub README images to ../docs/images/ (needs ffmpeg)
//   node render.mjs --serve    just serve the preview at http://localhost:4321/store/
//
// Uses your installed Google Chrome through playwright-core (no browser download).

import { createServer } from 'node:http';
import { readFile, mkdir, mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { spawn } from 'node:child_process';
import { extname, join, normalize, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..'); // serve the repo root so the page can reach receiver/logo.svg and the font
const out = join(here, 'out');
const PORT = 4321;

const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.jpg': 'image/jpeg', '.png': 'image/png', '.ttf': 'font/ttf' };

function serve(port) {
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
  return new Promise((ok, fail) => server.once('error', fail).listen(port, () => ok(server)));
}

// Read config.js without a browser, to know which slides and sizes exist.
async function loadConfig() {
  const ctx = { window: {} };
  vm.runInNewContext(await readFile(join(here, 'config.js'), 'utf8'), ctx);
  return ctx.window.STORE;
}

const args = process.argv.slice(2);
// The preview uses a fixed port; renders take any free one, so they work while the preview is open.
const server = await serve(args.includes('--serve') ? PORT : 0);
const base = `http://localhost:${server.address().port}`;

// Opens one page, checks fonts and images loaded, and returns it ready for screenshots.
async function open(browser, id, size) {
  const page = await browser.newPage({ viewport: { width: size.width, height: size.height }, deviceScaleFactor: size.scale });
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await page.goto(`${base}/store/index.html?slide=${encodeURIComponent(id)}`);
  await settle(page, errors);
  if (errors.length) throw new Error(`${id}: ${errors.join('; ')}`);
  return page;
}

async function settle(page, errors = []) {
  const broken = await page.evaluate(async () => {
    await document.fonts.ready;
    await Promise.all([...document.images].map((i) => i.decode().catch(() => {})));
    return [...document.images].filter((i) => !i.naturalWidth).map((i) => i.getAttribute('src'));
  });
  if (broken.length) errors.push(`missing images: ${[...new Set(broken)].join(', ')}`);
}

// Play Store images: opaque PNGs (Play rejects an alpha channel; the canvases are opaque anyway).
async function renderStore(browser, S) {
  const jobs = [
    ...S.slides.map((s) => ({ id: s.id, size: S.sizes.phone, file: `phone/${s.id}.png` })),
    ...S.foldables.map((s) => ({ id: s.id, size: S.sizes[s.size], file: `foldable/${s.id}.png` })),
    { id: S.feature.id, size: S.sizes.feature, file: `${S.feature.id}.png` },
    { id: S.icon.id, size: S.sizes.icon, file: `${S.icon.id}.png` },
  ].filter((j) => !args.length || args.some((a) => j.id.includes(a)));
  await mkdir(join(out, 'phone'), { recursive: true });
  await mkdir(join(out, 'foldable'), { recursive: true });
  for (const j of jobs) {
    const page = await open(browser, j.id, j.size);
    await page.locator('#canvas').screenshot({ path: join(out, j.file) });
    await page.close();
    console.log(`  ${j.file}  ${j.size.width * j.size.scale} x ${j.size.height * j.size.scale}`);
  }
}

// README images, committed to docs/images/: banner, transparent screenshot strip, zoom GIF.
async function renderReadme(browser, S) {
  const R = S.readme;
  const dir = join(root, 'docs', 'images');
  await mkdir(dir, { recursive: true });

  let page = await open(browser, R.banner.id, S.sizes.banner);
  await page.locator('#canvas').screenshot({ path: join(dir, 'banner.png') });
  await page.close();
  console.log('  docs/images/banner.png');

  const { shrink, gap, slides, scale = 1 } = R.strip;
  const stripSize = { width: Math.ceil(slides.length * S.sizes.phone.width * shrink + (slides.length - 1) * gap), height: Math.ceil(S.sizes.phone.height * shrink), scale };
  page = await open(browser, R.strip.id, stripSize);
  await page.locator('#canvas').screenshot({ path: join(dir, 'screenshots.png'), omitBackground: true });
  await page.close();
  console.log('  docs/images/screenshots.png');

  // GIF: screenshot each frame, then ffmpeg builds a palette from all of them and dithers once.
  const frames = await mkdtemp(join(tmpdir(), 'castpic-gif-'));
  const n = Math.round(R.zoom.seconds * R.zoom.fps);
  page = await open(browser, R.zoom.id, S.sizes.zoomGif);
  for (let i = 0; i < n; i++) {
    await page.evaluate((t) => window.frame(t), i / n);
    const errors = [];
    await settle(page, errors);
    if (errors.length) throw new Error(`${R.zoom.id}: ${errors.join('; ')}`);
    await page.locator('#canvas').screenshot({ path: join(frames, `f${String(i).padStart(4, '0')}.png`) });
  }
  await page.close();
  await run('ffmpeg', ['-v', 'error', '-y', '-framerate', String(R.zoom.fps), '-i', join(frames, 'f%04d.png'),
    '-vf', 'split[a][b];[a]palettegen=max_colors=160:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle', '-loop', '0', join(dir, 'zoom.gif')]);
  await rm(frames, { recursive: true });
  console.log(`  docs/images/zoom.gif  ${n} frames`);
}

function run(cmd, cmdArgs) {
  return new Promise((ok, fail) => {
    const p = spawn(cmd, cmdArgs, { stdio: 'inherit' });
    p.on('error', (e) => fail(new Error(`${cmd}: ${e.message} (is it installed? brew install ${cmd})`)));
    p.on('exit', (code) => (code === 0 ? ok() : fail(new Error(`${cmd} exited with ${code}`))));
  });
}

if (args.includes('--serve')) {
  console.log(`Preview: http://localhost:${PORT}/store/  (Ctrl+C to stop)`);
} else {
  const { chromium } = await import('playwright-core');
  const S = await loadConfig();
  const browser = await chromium.launch({ channel: 'chrome' });
  try {
    if (args.includes('--readme')) await renderReadme(browser, S);
    else await renderStore(browser, S);
  } finally {
    await browser.close();
    server.close();
  }
}
