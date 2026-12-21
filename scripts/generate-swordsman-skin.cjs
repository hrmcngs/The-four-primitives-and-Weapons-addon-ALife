#!/usr/bin/env node
// Black travel clothing drawn from pixel rules, with the user-provided head and hands preserved.
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const W = 64, H = 64;
const pixels = Buffer.alloc(W * H * 4);
const palette = {
  skin: [229, 227, 227], hair: [43, 40, 35], cloth: [35, 36, 39],
  collar: [201, 191, 160], belt: [111, 71, 46], trousers: [39, 41, 45],
  boots: [70, 48, 36], iris: [149, 106, 54], metal: [164, 139, 77]
};
function rgb(name, shade = 0) { return palette[name].map(v => Math.max(0, Math.min(255, v + shade))); }
function pixel(x, y, color) {
  const i = (y * W + x) * 4;
  pixels[i] = color[0]; pixels[i + 1] = color[1]; pixels[i + 2] = color[2]; pixels[i + 3] = 255;
}
function face(x, y, w, h, color, detail) {
  for (let row = 0; row < h; row++) for (let col = 0; col < w; col++) {
    const shade = (col === 0 ? -6 : col === w - 1 ? -9 : 0) + (row === 0 ? 4 : 0);
    const custom = detail?.(col, row);
    if (custom !== null) pixel(x + col, y + row, custom ?? rgb(color, shade));
  }
}
function box(u, v, w, h, d, color, detail = {}) {
  const areas = {
    top: [u + d, v, w, d], bottom: [u + d + w, v, w, d],
    right: [u, v + d, d, h], front: [u + d, v + d, w, h],
    left: [u + d + w, v + d, d, h], back: [u + 2 * d + w, v + d, w, h]
  };
  for (const [name, area] of Object.entries(areas)) face(...area, color, detail[name] ?? detail.side);
}
// Uneven swept fringe and connected diagonal highlights describe separate locks.
// The colors are calculated here, never sampled from another skin.
const fringe = [6, 4, 3, 5, 3, 2, 4, 6];
const outerFringe = [4, 3, 2, 4, 2, 1, 3, 4];
function hairTone(x, y, turn = 0) {
  const band = (x + Math.floor(y / 2) + turn) % 6;
  const strand = [-20, -10, 3, 22, 13, -5][band];
  return rgb('hair', strand + (y === 0 ? 4 : y >= 5 ? -5 : 0));
}
// Bare face and explicitly positioned recolorable irises.
box(0, 0, 8, 8, 8, 'hair', {
  top: (x, y) => hairTone(x, y, 2),
  back: (x, y) => hairTone(x, y, 3),
  right: (x, y) => x >= 4 && x <= 5 && y >= 4 && y <= 5 ? rgb('skin', -10) : hairTone(x, y, 1),
  left: (x, y) => x >= 2 && x <= 3 && y >= 4 && y <= 5 ? rgb('skin', -10) : hairTone(x, y, 1),
  bottom: () => rgb('skin', -18),
  front: (x, y) => {
    if (y < fringe[x] || x === 0 || x === 7) return hairTone(x, y);
    if (y === 4 && (x === 1 || x === 2 || x === 5 || x === 6)) return rgb('hair', -10); // two-pixel brows
    if (y === 5 && (x === 1 || x === 6)) return [226, 220, 209];
    if (y === 5 && (x === 2 || x === 5)) return rgb('iris', -20);
    if (y === 6 && (x === 1 || x === 2 || x === 5 || x === 6)) return rgb('skin', -10);
    if (y === 6 && x === 3) return rgb('skin', -8);
    if (y === 7 && (x === 3 || x === 4)) return rgb('skin', -12);
    return rgb('skin', x === 1 || x === 6 ? -5 : 2);
  }
});
function torsoFace(front) {
  return (x, y) => {
    if (y >= 8 && y <= 9) return x === 4 && front ? rgb('metal') : rgb('belt', y === 9 ? -8 : 5);
    if (front && y <= 4 && (x === 3 - Math.floor(y / 2) || x === 4 - Math.floor(y / 2))) return rgb('collar', -y * 3);
    if (front && y <= 1 && x >= 3 && x <= 5) return rgb('skin', -12);
    if (front && x === 6 && y >= 4 && y <= 6) return rgb('belt', -8); // small travel pouch
    if (!front && x === 4 && y >= 2 && y <= 6) return rgb('cloth', -8);
    if (y >= 10 && (x === 3 || x === 4)) return rgb('trousers', -7);
    const folds = [-13, 3, 14, -7, 6, 12, -3, -15];
    return rgb('cloth', folds[x] + (y === 3 || y === 7 ? -7 : y === 1 || y === 10 ? 5 : 0));
  };
}
box(16, 16, 8, 12, 4, 'cloth', { front: torsoFace(true), back: torsoFace(false), side: (x, y) => y === 8 || y === 9 ? rgb('belt', -6) : rgb('cloth', -8) });
// Three-pixel arms use the slim/Alex UV layout. Hands have distinct planes,
// wrist shadows, thumb edges and knuckle highlights; the underside is skin too.
for (const [u, v] of [[40, 16], [32, 48]]) {
  const armFace = (surface) => (x, y) => {
    if (y >= 10) {
      const wrist = y === 10 ? -11 : -3;
      const plane = surface === 'front' ? 4 : surface === 'back' ? -5 : -9;
      const knuckle = x === 1 ? (y === 10 ? 13 : 6) : x === 0 ? -13 : -4;
      return rgb('skin', wrist + plane + knuckle);
    }
    if (y >= 7) return rgb('collar', y % 2 ? -12 : 3);
    return rgb('cloth', [-13, 12, -3, 4][x] + (y === 2 || y === 5 ? -9 : y === 0 ? 8 : 0));
  };
  box(u, v, 3, 12, 4, 'cloth', {
    front: armFace('front'), back: armFace('back'),
    right: armFace('right'), left: armFace('left'),
    bottom: (x, y) => rgb('skin', x === 0 || x === 2 || y === 3 ? -19 : -2)
  });
}
for (const [u, v] of [[0, 16], [16, 48]]) {
  box(u, v, 4, 12, 4, 'trousers', { side: (x, y) => {
    if (y === 11) return rgb('boots', -17);
    if (y >= 8) return rgb('boots', x === 1 ? 5 : -3);
    if (y === 7) return rgb('collar', -16);
    return rgb('trousers', [-13, 12, 2, -8][x] + (y === 3 || y === 6 ? -8 : 2));
  }});
}
// Minecraft's standard outer skin layers: raised lapels, cuffs, hems, belt and boots.
// Transparent cells expose the base instead of turning the whole body into a solid shell.
box(32, 0, 8, 8, 8, 'hair', {
  top: (x, y) => (x + Math.floor(y / 2)) % 4 === 0 ? null : hairTone(x, y, 2),
  bottom: () => null,
  front: (x, y) => y < outerFringe[x] ? hairTone(x, y) : null,
  right: (x, y) => y < [3, 4, 5, 4, 2, 2, 4, 5][x] ? hairTone(x, y, 1) : null,
  left: (x, y) => y < [5, 4, 2, 2, 4, 5, 3, 4][x] ? hairTone(x, y, 1) : null,
  back: (x, y) => y < [4, 5, 4, 3, 4, 5, 4, 3][x] ? hairTone(x, y, 3) : null
});
const coatSide = (x, y) => y === 8 || y === 9 ? rgb('belt', y === 8 ? 12 : -13)
  : y === 11 ? rgb('cloth', -13) : null;
