/** 확장자가 아니라 컨테이너 시그니처로 MIME 별칭을 확인한다. 코덱 검증은 서버 책임이다. */
export async function prepareVoice(file: File) {
  const b = new Uint8Array(await file.slice(0, 16).arrayBuffer());
  const text = (offset: number, count: number) => String.fromCharCode(...b.subarray(offset, offset + count));
  const detected = text(4, 4) === "ftyp" ? "audio/mp4" : text(0, 4) === "OggS" ? "audio/ogg" : text(0, 3) === "ID3" || (b[0] === 0xff && (b[1] & 0xe0) === 0xe0) ? "audio/mpeg" : b[0] === 0x1a && b[1] === 0x45 && b[2] === 0xdf && b[3] === 0xa3 ? "audio/webm" : null;
  const original = file.type.split(";")[0].toLowerCase();
  const declared = original === "audio/x-m4a" ? "audio/mp4" : original === "audio/mp3" ? "audio/mpeg" : original;
  if (!detected || (declared && detected !== declared)) throw Error("지원하는 음성 파일을 선택해 주세요.");
  return detected === original ? file : new File([file], file.name, { type: detected });
}
