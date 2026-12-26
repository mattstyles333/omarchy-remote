.pragma library

// Zero-dependency ISO/IEC 18004 QR Code encoder.
// Supports Byte mode, Versions 1-10, Error Correction Level M.

var ALIGNMENT_POSITIONS = [
  [],
  [],
  [6, 18],
  [6, 22],
  [6, 26],
  [6, 30],
  [6, 34],
  [6, 22, 38],
  [6, 24, 42],
  [6, 26, 46],
  [6, 28, 50]
]

// [ecPerBlock, g1Blocks, g1Data, g2Blocks, g2Data] for ECC Level M
var ECC_M_TABLE = [
  null,
  [10, 1, 16, 0, 0],   // V1:  16 data bytes
  [16, 1, 28, 0, 0],   // V2:  28 data bytes
  [26, 1, 44, 0, 0],   // V3:  44 data bytes
  [18, 2, 32, 0, 0],   // V4:  64 data bytes
  [24, 2, 43, 0, 0],   // V5:  86 data bytes
  [16, 4, 27, 0, 0],   // V6: 108 data bytes
  [18, 4, 31, 0, 0],   // V7: 124 data bytes
  [22, 2, 38, 2, 39],  // V8: 154 data bytes
  [22, 3, 36, 2, 37],  // V9: 182 data bytes
  [26, 4, 43, 1, 44]   // V10: 216 data bytes
]

// Precomputed GF(256) log/exp tables with primitive polynomial 0x11d.
var GF_EXP = new Array(512)
var GF_LOG = new Array(256)
;(function initGf() {
  var x = 1
  for (var i = 0; i < 255; i++) {
    GF_EXP[i] = x
    GF_LOG[x] = i
    x = x << 1
    if (x & 0x100) x ^= 0x11d
  }
  for (var j = 255; j < 512; j++) {
    GF_EXP[j] = GF_EXP[j - 255]
  }
})()

function gfMul(a, b) {
  if (a === 0 || b === 0) return 0
  return GF_EXP[GF_LOG[a] + GF_LOG[b]]
}

function rsGeneratorPoly(degree) {
  var poly = [1]
  for (var i = 0; i < degree; i++) {
    var next = new Array(poly.length + 1)
    for (var k = 0; k < next.length; k++) next[k] = 0
    var factor = GF_EXP[i]
    for (var j = 0; j < poly.length; j++) {
      next[j] ^= poly[j]
      next[j + 1] ^= gfMul(poly[j], factor)
    }
    poly = next
  }
  return poly
}

function rsComputeEcc(data, eccLen) {
  var gen = rsGeneratorPoly(eccLen)
  var rem = new Array(eccLen)
  for (var i = 0; i < eccLen; i++) rem[i] = 0
  for (var d = 0; d < data.length; d++) {
    var factor = data[d] ^ rem[0]
    for (var j = 0; j < eccLen - 1; j++) rem[j] = rem[j + 1]
    rem[eccLen - 1] = 0
    for (var k = 0; k < eccLen; k++) {
      rem[k] ^= gfMul(gen[k + 1], factor)
    }
  }
  return rem
}

function utf8Bytes(str) {
  var bytes = []
  for (var i = 0; i < str.length; i++) {
    var c = str.charCodeAt(i)
    if (c < 0x80) {
      bytes.push(c)
    } else if (c < 0x800) {
      bytes.push(0xc0 | (c >> 6))
      bytes.push(0x80 | (c & 0x3f))
    } else if (c >= 0xd800 && c <= 0xdbff && i + 1 < str.length) {
      var low = str.charCodeAt(++i)
      var cp = 0x10000 + (((c & 0x3ff) << 10) | (low & 0x3ff))
      bytes.push(0xf0 | (cp >> 18))
      bytes.push(0x80 | ((cp >> 12) & 0x3f))
      bytes.push(0x80 | ((cp >> 6) & 0x3f))
      bytes.push(0x80 | (cp & 0x3f))
    } else {
      bytes.push(0xe0 | (c >> 12))
      bytes.push(0x80 | ((c >> 6) & 0x3f))
      bytes.push(0x80 | (c & 0x3f))
    }
  }
  return bytes
}