box(16, 32, 8, 12, 4, 'cloth', {
  top: (x, y) => x === 0 || x === 7 ? rgb('cloth', 11) : null,
  bottom: () => null,
  front: (x, y) => {
    if (y <= 4 && (x === 3 - Math.floor(y / 2) || x === 4 - Math.floor(y / 2))) return rgb('collar', x % 2 ? 12 : -18);
    if (y >= 8 && y <= 9) return x === 4 ? rgb('metal', y === 8 ? 16 : -12) : rgb('belt', y === 8 ? 12 : -13);
    if (x === 6 && y >= 4 && y <= 6) return rgb('belt', y === 4 ? 17 : -10);
    if (y === 11 && x !== 3 && x !== 4) return rgb('cloth', -12);
    if (y === 0 && (x < 2 || x > 5)) return rgb('cloth', 10);
    return null;
  },
  back: (x, y) => coatSide(x, y) ?? (y === 0 || x === 1 && y > 1 && y < 7 ? rgb('cloth', 5) : null),
  right: coatSide, left: coatSide
});
for (const [u, v] of [[40, 32], [48, 48]]) {
  box(u, v, 3, 12, 4, 'cloth', {
    top: () => rgb('cloth', 10), bottom: () => null,
    side: (x, y) => y <= 2 ? rgb('cloth', x === 1 ? 13 : -8)
      : y === 6 ? rgb('cloth', -13)
      : y >= 7 && y <= 9 ? rgb('collar', y % 2 ? 13 : -22) : null
  });
}
for (const [u, v] of [[0, 32], [0, 48]]) {
  box(u, v, 4, 12, 4, 'boots', {
    top: () => null, bottom: () => rgb('boots', -19),
    side: (x, y) => y === 7 ? rgb('collar', -10)
      : y >= 8 ? rgb('boots', y === 8 ? 14 : y === 11 ? -20 : x === 1 ? 10 : -10) : null
  });
}

// Keep the supplied head (including its outer layer) and exposed hand pixels exact.
const reference = require('./lib/png.cjs').decode(path.join(__dirname, '../art/skins/reference-skin.png'));
if (reference.w !== 64 || reference.h !== 64) throw new Error('Expected a 64x64 reference skin');
function copyReference(x, y, w, h) {
  for (let row = y; row < y + h; row++) {
    const start = (row * W + x) * 4;
    reference.pixels.copy(pixels, start, start, start + w * 4);
  }
}
copyReference(0, 0, 64, 16);
copyReference(40, 30, 14, 2);
copyReference(32, 62, 14, 2);

function crc32(data) {
  let c = 0xffffffff;
  for (const byte of data) { c ^= byte; for (let i = 0; i < 8; i++) c = (c >>> 1) ^ ((c & 1) ? 0xedb88320 : 0); }
  return (c ^ 0xffffffff) >>> 0;
}
function chunk(name, data) {
  const type = Buffer.from(name), len = Buffer.alloc(4), crc = Buffer.alloc(4);
  len.writeUInt32BE(data.length); crc.writeUInt32BE(crc32(Buffer.concat([type, data])));
  return Buffer.concat([len, type, data, crc]);
}
const header = Buffer.alloc(13); header.writeUInt32BE(W, 0); header.writeUInt32BE(H, 4); header[8] = 8; header[9] = 6;
const rows = Buffer.alloc(H * (1 + W * 4));
for (let y = 0; y < H; y++) pixels.copy(rows, y * (1 + W * 4) + 1, y * W * 4, (y + 1) * W * 4);
const output = process.argv[2] ?? path.join(__dirname, '../src/main/resources/assets/maw_alife_addon/textures/entity/wandering_swordsman.png');
fs.mkdirSync(path.dirname(output), { recursive: true });
fs.writeFileSync(output, Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', header), chunk('IDAT', zlib.deflateSync(rows)), chunk('IEND', Buffer.alloc(0))]));
console.log('Generated original slim skin:', output);
