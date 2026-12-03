import { inspectGpsTags } from './gps-tags.mjs';
const byId = id => document.getElementById(id);
const form = byId('metadata'), input = byId('photos'), feedback = byId('feedback');
const rows = []; let generation = 0, busy = false, installPrompt;
const installed = () => matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;
const mode = () => installed() ? 'standalone-diagnostic-pwa' : 'browser';
const routeLabel = { 'photo-library':'사진 보관함', files:'파일 선택', 'pc-picker':'PC 파일 선택' };
const gpsLabel = { present:'EXIF GPS 태그 있음', absent:'EXIF GPS 태그 없음', unreadable:'태그 판정 불가' };
function environment() {
  byId('environment').textContent = `${installed() ? '설치형 검증 PWA' : '일반 브라우저'} · ${isSecureContext ? '보안 컨텍스트' : '보안 컨텍스트 아님'}`;
  byId('pwa-status').textContent = !isSecureContext ? '휴대폰 PWA 설치 검증은 기기가 신뢰하는 HTTPS로 다시 열어 주세요.' : '설치 후 홈 화면 아이콘으로 열고 접속 방식이 설치형인지 확인해 주세요.';
}
environment(); matchMedia('(display-mode: standalone)').addEventListener('change', environment);
if ('serviceWorker' in navigator && isSecureContext) {
  navigator.serviceWorker.register('./sw.js').then(() => navigator.serviceWorker.ready).then(() => {
    byId('pwa-status').textContent = '검증 PWA 준비 완료. 사진 선택 결과는 저장하지 않고, 도구와 비교 파일만 오프라인에서 열 수 있어요.';
  }).catch(() => { byId('pwa-status').textContent = '설치형 준비를 확인하지 못했어요. 브라우저 검증과 구분해 주세요.'; });
}
window.addEventListener('beforeinstallprompt', event => { event.preventDefault(); installPrompt = event; byId('install').hidden = false; });
byId('install').addEventListener('click', async () => {
  if (!installPrompt) return;
  try { await installPrompt.prompt(); await installPrompt.userChoice; } catch { feedback.textContent = '브라우저의 앱 설치 메뉴를 확인해 주세요.'; }
  installPrompt = null; byId('install').hidden = true;
});
for (const [extension,format] of [['jpg','JPEG'],['png','PNG'],['webp','WebP']]) {
  const card = document.createElement('div'); card.className = 'fixture';
  const title = document.createElement('strong'); title.textContent = format; card.append(title);
  const links = document.createElement('div'); links.className = 'fixture-links';
  for (const [status,label] of [['present','GPS 포함'],['absent','GPS 없음']]) {
    const column = document.createElement('div'), caption = document.createElement('span'); caption.textContent = label; column.append(caption);
    for (const download of [false,true]) {
      const link = document.createElement('a'); link.href = `./fixtures/gps-${status}.${extension}`; link.textContent = download ? '받기' : '열기'; link.setAttribute('aria-label', `${format} ${label} ${link.textContent}`);
      if (download) link.download = `gps-${status}.${extension}`; else { link.target = '_blank'; link.rel = 'noopener noreferrer'; }
      column.append(link);
    }
    links.append(column);
  }
  card.append(links); byId('fixtures').append(card);
}
form.addEventListener('submit', event => event.preventDefault());
byId('choose').addEventListener('click', () => { if (!busy && form.reportValidity()) input.click(); });
function metadata() {
  const values = Object.fromEntries(new FormData(form));
  return { platform:values.platform, device:values.device.trim(), os:values.os.trim(), browser:values.browser.trim(), selectionRoute:values.route, originalFormat:values.originalFormat, expectedGps:values.expectedGps, displayMode:mode(), secureContext:isSecureContext, serviceWorkerControlled:!!navigator.serviceWorker?.controller };
}
function render() {
  byId('results').replaceChildren();
  for (const row of rows) {
    const card = document.createElement('article'); card.className = 'result'; card.dataset.gps = row.gps;
    const title = document.createElement('strong'); title.textContent = `${row.platform} · ${row.format} · ${gpsLabel[row.gps]}`; card.append(title);
    for (const text of [`${row.device} / ${row.os} / ${row.browser}`, `${row.displayMode === 'browser' ? '브라우저' : '설치형 검증 PWA'} · ${routeLabel[row.selectionRoute] ?? '선택 경로 미확인'}`, row.gps === 'unreadable' ? '지원 형식과 기준 사진을 확인해 주세요. GPS 없음으로 판정하지 않았어요.' : `기준 GPS와 ${row.matchesBaseline ? '일치' : '불일치'} · 원래 형식 ${row.originalFormat}`]) { const p = document.createElement('p'); p.textContent = text; card.append(p); }
    byId('results').append(card);
  }
  byId('report').value = rows.length ? JSON.stringify({ schemaVersion:1, scope:'selection-diagnostic-only', productUploadVerified:false, results:rows },null,2) : '';
  byId('export').disabled = !rows.length;
}
input.addEventListener('change', async () => {
  const files = Array.from(input.files ?? []); input.value = '';
  if (!files.length || busy) return;
  if (!form.reportValidity()) return;
  if (files.length > 5 || rows.length+files.length > 100) { feedback.textContent = '한 번에 5개, 화면에 100개까지 확인할 수 있어요. 결과를 내보낸 뒤 비워 주세요.'; return; }
  const token = generation, meta = metadata(); busy = true; byId('choose').disabled = true; feedback.textContent = '선택 직후 파일을 기기 안에서 확인하고 있어요…';
  try {
    for (const file of files) {
      const result = file.size > 0 && file.size <= 15*1024*1024 ? await file.arrayBuffer().then(bytes => inspectGpsTags(new Uint8Array(bytes))).catch(() => ({ format:'unknown',gps:'unreadable' })) : { format:'unknown',gps:'unreadable' };
      if (token !== generation) return;
      rows.push({ ...meta, ...result, bytes:file.size, matchesBaseline:result.gps === 'unreadable' ? null : result.gps === meta.expectedGps });
    }
    render(); feedback.textContent = '기기 안에서 확인했어요. 사진·파일명·좌표는 전송하거나 결과에 넣지 않았어요.';
  } catch { if (token === generation) feedback.textContent = '파일을 읽지 못했어요. GPS 유무는 판정하지 않았어요.'; }
  finally { busy = false; byId('choose').disabled = false; }
});
byId('reset').addEventListener('click', () => { generation++; rows.length = 0; render(); feedback.textContent = '화면의 결과를 비웠어요.'; });
byId('export').addEventListener('click', () => {
  if (!rows.length) return;
  const url = URL.createObjectURL(new Blob([byId('report').value], { type:'application/json' }));
  const link = document.createElement('a'); link.href = url; link.download = 'pawmento-gps-check.json'; link.click(); setTimeout(() => URL.revokeObjectURL(url),1000);
});