function pickVersion(byteLen) {
  for (var v = 1; v <= 10; v++) {
    var info = ECC_M_TABLE[v]
    var capacityBytes = info[1] * info[2] + info[3] * info[4]
    var countBits = v <= 9 ? 8 : 16
    var totalBits = 4 + countBits + byteLen * 8
    if (totalBits <= capacityBytes * 8) return v
  }
  throw new Error("QR payload too long for versions 1-10 (M): " + byteLen + " bytes")
}

function pushBits(bits, val, len) {
  for (var i = len - 1; i >= 0; i--) {
    bits.push((val >> i) & 1)
  }
}

function buildCodewords(bytes, version) {
  var info = ECC_M_TABLE[version]
  var eccPerBlock = info[0]
  var g1Blocks = info[1]
  var g1Data = info[2]
  var g2Blocks = info[3]
  var g2Data = info[4]
  var totalData = g1Blocks * g1Data + g2Blocks * g2Data

  var bits = []
  pushBits(bits, 0x4, 4) // Byte mode indicator
  pushBits(bits, bytes.length, version <= 9 ? 8 : 16)
  for (var i = 0; i < bytes.length; i++) {
    pushBits(bits, bytes[i], 8)
  }

  // Terminator (up to 4 zero bits)
  var maxBits = totalData * 8
  var termLen = Math.min(4, maxBits - bits.length)
  pushBits(bits, 0, termLen)

  // Pad to byte boundary
  while (bits.length % 8 !== 0) bits.push(0)

  var dataBytes = []
  for (var b = 0; b < bits.length; b += 8) {
    var val = 0
    for (var k = 0; k < 8; k++) val = (val << 1) | bits[b + k]
    dataBytes.push(val)
  }

  // Pad codewords alternating 0xEC, 0x11
  var pad = [0xec, 0x11]
  var padIdx = 0
  while (dataBytes.length < totalData) {
    dataBytes.push(pad[padIdx & 1])
    padIdx++
  }

  // Split into blocks and compute Reed-Solomon ECC per block
  var dataBlocks = []
  var eccBlocks = []
  var offset = 0
  for (var b1 = 0; b1 < g1Blocks; b1++) {
    var blk1 = dataBytes.slice(offset, offset + g1Data)
    offset += g1Data
    dataBlocks.push(blk1)
    eccBlocks.push(rsComputeEcc(blk1, eccPerBlock))
  }
  for (var b2 = 0; b2 < g2Blocks; b2++) {
    var blk2 = dataBytes.slice(offset, offset + g2Data)
    offset += g2Data
    dataBlocks.push(blk2)
    eccBlocks.push(rsComputeEcc(blk2, eccPerBlock))
  }

  // Interleave data codewords, then ECC codewords
  var result = []
  var maxDataLen = Math.max(g1Data, g2Data)
  for (var c = 0; c < maxDataLen; c++) {
    for (var bi = 0; bi < dataBlocks.length; bi++) {
      if (c < dataBlocks[bi].length) result.push(dataBlocks[bi][c])
    }
  }
  for (var ec = 0; ec < eccPerBlock; ec++) {
    for (var ei = 0; ei < eccBlocks.length; ei++) {
      result.push(eccBlocks[ei][ec])
    }
  }
  return result
}

function makeGrid(size, fill) {
  var grid = new Array(size)
  for (var r = 0; r < size; r++) {
    var row = new Array(size)
    for (var c = 0; c < size; c++) row[c] = fill
    grid[r] = row
  }
  return grid
}

function setFunc(modules, isFunc, r, c, dark) {
  modules[r][c] = !!dark
  isFunc[r][c] = true
}

function drawFinder(modules, isFunc, top, left) {
  var size = modules.length
  for (var dr = -1; dr <= 7; dr++) {
    for (var dc = -1; dc <= 7; dc++) {
      var r = top + dr
      var c = left + dc
      if (r < 0 || r >= size || c < 0 || c >= size) continue
      var inBox = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6
      var dark = inBox && (
        dr === 0 || dr === 6 || dc === 0 || dc === 6 ||
        (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4)
      )
      setFunc(modules, isFunc, r, c, dark)
    }
  }
}

