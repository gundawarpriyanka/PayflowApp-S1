#!/usr/bin/env node
/**
 * Generates GalaxyHub's own product illustrations (simple SVG phones tinted per colour).
 * No official images or logos are used.
 *
 * Source of truth for which files to create, in order of preference:
 *   1. a path passed as the first CLI argument
 *   2. ../api/src/main/resources/seed/IMAGES.txt   (written by the galaxyhub-api seed)
 *   3. scripts/product-images.json                 (snapshot kept in this repo)
 *
 * IMAGES.txt format (one per line, "#" comments allowed):
 *   /products/<slug>-<colour-key>.svg  #RRGGBB
 *
 * Usage:  npm run images          (or: node scripts/generate-product-images.mjs [IMAGES.txt])
 */
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const webRoot = resolve(here, "..");
const outDir = join(webRoot, "public", "products");
const snapshotPath = join(here, "product-images.json");
const defaultImagesTxt = resolve(webRoot, "..", "api", "src", "main", "resources", "seed", "IMAGES.txt");

// Fallback colours by keyword when a line has no hex.
const KEYWORD_COLOURS = {
  black: "#1f1f22", jetblack: "#1b1b1d", onyx: "#2a2a2c", white: "#f1f1ef", silver: "#c9cacc",
  gray: "#8e9196", grey: "#8e9196", navy: "#1f2a44", blue: "#3b4a6b", icyblue: "#bfd8e8",
  mint: "#bde3d1", green: "#8fa89a", jade: "#8fa89a", violet: "#6b5b95", lavender: "#c7b8e0",
  pink: "#efc3cf", coral: "#e0614f", red: "#c8423a", yellow: "#f2d675", cream: "#efe6d2",
  gold: "#d8c08a", titanium: "#7d7f84",
};

function parseImagesTxt(text) {
  const entries = [];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith("#")) continue;
    const m = /^(\/products\/[\w.-]+\.svg)\s*(#[0-9a-fA-F]{6})?/.exec(line);
    if (!m) continue;
    entries.push({ path: m[1], hex: m[2] ? m[2].toUpperCase() : guessHex(m[1]) });
  }
  return entries;
}

