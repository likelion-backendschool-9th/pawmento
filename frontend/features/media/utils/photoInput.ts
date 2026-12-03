export const FILE_BYTES = 15 * 1024 * 1024;
export const MAX_PIXELS = 40_000_000;
const invalid = () => Error("사진 파일의 구조를 확인하지 못했어요. 원본을 다시 선택하거나 JPEG·PNG로 내보낸 사진을 선택해 주세요.");
const multipleImages = () => Error("움직이는 사진이나 여러 이미지가 포함된 사진은 아직 지원하지 않아요. 일반 JPEG·PNG로 내보내서 선택해 주세요.");
const text = (b: Uint8Array, offset: number, size: number) => String.fromCharCode(...b.subarray(offset, offset + size));
const crcTable = Array.from({ length: 256 }, (_, i) => { let n = i; for (let j = 0; j < 8; j++) n = (n & 1) ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
function crc(b: Uint8Array, start: number, end: number) { let n = 0xffffffff; for (let i = start; i < end; i++) n = crcTable[(n ^ b[i]) & 255] ^ (n >>> 8); return (n ^ 0xffffffff) >>> 0; }
/** 원본에서 다중 프레임을 평탄화하지 않도록 변환 전 컨테이너·크기를 검사한다. */
export function inspectPhoto(bytes: ArrayBuffer) {
  const b = new Uint8Array(bytes), v = new DataView(bytes); let width = 0, height = 0, mime = "";
  if (b.length < 12 || b.length > FILE_BYTES) throw invalid();
  if (text(b, 0, 8) === "\x89PNG\r\n\x1a\n") {
    mime = "image/png"; let pos = 8, data = false, end = false;
    while (pos + 12 <= b.length) {
      const length = v.getUint32(pos), type = text(b, pos + 4, 4), next = pos + 12 + length;
      if (next > b.length || crc(b, pos + 4, next - 4) !== v.getUint32(next - 4)) throw invalid();
      if (["acTL", "fcTL", "fdAT"].includes(type)) throw multipleImages();
      if (pos === 8 && (type !== "IHDR" || length !== 13)) throw invalid();
      if (type === "IHDR") { if (width || length !== 13) throw invalid(); width = v.getUint32(pos + 8); height = v.getUint32(pos + 12); }
      if (type === "IDAT") data = true;
      if (type === "IEND") { if (length || next !== b.length) throw invalid(); end = true; }
      pos = next;
    }
    if (!end || !data || pos !== b.length) throw invalid();
  } else if (text(b, 0, 4) === "RIFF" && text(b, 8, 4) === "WEBP") {
    mime = "image/webp"; if (v.getUint32(4, true) + 8 !== b.length) throw invalid();
    let pos = 12, frames = 0;
    while (pos + 8 <= b.length) {
      const type = text(b, pos, 4), size = v.getUint32(pos + 4, true), d = pos + 8;
      if (d + size > b.length) throw invalid();
      if (["ANIM", "ANMF"].includes(type)) throw multipleImages();
      if (type === "VP8X") { if (size !== 10) throw invalid(); if (b[d] & 2) throw multipleImages(); width = 1 + b[d + 4] + (b[d + 5] << 8) + (b[d + 6] << 16); height = 1 + b[d + 7] + (b[d + 8] << 8) + (b[d + 9] << 16); }
      if (type === "VP8 ") { if (size < 10 || text(b, d + 3, 3) !== "\x9d\x01\x2a") throw invalid(); frames++; const w = v.getUint16(d + 6, true) & 0x3fff, h = v.getUint16(d + 8, true) & 0x3fff; if ((width && width !== w) || (height && height !== h)) throw invalid(); width = w; height = h; }
      if (type === "VP8L") { if (size < 5 || b[d] !== 0x2f) throw invalid(); frames++; const bits = v.getUint32(d + 1, true); const w = (bits & 0x3fff) + 1, h = ((bits >>> 14) & 0x3fff) + 1; if ((width && width !== w) || (height && height !== h)) throw invalid(); width = w; height = h; }
      pos = d + size + (size % 2);
    }
    if (pos !== b.length || frames !== 1) throw invalid();
  } else if (b[0] === 0xff && b[1] === 0xd8) {
    mime = "image/jpeg"; let pos = 2, scan = false, ended = false;
    while (pos < b.length) {
      if (scan && b[pos] !== 0xff) { pos++; continue; }
      if (b[pos++] !== 0xff) throw invalid();
      while (b[pos] === 0xff) pos++;
      const marker = b[pos++];
      if (scan && (marker === 0 || (marker >= 0xd0 && marker <= 0xd7))) continue;
      scan = false;
      if (marker === 0xd9) { ended = pos === b.length; break; }
      if (pos + 2 > b.length || marker === 0xd8 || marker === 0) throw invalid();
      const length = v.getUint16(pos); if (length < 2 || pos + length > b.length) throw invalid();
      if ([0xc0, 0xc1, 0xc2].includes(marker)) { if (width || length < 8) throw invalid(); height = v.getUint16(pos + 3); width = v.getUint16(pos + 5); }
      if (marker === 0xe2 && text(b, pos + 2, 4) === "MPF\0") throw multipleImages();
      if (marker === 0xda) scan = true;
      pos += length;
    }
    if (!ended) throw invalid();
  } else throw Error("JPEG·PNG·WebP 사진을 선택해 주세요. HEIC·GIF 등 다른 형식은 JPEG·PNG로 내보내서추가할 수 있어요.");
  if (!width || !height || width * height > MAX_PIXELS) throw Error("사진은 4천만 픽셀 이하로 선택해 주세요.");
  return { mime, width, height };
}
