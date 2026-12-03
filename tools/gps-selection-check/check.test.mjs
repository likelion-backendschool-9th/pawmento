import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { runInNewContext } from 'node:vm';
import { once } from 'node:events';
import { checkerFiles, serveChecker } from './server.mjs';
import { inspectGpsTags } from '../../frontend/public/gps-selection-check/gps-tags.mjs';

test('#444-S10 검증 파일 3형식의 GPS 태그 유무만 반환하고 불완전 메타데이터는 판정 불가로 남긴다', async () => {
  const files = await checkerFiles();
  for (const [extension,format] of [['jpg','JPEG'],['png','PNG'],['webp','WebP']]) for (const gps of ['present','absent']) {
    const bytes = files.get(`/fixtures/gps-${gps}.${extension}`).body;
    assert.deepEqual(inspectGpsTags(bytes), { format, gps }, `${format}/${gps}`);
    assert.equal(inspectGpsTags(bytes.subarray(0,10)).gps, 'unreadable', `${format} 잘린 헤더`);
  }
  assert.deepEqual(inspectGpsTags(new TextEncoder().encode('<svg><text>GPS</text></svg>')), {format:'unknown',gps:'unreadable'});
  const original = files.get('/fixtures/gps-present.jpg').body;
  const broken = Uint8Array.from(original); broken.fill(255, 30,34);
  assert.equal(inspectGpsTags(broken).gps, 'unreadable');
});

test('#444-S10 [외부] 검증 서버는 정해진 정적 파일만 제공하고 파일 업로드 요청을 받지 않는다', async context => {
  const files = await checkerFiles(), server = serveChecker(files);
  server.listen(0, '127.0.0.1'); await once(server,'listening');
  context.after(() => new Promise(resolve => server.close(resolve)));
  const base = `http://127.0.0.1:${server.address().port}/gps-selection-check`;
  const page = await fetch(base+'/'); assert.equal(page.status,200);
  assert.match(page.headers.get('content-security-policy'), /connect-src 'none'/);
  for (const method of ['POST','PUT','PATCH','DELETE']) assert.equal((await fetch(base+'/upload',{method,body:'not a photo'})).status,405);
  for (const path of ['/../../../AGENTS.md','/server.mjs','/WriteFixtures.java','/api/v1/media/uploads']) assert.equal((await fetch(base+path)).status,404);
  const worker = await fetch(base+'/sw.js'); assert.equal(worker.status,200); assert.doesNotMatch(await worker.text(), /__VERSION__/);
  const manifest = await (await fetch(base+'/manifest.webmanifest')).json(); assert.equal(manifest.scope,'./');
  const icon = await fetch(base+'/icon-192.png'); assert.equal(icon.headers.get('content-type'),'image/png');
});


test('#444-S10 [외부] 커밋된 SW는 캐시 버전이 같아도 최신 HTML·JS를 반환하고 연결 실패 때만 저장본을 쓴다', async () => {
  const handlers = new Map(), saved = new Map();
  const base = 'https://checker.example/gps-selection-check/';
  for (const name of ['index.html','client.mjs']) saved.set(base+name, new Response('이전 파일'));
  let online = true, failStorage = false, status = 200;
  const cache = {
    match: async path => saved.get(new URL(path,base).href)?.clone(),
    put: async (path,response) => { saved.set(new URL(path,base).href,response.clone()); },
  };
  const worker = await readFile(new URL('../../frontend/public/gps-selection-check/sw.js',import.meta.url),'utf8');
  runInNewContext(worker, {
    URL,
    self:{ location:new URL(base+'sw.js'), addEventListener:(type,handler)=>handlers.set(type,handler) },
    caches:{ open:async()=>{ if(failStorage)throw Error('캐시 사용 불가'); return cache; } },
    fetch:async (_request,options)=>{ assert.equal(options.cache,'no-cache'); if(!online)throw Error('오프라인'); return new Response('최신 파일',{status}); },
  });
  async function visit(name) {
    let result;
    handlers.get('fetch')({request:new Request(base+name),respondWith:promise=>{result=promise;}});
    assert.ok(result); return result;
  }
  for (const name of ['index.html','client.mjs','../fonts/PretendardVariable.woff2']) assert.equal(await (await visit(name)).text(),'최신 파일',name);
  online=false; assert.equal(await (await visit('index.html')).text(),'최신 파일');
  online=true; status=404; assert.equal((await visit('index.html')).status,404,'서버가 제거한 경로를 이전 캐시로 가리지 않는다');
  status=200; failStorage=true; assert.equal(await (await visit('index.html')).text(),'최신 파일','캐시 저장 실패가 최신 응답을 가리지 않는다');
});