function drawAlignment(modules, isFunc, centerR, centerC) {
  for (var dr = -2; dr <= 2; dr++) {
    for (var dc = -2; dc <= 2; dc++) {
      var dark = Math.max(Math.abs(dr), Math.abs(dc)) !== 1
      setFunc(modules, isFunc, centerR + dr, centerC + dc, dark)
    }
  }
}

function bchFormatBits(mask) {
  // ECC Level M = 00 (binary)
  var data = (0 << 3) | mask
  var rem = data
  for (var i = 0; i < 10; i++) {
    rem = (rem << 1) ^ (((rem >> 9) & 1) * 0x537)
  }
  return ((data << 10) | rem) ^ 0x5412
}

function bchVersionBits(version) {
  var rem = version
  for (var i = 0; i < 12; i++) {
    rem = (rem << 1) ^ (((rem >> 11) & 1) * 0x1f25)
  }
  return (version << 12) | rem
}

function drawFormatBits(modules, isFunc, mask) {
  var size = modules.length
  var bits = bchFormatBits(mask)
  var i
  // Copy 1: around top-left finder (bit 0 at (0,8) .. bit 14 at (8,0))
  for (i = 0; i <= 5; i++) setFunc(modules, isFunc, i, 8, ((bits >> i) & 1) === 1)
  setFunc(modules, isFunc, 7, 8, ((bits >> 6) & 1) === 1)
  setFunc(modules, isFunc, 8, 8, ((bits >> 7) & 1) === 1)
  setFunc(modules, isFunc, 8, 7, ((bits >> 8) & 1) === 1)
  for (i = 9; i < 15; i++) setFunc(modules, isFunc, 8, 14 - i, ((bits >> i) & 1) === 1)

  // Copy 2: top-right horizontal (bits 0..7) + bottom-left vertical (bits 8..14)
  for (i = 0; i < 8; i++) setFunc(modules, isFunc, 8, size - 1 - i, ((bits >> i) & 1) === 1)
  for (i = 8; i < 15; i++) setFunc(modules, isFunc, size - 15 + i, 8, ((bits >> i) & 1) === 1)
  setFunc(modules, isFunc, size - 8, 8, true) // Always dark module
}

function drawVersionBits(modules, isFunc, version) {
  if (version < 7) return
  var size = modules.length
  var bits = bchVersionBits(version)
  for (var i = 0; i < 18; i++) {
    var dark = ((bits >> i) & 1) === 1
    var a = size - 11 + (i % 3)
    var b = Math.floor(i / 3)
    setFunc(modules, isFunc, a, b, dark)
    setFunc(modules, isFunc, b, a, dark)
  }
}

function maskBit(mask, r, c) {
  switch (mask) {
    case 0: return (r + c) % 2 === 0
    case 1: return r % 2 === 0
    case 2: return c % 3 === 0
    case 3: return (r + c) % 3 === 0
    case 4: return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0
    case 5: return ((r * c) % 2) + ((r * c) % 3) === 0
    case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0
    case 7: return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0
    default: return false
  }
}

