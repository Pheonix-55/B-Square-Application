// Zero-dependency ISO/IEC 18004 QR Code SVG Generator (ECC Level M, Byte Mode, Versions 1-15)
// Renders crisp vector SVG QR codes completely offline for A4 PDF printing and desktop UI.

const ECC_M_TABLE = {
  1:  [1, 16, 10, 0, 0],
  2:  [1, 28, 16, 0, 0],
  3:  [1, 44, 26, 0, 0],
  4:  [2, 32, 18, 0, 0],
  5:  [2, 43, 24, 0, 0],
  6:  [4, 27, 16, 0, 0],
  7:  [4, 31, 18, 0, 0],
  8:  [2, 38, 22, 2, 39],
  9:  [3, 36, 22, 2, 37],
  10: [4, 43, 26, 1, 44],
  11: [1, 50, 30, 4, 51],
  12: [6, 36, 22, 2, 37],
  13: [8, 37, 22, 1, 38],
  14: [4, 40, 24, 5, 41],
  15: [5, 41, 24, 5, 42],
};

const ALIGNMENT_POS = {
  1: [],
  2: [6, 18],
  3: [6, 22],
  4: [6, 26],
  5: [6, 30],
  6: [6, 34],
  7: [6, 22, 38],
  8: [6, 24, 42],
  9: [6, 26, 46],
  10: [6, 28, 50],
  11: [6, 30, 54],
  12: [6, 32, 58],
  13: [6, 34, 62],
  14: [6, 26, 46, 66],
  15: [6, 26, 48, 70],
};

const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);
(() => {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) {
    GF_EXP[i] = GF_EXP[i - 255];
  }
})();

function gfMul(a, b) {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a] + GF_LOG[b]];
}

function rsGeneratorPoly(degree) {
  let poly = [1];
  for (let i = 0; i < degree; i++) {
    const next = new Array(poly.length + 1).fill(0);
    const factor = GF_EXP[i];
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j];
      next[j + 1] ^= gfMul(poly[j], factor);
    }
    poly = next;
  }
  return poly;
}

function rsComputeEcc(data, ecCount) {
  const gen = rsGeneratorPoly(ecCount);
  const res = new Uint8Array(ecCount);
  for (let i = 0; i < data.length; i++) {
    const factor = data[i] ^ res[0];
    for (let j = 0; j < ecCount - 1; j++) {
      res[j] = res[j + 1];
    }
    res[ecCount - 1] = 0;
    if (factor !== 0) {
      for (let j = 0; j < ecCount; j++) {
        res[j] ^= gfMul(gen[j + 1], factor);
      }
    }
  }
  return res;
}

function bchFormatInfo(mask) {
  // ECC Level M = 00 (0), bits: (0 << 3) | mask = mask
  const data = mask & 7;
  let rem = data << 10;
  for (let i = 4; i >= 0; i--) {
    if ((rem >> (i + 10)) & 1) {
      rem ^= 0x537 << i;
    }
  }
  return ((data << 10) | rem) ^ 0x5412;
}

function bchVersionInfo(version) {
  let rem = version << 12;
  for (let i = 5; i >= 0; i--) {
    if ((rem >> (i + 12)) & 1) {
      rem ^= 0x1f25 << i;
    }
  }
  return (version << 12) | rem;
}

function selectVersion(byteLen) {
  for (let v = 1; v <= 15; v++) {
    const [b1, d1, , b2, d2] = ECC_M_TABLE[v];
    const totalDataBytes = b1 * d1 + b2 * d2;
    const countBits = v <= 9 ? 8 : 16;
    const overheadBits = 4 + countBits;
    const capacityBytes = Math.floor((totalDataBytes * 8 - overheadBits) / 8);
    if (byteLen <= capacityBytes) return v;
  }
  return null;
}

