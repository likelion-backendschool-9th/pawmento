/** 검증 도구 전용. 좌표 값을 해석/반환하지 않으며 제품 업로드·위치 선정 로직에서는 사용하지 않는다. */
export function inspectGpsTags(bytes) {
  let format = 'unknown';
  const ascii = (data, at, length) => String.fromCharCode(...data.subarray(at, at+length));
  try {
    if (!(bytes instanceof Uint8Array) || bytes.length < 8 || bytes.length > 15*1024*1024) throw Error();
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), exif = [];
    if (bytes[0] === 255 && bytes[1] === 216) {
      format = 'JPEG'; let at = 2, ended = false;
      while (at < bytes.length) {
        if (bytes[at++] !== 255) throw Error();
        while (bytes[at] === 255) at++;
        const marker = bytes[at++]; if (marker === 218 || marker === 217) { ended = true; break; }
        if (marker === 1 || (marker >= 208 && marker <= 215)) continue;
        const size = view.getUint16(at); if (size < 2 || at+size > bytes.length) throw Error();
        if (marker === 225 && ascii(bytes, at+2, 6) === 'Exif\0\0') exif.push(bytes.subarray(at+8,at+size));
        at += size;
      }
      if (!ended) throw Error();
    } else if (ascii(bytes,0,8) === '\x89PNG\r\n\x1a\n') {
      format = 'PNG'; let at = 8, ended = false;
      while (at+12 <= bytes.length) {
        const size = view.getUint32(at), type = ascii(bytes,at+4,4);
        if (at+12+size > bytes.length) throw Error();
        if (type === 'eXIf') exif.push(bytes.subarray(at+8,at+8+size));
        at += 12+size; if (type === 'IEND') { if (size !== 0) throw Error(); ended = true; break; }
      }
      if (!ended || at !== bytes.length) throw Error();
    } else if (ascii(bytes,0,4) === 'RIFF' && ascii(bytes,8,4) === 'WEBP') {
      format = 'WebP'; let at = 12;
      if (view.getUint32(4,true)+8 !== bytes.length) throw Error();
      while (at+8 <= bytes.length) {
        const size = view.getUint32(at+4,true); if (at+8+size > bytes.length) throw Error();
        if (ascii(bytes,at,4) === 'EXIF') exif.push(bytes.subarray(at+8,at+8+size));
        at += 8+size+(size%2);
      }
      if (at !== bytes.length) throw Error();
    } else throw Error();
    if (exif.length > 1) throw Error();
    if (!exif.length) return { format, gps: 'absent' };
    let tiff = exif[0]; if (ascii(tiff,0,6) === 'Exif\0\0') tiff = tiff.subarray(6);
    const v = new DataView(tiff.buffer,tiff.byteOffset,tiff.byteLength);
    const little = ascii(tiff,0,2) === 'II'; if (!little && ascii(tiff,0,2) !== 'MM') throw Error();
    const u16 = at => v.getUint16(at,little), u32 = at => v.getUint32(at,little);
    if (u16(2) !== 42) throw Error();
    function table(at) {
      const count = u16(at); if (count > 256 || at+2+count*12+4 > tiff.length) throw Error();
      return { entries: Array.from({length:count},(_,index)=>at+2+index*12), next:u32(at+2+count*12) };
    }
    let at = u32(4), gpsAt = null; const seen = new Set();
    while (at) {
      if (seen.has(at) || seen.size >= 16) throw Error(); seen.add(at);
      const current = table(at);
      for (const entry of current.entries) if (u16(entry) === 0x8825) {
        if (gpsAt !== null || u16(entry+2) !== 4 || u32(entry+4) !== 1) throw Error(); gpsAt = u32(entry+8);
      }
      at = current.next;
    }
    if (gpsAt === null) return { format, gps: 'absent' };
    if (!gpsAt || seen.has(gpsAt)) throw Error();
    const gps = table(gpsAt), tags = new Set(); if (gps.next !== 0) throw Error();
    for (const entry of gps.entries) {
      const tag = u16(entry); if (![1,2,3,4].includes(tag)) continue;
      if (tags.has(tag)) throw Error(); tags.add(tag);
      if (tag === 1 || tag === 3) {
        if (u16(entry+2) !== 2 || u32(entry+4) !== 2 || !(tag === 1 ? ['N','S'] : ['E','W']).includes(ascii(tiff,entry+8,1))) throw Error();
      } else if (u16(entry+2) !== 5 || u32(entry+4) !== 3 || (u32(entry+8) < 8 || u32(entry+8)+24 > tiff.length)) throw Error();
    }
    if (tags.size !== 4) throw Error();
    return { format, gps: 'present' };
  } catch { return { format, gps: 'unreadable' }; }
}