function guessHex(path) {
  const name = path.replace(/^\/products\//, "").replace(/\.svg$/, "").toLowerCase();
  const tokens = name.split("-").reverse();
  for (let i = 0; i < tokens.length; i++) {
    const joined = tokens.slice(0, i + 1).reverse().join("");
    if (KEYWORD_COLOURS[joined]) return KEYWORD_COLOURS[joined];
    if (KEYWORD_COLOURS[tokens[i]]) return KEYWORD_COLOURS[tokens[i]];
  }
  return "#8e9196";
}

function loadEntries() {
  const arg = process.argv[2];
  const candidates = [arg && resolve(process.cwd(), arg), defaultImagesTxt].filter(Boolean);
  for (const p of candidates) {
    if (existsSync(p)) {
      const entries = parseImagesTxt(readFileSync(p, "utf8"));
      if (entries.length) {
        writeFileSync(snapshotPath, JSON.stringify(entries, null, 2) + "\n");
        console.log(`Read ${entries.length} images from ${p} (snapshot saved to scripts/product-images.json)`);
        return entries;
      }
    }
  }
  if (existsSync(snapshotPath)) {
    const entries = JSON.parse(readFileSync(snapshotPath, "utf8"));
    console.log(`Read ${entries.length} images from scripts/product-images.json`);
    return entries;
  }
  console.warn("No image list found; generating the placeholder only.");
  return [];
}

// ---------- colour helpers ----------
const clamp = (n) => Math.max(0, Math.min(255, Math.round(n)));
function hexToRgb(hex) {
  const h = hex.replace("#", "");
  return [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16));
}
const rgbToHex = (rgb) => "#" + rgb.map((v) => clamp(v).toString(16).padStart(2, "0")).join("").toUpperCase();
function mix(a, b, t) {
  const x = hexToRgb(a);
  const y = hexToRgb(b);
  return rgbToHex(x.map((v, i) => v + (y[i] - v) * t));
}
const lighten = (c, t) => mix(c, "#FFFFFF", t);
const darken = (c, t) => mix(c, "#000000", t);
function luminance(hex) {
  const [r, g, b] = hexToRgb(hex).map((v) => {
    const s = v / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function palette(hex) {
  const light = luminance(hex) > 0.5;
  return {
    body: hex,
    bodyHi: lighten(hex, light ? 0.55 : 0.28),
    bodyLo: darken(hex, light ? 0.1 : 0.35),
    edge: darken(hex, light ? 0.22 : 0.45),
    frame: light ? darken(hex, 0.12) : lighten(hex, 0.12),
    ring: light ? darken(hex, 0.25) : lighten(hex, 0.22),
    wallTop: mix(hex, "#5B6CFF", 0.6),
    wallBottom: mix(hex, "#0A0F2C", 0.72),
    wallGlow: lighten(mix(hex, "#9FB4FF", 0.4), 0.35),
  };
}

// ---------- drawing primitives ----------
let uid = 0;
function defs(p) {
  const id = `g${uid++}`;
  return {
    id,
    svg: `
    <linearGradient id="${id}-body" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="${p.bodyHi}"/>
      <stop offset="0.45" stop-color="${p.body}"/>
      <stop offset="1" stop-color="${p.bodyLo}"/>
    </linearGradient>
    <linearGradient id="${id}-wall" x1="0" y1="0" x2="0.35" y2="1">
      <stop offset="0" stop-color="${p.wallTop}"/>
      <stop offset="1" stop-color="${p.wallBottom}"/>
    </linearGradient>
    <radialGradient id="${id}-glow" cx="0.5" cy="0.5" r="0.5">
      <stop offset="0" stop-color="${p.wallGlow}" stop-opacity="0.95"/>
      <stop offset="1" stop-color="${p.wallGlow}" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="${id}-sheen" x1="0" y1="0" x2="1" y2="0">
      <stop offset="0" stop-color="#FFFFFF" stop-opacity="0"/>
      <stop offset="0.5" stop-color="#FFFFFF" stop-opacity="0.18"/>
      <stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/>
    </linearGradient>
    <filter id="${id}-shadow" x="-30%" y="-30%" width="160%" height="160%">
      <feGaussianBlur stdDeviation="14"/>
    </filter>`,
  };
}

function lens(cx, cy, r, p) {
  return `
    <circle cx="${cx}" cy="${cy}" r="${r + 4}" fill="${p.ring}" stroke="${p.edge}" stroke-width="1.5"/>
    <circle cx="${cx}" cy="${cy}" r="${r}" fill="#101114"/>
    <circle cx="${cx}" cy="${cy}" r="${r * 0.55}" fill="#1E2433"/>
    <circle cx="${cx - r * 0.3}" cy="${cy - r * 0.3}" r="${r * 0.18}" fill="#FFFFFF" fill-opacity="0.55"/>`;
}

function shadow(id, cx, cy, rx, ry) {
  return `<ellipse cx="${cx}" cy="${cy}" rx="${rx}" ry="${ry}" fill="#0B1233" fill-opacity="0.22" filter="url(#${id}-shadow)"/>`;
}

/** Screen with gradient wallpaper. */
function screen(id, x, y, w, h, r, { punch = true, crease = false, hinge = false } = {}) {
  const clip = `${id}-clip-${x}-${y}`;
  return `
    <clipPath id="${clip}"><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}"/></clipPath>
    <g clip-path="url(#${clip})">
      <rect x="${x}" y="${y}" width="${w}" height="${h}" fill="url(#${id}-wall)"/>
      <circle cx="${x + w * 0.78}" cy="${y + h * 0.28}" r="${Math.max(w, h) * 0.42}" fill="url(#${id}-glow)"/>
      <circle cx="${x + w * 0.1}" cy="${y + h * 0.92}" r="${Math.max(w, h) * 0.35}" fill="url(#${id}-glow)" opacity="0.55"/>
      <path d="M ${x} ${y + h * 0.62} C ${x + w * 0.35} ${y + h * 0.5}, ${x + w * 0.6} ${y + h * 0.78}, ${x + w} ${y + h * 0.6} L ${x + w} ${y + h} L ${x} ${y + h} Z" fill="#FFFFFF" fill-opacity="0.07"/>
      ${crease ? `<rect x="${x + w / 2 - 3}" y="${y}" width="6" height="${h}" fill="url(#${id}-sheen)"/>` : ""}
      ${hinge ? `<rect x="${x}" y="${y + h / 2 - 3}" width="${w}" height="6" fill="#FFFFFF" fill-opacity="0.12"/>` : ""}
    </g>
    ${punch ? `<circle cx="${x + w / 2}" cy="${y + 16}" r="5.5" fill="#05060A"/>` : ""}`;
}

// ---------- device layouts (viewBox 600 x 600) ----------
function barPhone(p, id, { ultra = false } = {}) {
  const r = ultra ? 22 : 38;
  // back (left, behind)
  const bx = 128, by = 58, bw = 206, bh = 446;
  const cams = ultra
    ? lens(bx + 52, by + 62, 20, p) + lens(bx + 52, by + 118, 20, p) + lens(bx + 52, by + 174, 20, p) +
      lens(bx + 104, by + 62, 13, p) + lens(bx + 104, by + 106, 13, p) +
      `<circle cx="${bx + 104}" cy="${by + 146}" r="6" fill="#F3E9C6" stroke="${p.edge}"/>`
    : lens(bx + 50, by + 58, 19, p) + lens(bx + 50, by + 112, 19, p) + lens(bx + 50, by + 166, 19, p) +
      `<circle cx="${bx + 94}" cy="${by + 58}" r="6" fill="#F3E9C6" stroke="${p.edge}"/>`;
  const back = `
    <rect x="${bx}" y="${by}" width="${bw}" height="${bh}" rx="${r}" fill="url(#${id}-body)" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${bx + 6}" y="${by + 6}" width="${bw - 12}" height="${bh - 12}" rx="${r - 5}" fill="none" stroke="#FFFFFF" stroke-opacity="0.18"/>
    ${cams}`;
  // front (right, in front)
  const fx = 262, fy = 96, fw = 210, fh = 452;
  const front = `
    <rect x="${fx}" y="${fy}" width="${fw}" height="${fh}" rx="${r}" fill="${p.frame}" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${fx + 5}" y="${fy + 5}" width="${fw - 10}" height="${fh - 10}" rx="${r - 4}" fill="#07080C"/>
    ${screen(id, fx + 10, fy + 10, fw - 20, fh - 20, r - 8)}
    <rect x="${fx + fw}" y="${fy + 110}" width="3" height="56" rx="1.5" fill="${p.edge}"/>`;
  return shadow(id, 300, 552, 190, 16) + back + front;
}

function foldPhone(p, id) {
  // folded device (left, behind) showing its back with the camera strip
  const bx = 70, by = 70, bw = 196, bh = 430;
  const back = `
    <rect x="${bx}" y="${by}" width="${bw}" height="${bh}" rx="26" fill="url(#${id}-body)" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${bx + 30}" y="${by + 26}" width="60" height="170" rx="30" fill="${p.bodyLo}" stroke="${p.edge}" stroke-width="1.5"/>
    ${lens(bx + 60, by + 60, 17, p)}${lens(bx + 60, by + 111, 17, p)}${lens(bx + 60, by + 162, 17, p)}
    <circle cx="${bx + 112}" cy="${by + 52}" r="6" fill="#F3E9C6" stroke="${p.edge}"/>
    <rect x="${bx + bw - 12}" y="${by + 8}" width="8" height="${bh - 16}" rx="4" fill="${p.edge}" fill-opacity="0.5"/>`;
  // unfolded device (right, in front)
  const fx = 196, fy = 108, fw = 352, fh = 410;
  const front = `
    <rect x="${fx}" y="${fy}" width="${fw}" height="${fh}" rx="24" fill="${p.frame}" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${fx + 5}" y="${fy + 5}" width="${fw - 10}" height="${fh - 10}" rx="20" fill="#07080C"/>
    ${screen(id, fx + 11, fy + 11, fw - 22, fh - 22, 14, { punch: false, crease: true })}
    <circle cx="${fx + fw * 0.75}" cy="${fy + 26}" r="5" fill="#05060A"/>
    <line x1="${fx + fw / 2}" y1="${fy}" x2="${fx + fw / 2}" y2="${fy + 5}" stroke="${p.edge}" stroke-width="2"/>
    <line x1="${fx + fw / 2}" y1="${fy + fh - 5}" x2="${fx + fw / 2}" y2="${fy + fh}" stroke="${p.edge}" stroke-width="2"/>`;
  return shadow(id, 310, 540, 230, 16) + back + front;
}

function flipPhone(p, id) {
  // closed flip (left, in front) with its cover screen
  const cx = 96, cy = 268, cw = 206, ch = 230;
  const closed = `
    <rect x="${cx}" y="${cy}" width="${cw}" height="${ch}" rx="40" fill="url(#${id}-body)" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${cx + 12}" y="${cy + 12}" width="${cw - 24}" height="${ch - 64}" rx="30" fill="#07080C"/>
    ${screen(id, cx + 17, cy + 17, cw - 34, ch - 74, 26, { punch: false })}
    ${lens(cx + 50, cy + 48, 16, p)}${lens(cx + 98, cy + 48, 16, p)}
    <rect x="${cx + 6}" y="${cy + ch - 34}" width="${cw - 12}" height="4" rx="2" fill="${p.edge}" fill-opacity="0.35"/>`;
  // open flip (right, behind)
  const fx = 300, fy = 58, fw = 196, fh = 484;
  const open = `
    <rect x="${fx}" y="${fy}" width="${fw}" height="${fh}" rx="34" fill="${p.frame}" stroke="${p.edge}" stroke-width="2"/>
    <rect x="${fx + 5}" y="${fy + 5}" width="${fw - 10}" height="${fh - 10}" rx="30" fill="#07080C"/>
    ${screen(id, fx + 10, fy + 10, fw - 20, fh - 20, 26, { hinge: true })}
    <rect x="${fx - 3}" y="${fy + fh / 2 - 14}" width="4" height="28" rx="2" fill="${p.edge}"/>
    <rect x="${fx + fw - 1}" y="${fy + fh / 2 - 14}" width="4" height="28" rx="2" fill="${p.edge}"/>`;
  return shadow(id, 300, 552, 200, 16) + open + closed;
}

function render(hex, kind) {
  const p = palette(hex);
  const d = defs(p);
  const body =
    kind === "fold" ? foldPhone(p, d.id) : kind === "flip" ? flipPhone(p, d.id) : barPhone(p, d.id, { ultra: kind === "ultra" });
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 600" width="600" height="600" role="img">
  <defs>${d.svg}
  </defs>
  ${body}
</svg>
`;
}

function kindFor(path) {
  const n = path.toLowerCase();
  if (n.includes("fold")) return "fold";
  if (n.includes("flip")) return "flip";
  if (n.includes("ultra")) return "ultra";
  return "bar";
}

// ---------- main ----------
mkdirSync(outDir, { recursive: true });
const entries = loadEntries();
let count = 0;
for (const { path, hex } of entries) {
  const file = join(outDir, path.replace(/^\/products\//, ""));
  writeFileSync(file, render(hex, kindFor(path)));
  count++;
}
writeFileSync(join(outDir, "placeholder.svg"), render("#C4C7CE", "bar"));
console.log(`Generated ${count} product image(s) + placeholder.svg in public/products/`);