function encodeDataCodewords(bytes, version) {
  const [b1, d1, ec, b2, d2] = ECC_M_TABLE[version];
  const totalDataBytes = b1 * d1 + b2 * d2;
  const countBits = version <= 9 ? 8 : 16;

  const bits = [];
  const pushBits = (val, len) => {
    for (let i = len - 1; i >= 0; i--) {
      bits.push((val >> i) & 1);
    }
  };

  pushBits(0b0100, 4); // Byte mode
  pushBits(bytes.length, countBits);
  for (const b of bytes) pushBits(b, 8);

  const maxBits = totalDataBytes * 8;
  const termLen = Math.min(4, maxBits - bits.length);
  pushBits(0, termLen);
  while (bits.length % 8 !== 0) bits.push(0);

  const padBytes = [0xec, 0x11];
  let padIdx = 0;
  while (bits.length < maxBits) {
    pushBits(padBytes[padIdx % 2], 8);
    padIdx++;
  }

  const codewords = new Uint8Array(totalDataBytes);
  for (let i = 0; i < totalDataBytes; i++) {
    let val = 0;
    for (let b = 0; b < 8; b++) {
      val = (val << 1) | bits[i * 8 + b];
    }
    codewords[i] = val;
  }

  const dataBlocks = [];
  const eccBlocks = [];
  let offset = 0;
  for (let i = 0; i < b1; i++) {
    const blk = codewords.slice(offset, offset + d1);
    offset += d1;
    dataBlocks.push(blk);
    eccBlocks.push(rsComputeEcc(blk, ec));
  }
  for (let i = 0; i < b2; i++) {
    const blk = codewords.slice(offset, offset + d2);
    offset += d2;
    dataBlocks.push(blk);
    eccBlocks.push(rsComputeEcc(blk, ec));
  }

  const interleaved = [];
  const maxDataLen = Math.max(d1, d2);
  for (let i = 0; i < maxDataLen; i++) {
    for (const blk of dataBlocks) {
      if (i < blk.length) interleaved.push(blk[i]);
    }
  }
  for (let i = 0; i < ec; i++) {
    for (const blk of eccBlocks) {
      interleaved.push(blk[i]);
    }
  }
  return interleaved;
}

function createFunctionGrid(version) {
  const size = version * 4 + 17;
  const modules = Array.from({ length: size }, () => new Uint8Array(size));
  const isFunc = Array.from({ length: size }, () => new Uint8Array(size));

  const setFunc = (r, c, dark) => {
    if (r >= 0 && r < size && c >= 0 && c < size) {
      modules[r][c] = dark ? 1 : 0;
      isFunc[r][c] = 1;
    }
  };

  const drawFinder = (top, left) => {
    for (let r = -1; r <= 7; r++) {
      for (let c = -1; c <= 7; c++) {
        const rr = top + r;
        const cc = left + c;
        if (rr < 0 || rr >= size || cc < 0 || cc >= size) continue;
        const inSep = r === -1 || r === 7 || c === -1 || c === 7;
        const onOuter = r === 0 || r === 6 || c === 0 || c === 6;
        const onInner = r >= 2 && r <= 4 && c >= 2 && c <= 4;
        setFunc(rr, cc, !inSep && (onOuter || onInner));
      }
    }
  };

  drawFinder(0, 0);
  drawFinder(0, size - 7);
  drawFinder(size - 7, 0);

  // Alignment patterns
  const centers = ALIGNMENT_POS[version] || [];
  for (const rCenter of centers) {
    for (const cCenter of centers) {
      if (isFunc[rCenter][cCenter]) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          const dist = Math.max(Math.abs(dr), Math.abs(dc));
          setFunc(rCenter + dr, cCenter + dc, dist === 0 || dist === 2);
        }
      }
    }
  }

  // Timing patterns
  for (let i = 8; i < size - 8; i++) {
    const dark = i % 2 === 0;
    if (!isFunc[6][i]) setFunc(6, i, dark);
    if (!isFunc[i][6]) setFunc(i, 6, dark);
  }

  // Dark module & reserve format info areas
  setFunc(size - 8, 8, true);
  for (let i = 0; i < 9; i++) {
    if (i !== 6) {
      if (!isFunc[8][i]) setFunc(8, i, false);
      if (!isFunc[i][8]) setFunc(i, 8, false);
    }
  }
  for (let i = 0; i < 8; i++) {
    if (!isFunc[8][size - 1 - i]) setFunc(8, size - 1 - i, false);
    if (i < 7 && !isFunc[size - 1 - i][8]) setFunc(size - 1 - i, 8, false);
  }

  // Reserve and place version info for version >= 7
  if (version >= 7) {
    const vBits = bchVersionInfo(version);
    for (let i = 0; i < 18; i++) {
      const dark = Boolean((vBits >> i) & 1);
      const a = size - 11 + (i % 3);
      const b = Math.floor(i / 3);
      setFunc(a, b, dark);
      setFunc(b, a, dark);
    }
  }

  return { size, modules, isFunc };
}

