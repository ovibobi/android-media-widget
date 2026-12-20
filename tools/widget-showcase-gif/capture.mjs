#!/usr/bin/env node
/**
 * capture.mjs — renders the showcase frames from frame-generator.html with headless
 * Microsoft Edge over the Chrome DevTools Protocol (CDP).
 *
 * Usage (run from the repo root; outputs default to the git-ignored scratch folder
 * <repo>/.cache/widget-showcase-gif/, override with --out <dir>):
 *   node tools/widget-showcase-gif/capture.mjs --variant transparent [--out <frames-dir>] [--only 0,45,90]
 *   node tools/widget-showcase-gif/capture.mjs --variant stage [--out <frames-dir>]
 *   node tools/widget-showcase-gif/capture.mjs --variant transparent --inspect [--out <dir>]
 *   node tools/widget-showcase-gif/capture.mjs --variant stage --style 3 [--out <dir>]
 *
 *   --style N   renders only style N (1..8) as a single settled PNG at 2x (used for
 *               static README heroes / OG / social images); rounded corners come from
 *               Edge's own antialiasing, so the PNG is directly usable. Default output
 *               folder: .cache/widget-showcase-gif/stills/.
 *   --inspect   prints the measured widget layout (no frames captured).
 *
 * Defaults: frames -> .cache/widget-showcase-gif/frames-<variant>/,
 *           stills -> .cache/widget-showcase-gif/stills/,
 *           inspect -> .cache/widget-showcase-gif/layout-inspect-<variant>.json.
 * Edge's throwaway browser profile stays in the OS temp folder (not in the repo).
 *
 * Requires Node.js 22+ (global fetch + WebSocket) and Microsoft Edge installed
 * (auto-detected in the default Windows/macOS locations or on PATH; override with the
 * EDGE_PATH environment variable). Each animation frame is captured as a PNG at 2x
 * (deviceScaleFactor=2) with a square outer edge (the rounded mask is applied
 * analytically in assemble.py); assemble.py downscales to 1x and assembles the GIF.
 */
import { spawn } from 'node:child_process';
import { mkdir, writeFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { fileURLToPath, pathToFileURL } from 'node:url';
import net from 'node:net';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(__dirname, '..', '..');
const CACHE_DIR = path.join(REPO_ROOT, '.cache', 'widget-showcase-gif');

const EDGE_CANDIDATES = [
  process.env.EDGE_PATH,
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge',
  'msedge.exe',
  'microsoft-edge',
  'microsoft-edge-stable'
].filter(Boolean);

function parseArgs(argv) {
  const args = { variant: 'transparent', out: null, only: null, inspect: false, port: 0, style: null };
  for (let i = 2; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--variant') args.variant = argv[++i];
    else if (a === '--out') args.out = argv[++i];
    else if (a === '--only') args.only = argv[++i].split(',').map((s) => parseInt(s, 10));
    else if (a === '--inspect') args.inspect = true;
    else if (a === '--port') args.port = parseInt(argv[++i], 10);
    else if (a === '--style') args.style = parseInt(argv[++i], 10);
    else if (a === '--help' || a === '-h') {
      console.log('Usage: node capture.mjs --variant transparent|stage [--out <dir>] [--only i,j | --style 1..8] | --inspect');
      console.log('  Without --out, output goes to <repo>/.cache/widget-showcase-gif/ (git-ignored).');
      process.exit(0);
    }
  }
  if (!['transparent', 'stage'].includes(args.variant)) {
    throw new Error("--variant must be 'transparent' or 'stage'");
  }
  return args;
}

function findEdge() {
  for (const p of EDGE_CANDIDATES) {
    if (p === 'msedge.exe' || p === 'microsoft-edge' || p === 'microsoft-edge-stable') continue; // PATH fallback below
    if (existsSync(p)) return p;
  }
  // Last resort: let spawn try the PATH lookup (ENOENT surfaces with a clear message).
  return process.platform === 'win32' ? 'msedge.exe' : 'microsoft-edge';
}

function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const port = srv.address().port;
      srv.close(() => resolve(port));
    });
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function waitForDevTools(port, timeoutMs = 25000) {
  const start = Date.now();
  let lastErr = null;
  while (Date.now() - start < timeoutMs) {
    try {
      const res = await fetch(`http://127.0.0.1:${port}/json/version`);
      if (res.ok) return await res.json();
    } catch (e) { lastErr = e; }
    await sleep(150);
  }
  throw new Error('Edge DevTools endpoint did not start: ' + (lastErr && lastErr.message));
}

