import { createServer as httpServer } from 'node:http';
import { createServer as httpsServer } from 'node:https';
import { readFile, mkdtemp, rm, mkdir, writeFile } from 'node:fs/promises';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { tmpdir } from 'node:os';
import { join, delimiter, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
const run = promisify(execFile);
const here = fileURLToPath(new URL('.', import.meta.url));
const root = resolve(here, '../..');
const assets = join(root, 'frontend/public/gps-selection-check');

export async function checkerFiles() {
  const temporary = await mkdtemp(join(tmpdir(), 'pawmento-gps-check-'));
  const files = new Map();
  try {
    await run('javac', ['-encoding', 'UTF-8', '-d', temporary,
      join(root, 'backend/src/test/java/com/pawmento/media/support/ExifFixtures.java'), join(here, 'WriteFixtures.java')]);
    await run('java', ['-Djava.awt.headless=true', '-cp', `${temporary}${delimiter}${join(root, 'backend/src/test/resources')}`, 'WriteFixtures', temporary]);
    for (const extension of ['jpg', 'png', 'webp']) for (const status of ['present', 'absent']) {
      const name = `gps-${status}.${extension}`;
      files.set(`/fixtures/${name}`, { type: `image/${extension === 'jpg' ? 'jpeg' : extension}`, body: await readFile(join(temporary, name)) });
    }
    for (const size of [192, 512]) files.set(`/icon-${size}.png`, { type: 'image/png', body: await readFile(join(temporary, `icon-${size}.png`)) });
  } finally { await rm(temporary, { recursive: true, force: true }); }
  for (const [name, type] of [['index.html','text/html'], ['style.css','text/css'], ['client.mjs','text/javascript'], ['gps-tags.mjs','text/javascript'], ['manifest.webmanifest','application/manifest+json']]) {
    files.set(`/${name}`, { type, body: await readFile(join(assets, name)) });
  }
  files.set('/fonts/PretendardVariable.woff2', { type:'font/woff2', body:await readFile(join(root, 'frontend/public/fonts/PretendardVariable.woff2')) });
  files.set('/', files.get('/index.html'));
  const version = createHash('sha256'); for (const file of files.values()) version.update(file.body);
  const workerSource = await readFile(join(here, 'sw.js'), 'utf8'); version.update(workerSource);
  files.set('/sw.js', { type: 'text/javascript', body: Buffer.from(workerSource.replace('__VERSION__', version.digest('hex').slice(0, 16))) });
  return files;
}
export function serveChecker(files, tls) {
  const server = (tls ? httpsServer.bind(null, tls) : httpServer)((request, response) => {
    const headers = {
      'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer',
      'Content-Security-Policy': "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' blob:; connect-src 'none'; worker-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
    };
    if (!['GET','HEAD'].includes(request.method)) {
      response.writeHead(405, { ...headers, Allow: 'GET, HEAD' }); response.end(); request.resume(); return;
    }
    let path; try { path = new URL(request.url, 'http://localhost').pathname; } catch { response.writeHead(400, headers); response.end(); return; }
    if (path === '/' || path === '/gps-selection-check') { response.writeHead(302, { ...headers, Location:'/gps-selection-check/' }); response.end(); return; }
    const sharedFont = path === '/fonts/PretendardVariable.woff2';
    if (!sharedFont && !path.startsWith('/gps-selection-check/')) { response.writeHead(404, headers); response.end(); return; }
    if (!sharedFont) path = path.slice('/gps-selection-check'.length);
    const file = files.get(path);
    if (!file) { response.writeHead(404, headers); response.end(); return; }
    if (path === '/sw.js') headers['Content-Security-Policy'] = "default-src 'none'; connect-src 'self'; script-src 'self'";
    response.writeHead(200, { ...headers, 'Content-Type': `${file.type}${file.type.startsWith('text/') || file.type === 'application/manifest+json' ? '; charset=utf-8' : ''}`, 'Content-Length': file.body.length });
    response.end(request.method === 'HEAD' ? undefined : file.body);
  });
  return server;
}
export async function writeStaticChecker() {
  const files = await checkerFiles();
  for (const [path,file] of files) {
    if (!/^\/(fixtures\/gps-(present|absent)\.(jpg|png|webp)|icon-(192|512)\.png|sw\.js)$/.test(path)) continue;
    const target = join(assets, path.slice(1));
    await mkdir(dirname(target), { recursive:true });
    await writeFile(target, file.body);
  }
}
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const options = Object.fromEntries(process.argv.slice(2).map(argument => { const index = argument.indexOf('='); return [argument.slice(2,index), argument.slice(index+1)]; }));
  if (process.argv.includes('--help')) {
    process.stdout.write('node tools/gps-selection-check/server.mjs [--host=127.0.0.1] [--port=3494] [--cert=/trusted/cert.pem --key=/private/key.pem]\nnode tools/gps-selection-check/server.mjs --write-static\nNode.js와 JDK가 필요합니다. 휴대폰 설치형 PWA 검증은 기기가 신뢰하는 HTTPS로 접속하세요. 선택 파일은 업로드되지 않습니다.\n');
  } else if (process.argv.length === 3 && process.argv[2] === '--write-static') {
    await writeStaticChecker(); process.stdout.write('정적 검증 파일 준비: frontend/public/gps-selection-check/index.html\n');
  } else {
    try {
      if (process.argv.slice(2).some(argument => !/^--(host|port|cert|key)=.+$/.test(argument))) throw Error('인자는 --host=값, --port=값, --cert=경로, --key=경로 형식으로 지정하세요.');
      if (!!options.cert !== !!options.key) throw Error('HTTPS는 --cert와 --key를 함께 지정하세요.');
      const port = Number(options.port ?? 3494); if (!Number.isInteger(port) || port < 1 || port > 65535) throw Error('포트를 확인하세요.');
      const tls = options.cert ? { cert: await readFile(options.cert), key: await readFile(options.key) } : undefined;
      const server = serveChecker(await checkerFiles(), tls);
      server.on('error', error => { process.stderr.write(`검증 서버 실행 실패: ${error.code ?? error.name}\n`); process.exitCode = 1; });
      server.listen(port, options.host ?? '127.0.0.1', () => process.stdout.write(`GPS 선택 검증: ${tls ? 'https' : 'http'}://${options.host === '0.0.0.0' ? 'localhost' : options.host ?? '127.0.0.1'}:${port}/gps-selection-check/\n`));
    } catch (error) { process.stderr.write(`준비 실패: ${error.message}\n`); process.exitCode = 1; }
  }
}