function placeData(modules, isFunc, codewords) {
  var size = modules.length
  var bitIdx = 0
  var totalBits = codewords.length * 8
  for (var right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5 // Skip vertical timing pattern
    for (var vert = 0; vert < size; vert++) {
      var upward = ((right + 1) & 2) === 0
      var r = upward ? size - 1 - vert : vert
      for (var j = 0; j < 2; j++) {
        var c = right - j
        if (isFunc[r][c]) continue
        var dark = false
        if (bitIdx < totalBits) {
          dark = ((codewords[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) === 1
          bitIdx++
        }
        modules[r][c] = dark
      }
    }
  }
}

function penaltyScore(modules) {
  var size = modules.length
  var score = 0
  var r, c, run, prev, color

  // N1: 5+ same color in a row/col
  for (r = 0; r < size; r++) {
    prev = modules[r][0]
    run = 1
    for (c = 1; c < size; c++) {
      color = modules[r][c]
      if (color === prev) {
        run++
      } else {
        if (run >= 5) score += 3 + (run - 5)
        prev = color
        run = 1
      }
    }
    if (run >= 5) score += 3 + (run - 5)
  }
  for (c = 0; c < size; c++) {
    prev = modules[0][c]
    run = 1
    for (r = 1; r < size; r++) {
      color = modules[r][c]
      if (color === prev) {
        run++
      } else {
        if (run >= 5) score += 3 + (run - 5)
        prev = color
        run = 1
      }
    }
    if (run >= 5) score += 3 + (run - 5)
  }

  // N2: 2x2 blocks of same color
  for (r = 0; r < size - 1; r++) {
    for (c = 0; c < size - 1; c++) {
      var v = modules[r][c]
      if (v === modules[r][c + 1] && v === modules[r + 1][c] && v === modules[r + 1][c + 1]) {
        score += 3
      }
    }
  }

  // N4: dark module ratio balance
  var darkCount = 0
  for (r = 0; r < size; r++) {
    for (c = 0; c < size; c++) {
      if (modules[r][c]) darkCount++
    }
  }
  var total = size * size
  var pct = Math.abs(Math.floor((darkCount * 100) / total) - 50)
  score += Math.floor(pct / 5) * 10

  return score
}

function cloneGrid(grid) {
  var size = grid.length
  var copy = new Array(size)
  for (var r = 0; r < size; r++) copy[r] = grid[r].slice()
  return copy
}

function encode(text) {
  var str = text === null || text === undefined ? "" : String(text)
  var bytes = utf8Bytes(str)
  var version = pickVersion(bytes.length)
  var size = version * 4 + 17
  var codewords = buildCodewords(bytes, version)

  var modules = makeGrid(size, false)
  var isFunc = makeGrid(size, false)

  // Timing patterns
  for (var i = 0; i < size; i++) {
    var dark = (i % 2) === 0
    setFunc(modules, isFunc, 6, i, dark)
    setFunc(modules, isFunc, i, 6, dark)
  }

  // Finder patterns (with separators)
  drawFinder(modules, isFunc, 0, 0)
  drawFinder(modules, isFunc, 0, size - 7)
  drawFinder(modules, isFunc, size - 7, 0)

  // Alignment patterns
  var pos = ALIGNMENT_POSITIONS[version]
  for (var ai = 0; ai < pos.length; ai++) {
    for (var aj = 0; aj < pos.length; aj++) {
      if ((ai === 0 && aj === 0) ||
          (ai === 0 && aj === pos.length - 1) ||
          (ai === pos.length - 1 && aj === 0)) continue
      drawAlignment(modules, isFunc, pos[ai], pos[aj])
    }
  }

  // Reserve format & version areas before placing data
  drawFormatBits(modules, isFunc, 0)
  drawVersionBits(modules, isFunc, version)

  placeData(modules, isFunc, codewords)

  // Pick best mask 0..7
  var bestMask = 0
  var bestScore = Infinity
  var bestModules = null
  for (var m = 0; m < 8; m++) {
    var candidate = cloneGrid(modules)
    for (var r = 0; r < size; r++) {
      for (var c = 0; c < size; c++) {
        if (!isFunc[r][c] && maskBit(m, r, c)) {
          candidate[r][c] = !candidate[r][c]
        }
      }
    }
    drawFormatBits(candidate, isFunc, m)
    var s = penaltyScore(candidate)
    if (s < bestScore) {
      bestScore = s
      bestMask = m
      bestModules = candidate
    }
  }

  return {
    version: version,
    size: size,
    mask: bestMask,
    modules: bestModules
  }
}

function toSvg(text, quiet) {
  var q = (quiet === undefined || quiet === null) ? 4 : Math.max(0, Math.floor(Number(quiet)))
  var qr = encode(text)
  var size = qr.size
  var total = size + q * 2
  var parts = []
  for (var r = 0; r < size; r++) {
    var row = qr.modules[r]
    var c = 0
    while (c < size) {
      if (!row[c]) {
        c++
        continue
      }
      var start = c
      while (c < size && row[c]) c++
      var run = c - start
      parts.push("M" + (start + q) + " " + (r + q) + "h" + run + "v1h-" + run + "z")
    }
  }
  return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + total + ' ' + total + '" shape-rendering="crispEdges">'
    + '<rect width="' + total + '" height="' + total + '" fill="#ffffff"/>'
    + '<path fill="#000000" d="' + parts.join("") + '"/>'
    + '</svg>'
}

function toDataUri(text, quiet) {
  return "data:image/svg+xml;utf8," + encodeURIComponent(toSvg(text, quiet))
}

var BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

function base64Encode(bytes) {
  var out = ""
  var len = bytes.length
  for (var i = 0; i < len; i += 3) {
    var b0 = bytes[i] & 0xff
    var has1 = i + 1 < len
    var has2 = i + 2 < len
    var b1 = has1 ? (bytes[i + 1] & 0xff) : 0
    var b2 = has2 ? (bytes[i + 2] & 0xff) : 0
    var n = (b0 << 16) | (b1 << 8) | b2
    out += BASE64_CHARS.charAt((n >> 18) & 0x3f)
    out += BASE64_CHARS.charAt((n >> 12) & 0x3f)
    out += has1 ? BASE64_CHARS.charAt((n >> 6) & 0x3f) : "="
    out += has2 ? BASE64_CHARS.charAt(n & 0x3f) : "="
  }
  return out
}

function writeU32LE(arr, offset, val) {
  arr[offset] = val & 0xff
  arr[offset + 1] = (val >> 8) & 0xff
  arr[offset + 2] = (val >> 16) & 0xff
  arr[offset + 3] = (val >> 24) & 0xff
}

function writeU16LE(arr, offset, val) {
  arr[offset] = val & 0xff
  arr[offset + 1] = (val >> 8) & 0xff
}

function toBmpDataUri(text, quiet, scale) {
  var q = (quiet === undefined || quiet === null) ? 4 : Math.max(0, Math.floor(Number(quiet)))
  var s = (scale === undefined || scale === null) ? 4 : Math.max(1, Math.floor(Number(scale)))
  var qr = encode(text)
  var size = qr.size
  var totalModules = size + q * 2
  var width = totalModules * s
  var height = width
  var rowStride = Math.floor((width + 31) / 32) * 4
  var pixelDataSize = rowStride * height
  var headerSize = 14 + 40 + 8 // BITMAPFILEHEADER + BITMAPINFOHEADER + 2-color palette
  var fileSize = headerSize + pixelDataSize

  var bytes = new Array(fileSize)
  for (var z = 0; z < fileSize; z++) bytes[z] = 0

  // BITMAPFILEHEADER (14 bytes)
  bytes[0] = 0x42 // 'B'
  bytes[1] = 0x4d // 'M'
  writeU32LE(bytes, 2, fileSize)
  writeU32LE(bytes, 10, headerSize)

  // BITMAPINFOHEADER (40 bytes)
  writeU32LE(bytes, 14, 40)       // biSize
  writeU32LE(bytes, 18, width)    // biWidth
  writeU32LE(bytes, 22, height)   // biHeight (positive = bottom-up)
  writeU16LE(bytes, 26, 1)        // biPlanes
  writeU16LE(bytes, 28, 1)        // biBitCount (1-bit monochrome)
  writeU32LE(bytes, 30, 0)        // biCompression (BI_RGB)
  writeU32LE(bytes, 34, pixelDataSize) // biSizeImage
  writeU32LE(bytes, 38, 2835)     // biXPelsPerMeter (~72 DPI)
  writeU32LE(bytes, 42, 2835)     // biYPelsPerMeter (~72 DPI)
  writeU32LE(bytes, 46, 2)        // biClrUsed
  writeU32LE(bytes, 50, 2)        // biClrImportant

  // Color table (8 bytes): index 0 = white, index 1 = black
  bytes[54] = 0xff; bytes[55] = 0xff; bytes[56] = 0xff; bytes[57] = 0x00
  bytes[58] = 0x00; bytes[59] = 0x00; bytes[60] = 0x00; bytes[61] = 0x00

  // Bottom-up 1-bit pixel rows (MSB first)
  for (var mr = 0; mr < size; mr++) {
    var row = qr.modules[mr]
    for (var mc = 0; mc < size; mc++) {
      if (!row[mc]) continue
      var xStart = (mc + q) * s
      var yTop = (mr + q) * s
      for (var dy = 0; dy < s; dy++) {
        var yBmp = height - 1 - (yTop + dy)
        var rowOff = headerSize + yBmp * rowStride
        for (var dx = 0; dx < s; dx++) {
          var x = xStart + dx
          bytes[rowOff + (x >> 3)] |= (0x80 >> (x & 7))
        }
      }
    }
  }

  return "data:image/bmp;base64," + base64Encode(bytes)
}