class CDP {
  constructor(wsUrl) {
    this.wsUrl = wsUrl;
    this.id = 0;
    this.pending = new Map();
    this.events = [];
  }
  connect() {
    return new Promise((resolve, reject) => {
      this.ws = new WebSocket(this.wsUrl);
      this.ws.addEventListener('open', () => resolve());
      this.ws.addEventListener('error', (e) => reject(new Error('WebSocket error: ' + (e.message || e.type))));
      this.ws.addEventListener('message', (ev) => {
        let msg;
        try { msg = JSON.parse(typeof ev.data === 'string' ? ev.data : String(ev.data)); }
        catch { return; }
        if (msg.id && this.pending.has(msg.id)) {
          const { resolve: res, reject: rej } = this.pending.get(msg.id);
          this.pending.delete(msg.id);
          if (msg.error) rej(new Error(msg.error.message || JSON.stringify(msg.error)));
          else res(msg.result);
        } else if (msg.method) {
          this.events.push(msg);
        }
      });
    });
  }
  send(method, params = {}) {
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }
  async eval(expression, { awaitPromise = false, returnByValue = true } = {}) {
    const r = await this.send('Runtime.evaluate', { expression, awaitPromise, returnByValue });
    if (r.exceptionDetails) throw new Error('JS exception: ' + JSON.stringify(r.exceptionDetails.exception || r.exceptionDetails));
    return r.result ? r.result.value : undefined;
  }
  close() {
    try { this.ws.close(); } catch {}
  }
}