function drawFormatBits(modules, size, mask) {
  const fmt = bchFormatInfo(mask);
  // Copy 1 (around top-left finder): b0 at (0,8) .. b14 at (8,0)
  for (let i = 0; i < 6; i++) modules[i][8] = (fmt >> i) & 1;
  modules[7][8] = (fmt >> 6) & 1;
  modules[8][8] = (fmt >> 7) & 1;
  modules[8][7] = (fmt >> 8) & 1;
  for (let i = 9; i < 15; i++) modules[8][14 - i] = (fmt >> i) & 1;

  // Copy 2 (top-right horizontal & bottom-left vertical): b0 at (8,size-1) .. b14 at (size-1,8)
  for (let i = 0; i < 8; i++) modules[8][size - 1 - i] = (fmt >> i) & 1;
  for (let i = 8; i < 15; i++) modules[size - 15 + i][8] = (fmt >> i) & 1;
}

function applyMaskAndPlaceData(base, codewords, mask) {
  const { size, isFunc } = base;
  const grid = base.modules.map((row) => new Uint8Array(row));

  const maskBit = (r, c) => {
    switch (mask) {
      case 0: return (r + c) % 2 === 0;
      case 1: return r % 2 === 0;
      case 2: return c % 3 === 0;
      case 3: return (r + c) % 3 === 0;
      case 4: return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
      case 5: return ((r * c) % 2) + ((r * c) % 3) === 0;
      case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
      case 7: return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
      default: return false;
    }
  };

  let bitIndex = 0;
  const totalBits = codewords.length * 8;
  let up = true;

  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let vert = 0; vert < size; vert++) {
      const r = up ? size - 1 - vert : vert;
      for (let j = 0; j < 2; j++) {
        const c = right - j;
        if (!isFunc[r][c]) {
          let dark = false;
          if (bitIndex < totalBits) {
            const cw = codewords[bitIndex >> 3];
            dark = Boolean((cw >> (7 - (bitIndex & 7))) & 1);
            bitIndex++;
          }
          if (maskBit(r, c)) dark = !dark;
          grid[r][c] = dark ? 1 : 0;
        }
      }
    }
    up = !up;
  }

  drawFormatBits(grid, size, mask);
  return grid;
}