async function main() {
  const args = parseArgs(process.argv);
  // Animation frames use square outer corners (assemble.py applies one analytic rounded
  // mask to every frame). --style stills keep the page's own rounded, antialiased corners.
  const isStill = args.style !== null && !Number.isNaN(args.style);
  // All captured files default into the git-ignored scratch cache; --out overrides.
  if (!args.out) {
    if (args.inspect) args.out = CACHE_DIR;
    else if (isStill) args.out = path.join(CACHE_DIR, 'stills');
    else args.out = path.join(CACHE_DIR, 'frames-' + args.variant);
  }
  args.out = path.resolve(args.out);
  const edgePath = findEdge();
  const port = args.port || await freePort();
  // Keep Edge's throwaway profile out of the repo (OS temp folder, reused across runs).
  const profileDir = path.join(os.tmpdir(), 'media-widget-showcase-edge-profile-' + args.variant);
  await mkdir(profileDir, { recursive: true });

  const pageUrl = pathToFileURL(path.join(__dirname, 'frame-generator.html')).href
    + '?variant=' + encodeURIComponent(args.variant) + (isStill ? '' : '&clip=external');
  const edgeArgs = [
    '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run', '--no-default-browser-check',
    '--force-color-profile=srgb', '--disable-lcd-text', '--disable-extensions', '--mute-audio',
    '--remote-debugging-port=' + port, '--user-data-dir=' + profileDir,
    'about:blank'
  ];

  console.log('[capture] launching Edge:', edgePath);
  const child = spawn(edgePath, edgeArgs, { stdio: ['ignore', 'ignore', 'pipe'], windowsHide: true });
  let edgeErr = '';
  child.stderr.on('data', (d) => { edgeErr += d.toString(); });
  child.on('error', (e) => { console.error('[capture] Edge spawn error:', e.message); });

  let cdp = null;
  let exitCode = 0;
  try {
    const version = await waitForDevTools(port);
    console.log('[capture] DevTools ready, browser:', version.Browser);

    // Open a new page target (PUT is required by modern Chromium).
    let target;
    const newRes = await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' });
    if (newRes.ok) target = await newRes.json();
    else {
      const list = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
      target = list.find((t) => t.type === 'page');
    }
    if (!target || !target.webSocketDebuggerUrl) throw new Error('No page target from Edge: ' + JSON.stringify(target));

    cdp = new CDP(target.webSocketDebuggerUrl);
    await cdp.connect();
    await cdp.send('Page.enable');
    await cdp.send('Runtime.enable');
    // Transparent page background (rounded corners / stage corners rely on real alpha).
    await cdp.send('Emulation.setDefaultBackgroundColorOverride', { color: { r: 0, g: 0, b: 0, a: 0 } });
    await cdp.send('Emulation.setDeviceMetricsOverride', { width: 960, height: 320, deviceScaleFactor: 2, mobile: false });
    await cdp.send('Page.navigate', { url: pageUrl });

    // Wait for the page + fonts.
    const t0 = Date.now();
    let ready = false;
    while (Date.now() - t0 < 20000) {
      try {
        ready = await cdp.eval('document.readyState === "complete" && window.__ready === true');
      } catch { ready = false; }
      if (ready) break;
      await sleep(100);
    }
    if (!ready) throw new Error('frame-generator.html did not become ready');

    const meta = JSON.parse(await cdp.eval('JSON.stringify(window.__meta)'));

    // Resize the emulated viewport to the variant's CSS size (2x device scale -> PNG is double).
    await cdp.send('Emulation.setDeviceMetricsOverride', {
      width: meta.width, height: meta.height, deviceScaleFactor: meta.renderScale, mobile: false
    });
    await sleep(120);
    await cdp.eval('window.renderAt(0)');

    if (args.inspect) {
      const rep = JSON.parse(await cdp.eval('JSON.stringify(window.__inspect())'));
      const inspectPath = path.join(args.out, 'layout-inspect-' + args.variant + '.json');
      await mkdir(path.dirname(inspectPath), { recursive: true });
      await writeFile(inspectPath, JSON.stringify({ meta, layout: rep }, null, 2));
      console.log('[capture] layout inspect ->', inspectPath);
      for (const r of rep) {
        console.log(`  ${r.label}: title ${r.title.scrollWidth}/${r.title.clientWidth}px ` +
          `artist ${r.artist.scrollWidth}/${r.artist.clientWidth}px ` +
          `controls x=${r.controls.x} w=${r.controls.w} play=${r.play.w}x${r.play.h} ` +
          `clock x=${r.clock.x} y=${r.clock.y} progress x=${r.progress.x} y=${r.progress.y} w=${r.progress.w} h=${r.progress.h}`);
      }
    } else if (isStill) {
      await mkdir(args.out, { recursive: true });
      const k = Math.max(0, Math.min(meta.styles.length - 1, Math.round(args.style) - 1));
      const ms = k * meta.slotMs;
      await cdp.eval(`window.renderAt(${ms}); new Promise(r => requestAnimationFrame(r))`, { awaitPromise: true });
      const shot = await cdp.send('Page.captureScreenshot', {
        format: 'png', fromSurface: true, captureBeyondViewport: false,
        clip: { x: 0, y: 0, width: meta.width, height: meta.height, scale: 1 }
      });
      const buf = Buffer.from(shot.data, 'base64');
      const name = `style-${k + 1}-${args.variant}.png`;
      await writeFile(path.join(args.out, name), buf);
      console.log(`[capture] static style ${k + 1} (${meta.styles[k].label}) -> ${path.join(args.out, name)} ` +
        `(${meta.width * meta.renderScale}x${meta.height * meta.renderScale}px PNG, ${(buf.length / 1024).toFixed(0)}KB)`);
    } else {
      await mkdir(args.out, { recursive: true });
      await writeFile(path.join(args.out, 'manifest.json'), JSON.stringify(meta, null, 2));

      const indices = args.only ? args.only : Array.from({ length: meta.frameCount }, (_, i) => i);
      const tStart = Date.now();
      for (let n = 0; n < indices.length; n++) {
        const i = indices[n];
        const ms = i * meta.frameMs;
        await cdp.eval(`window.renderAt(${ms}); new Promise(r => requestAnimationFrame(r))`, { awaitPromise: true });
        const shot = await cdp.send('Page.captureScreenshot', {
          format: 'png', fromSurface: true, captureBeyondViewport: false,
          clip: { x: 0, y: 0, width: meta.width, height: meta.height, scale: 1 }
        });
        const buf = Buffer.from(shot.data, 'base64');
        const name = 'frame_' + String(i).padStart(4, '0') + '.png';
        await writeFile(path.join(args.out, name), buf);
        if ((n + 1) % 25 === 0 || n === indices.length - 1) {
          const el = ((Date.now() - tStart) / 1000).toFixed(1);
          console.log(`[capture] ${args.variant}: ${n + 1}/${indices.length} frames (${el}s, last ${name} ${(buf.length / 1024).toFixed(0)}KB)`);
        }
      }
      console.log(`[capture] done: ${indices.length} frame(s) x ${meta.width * meta.renderScale}x${meta.height * meta.renderScale}px -> ${args.out}`);
    }
  } catch (err) {
    console.error('[capture] ERROR:', err.message);
    if (edgeErr) console.error('[capture] edge stderr tail:', edgeErr.slice(-800));
    exitCode = 1;
  } finally {
    if (cdp) {
      try { await Promise.race([cdp.send('Browser.close'), sleep(800)]); } catch {}
      cdp.close();
    }
    try { child.kill(); } catch {}
  }
  process.exit(exitCode);
}

main();