function scorePenalty(grid) {
  const n = grid.length;
  let penalty = 0;

  // Rule 1: adjacent modules in row/col of same color
  for (let r = 0; r < n; r++) {
    let runColor = grid[r][0];
    let runLen = 1;
    for (let c = 1; c < n; c++) {
      if (grid[r][c] === runColor) {
        runLen++;
      } else {
        if (runLen >= 5) penalty += 3 + (runLen - 5);
        runColor = grid[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) penalty += 3 + (runLen - 5);
  }
  for (let c = 0; c < n; c++) {
    let runColor = grid[0][c];
    let runLen = 1;
    for (let r = 1; r < n; r++) {
      if (grid[r][c] === runColor) {
        runLen++;
      } else {
        if (runLen >= 5) penalty += 3 + (runLen - 5);
        runColor = grid[r][c];
        runLen = 1;
      }
    }
    if (runLen >= 5) penalty += 3 + (runLen - 5);
  }

  // Rule 2: 2x2 blocks
  for (let r = 0; r < n - 1; r++) {
    for (let c = 0; c < n - 1; c++) {
      const v = grid[r][c];
      if (v === grid[r][c + 1] && v === grid[r + 1][c] && v === grid[r + 1][c + 1]) {
        penalty += 3;
      }
    }
  }

  // Rule 3: finder-like patterns 10111010000 or 00001011101
  const matchesPattern = (arr, start, dir) => {
    const p1 = [1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0];
    const p2 = [0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1];
    let ok1 = true;
    let ok2 = true;
    for (let k = 0; k < 11; k++) {
      const val = dir === 0 ? arr[start + k] : arr[start + k][dir - 1];
      if (val !== p1[k]) ok1 = false;
      if (val !== p2[k]) ok2 = false;
    }
    return ok1 || ok2;
  };
  for (let r = 0; r < n; r++) {
    for (let c = 0; c <= n - 11; c++) {
      if (matchesPattern(grid[r], c, 0)) penalty += 40;
    }
  }
  for (let c = 0; c < n; c++) {
    for (let r = 0; r <= n - 11; r++) {
      if (matchesPattern(grid, r, c + 1)) penalty += 40;
    }
  }

  // Rule 4: dark ratio deviation
  let darkCount = 0;
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      darkCount += grid[r][c];
    }
  }
  const pct = (darkCount * 100) / (n * n);
  penalty += Math.floor(Math.abs(pct - 50) / 5) * 10;

  return penalty;
}

export function encodeQrMatrix(text) {
  const bytes = new TextEncoder().encode(String(text || ''));
  const version = selectVersion(bytes.length);
  if (!version) return null;

  const codewords = encodeDataCodewords(bytes, version);
  const base = createFunctionGrid(version);

  let bestGrid = null;
  let bestScore = Infinity;
  for (let mask = 0; mask < 8; mask++) {
    const candidate = applyMaskAndPlaceData(base, codewords, mask);
    const sc = scorePenalty(candidate);
    if (sc < bestScore) {
      bestScore = sc;
      bestGrid = candidate;
    }
  }
  return bestGrid;
}

/**
 * Creates a crisp inline SVG node representing the QR code (zero innerHTML, vector-sharp in PDF).
 */
export function createQrSvgElement(payload, { sizePx = 112, fg = '#0E2439', bg = '#FFFFFF', quietZone = 2 } = {}) {
  const matrix = encodeQrMatrix(payload);
  if (!matrix) return null;

  const n = matrix.length;
  const viewSize = n + quietZone * 2;
  const ns = 'http://www.w3.org/2000/svg';

  const svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', `0 0 ${viewSize} ${viewSize}`);
  svg.setAttribute('width', String(sizePx));
  svg.setAttribute('height', String(sizePx));
  svg.setAttribute('shape-rendering', 'crispEdges');
  svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', 'Dynamic UPI Payment QR Code');

  const bgRect = document.createElementNS(ns, 'rect');
  bgRect.setAttribute('x', '0');
  bgRect.setAttribute('y', '0');
  bgRect.setAttribute('width', String(viewSize));
  bgRect.setAttribute('height', String(viewSize));
  bgRect.setAttribute('fill', bg);
  svg.appendChild(bgRect);

  const pathParts = [];
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (matrix[r][c]) {
        pathParts.push(`M${c + quietZone},${r + quietZone}h1v1h-1z`);
      }
    }
  }
  const path = document.createElementNS(ns, 'path');
  path.setAttribute('d', pathParts.join(''));
  path.setAttribute('fill', fg);
  svg.appendChild(path);

  return svg;
}
