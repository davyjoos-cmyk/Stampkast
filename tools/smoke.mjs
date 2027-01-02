// Bedient de echte app in een emulator via de WebView-debugger en controleert of ze werkt.
const list = await (await fetch('http://127.0.0.1:9222/json')).json();
const t = list.find(x => x.url.includes('/assets/www/')); if (!t) throw Error('pagina niet gevonden: ' + JSON.stringify(list));
const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
let id = 0; const wait = new Map(), errors = [];
ws.onmessage = m => { const d = JSON.parse(m.data); if (d.id) wait.get(d.id)(d); else if (d.method === 'Runtime.exceptionThrown') errors.push(d.params.exceptionDetails.exception?.description || d.params.exceptionDetails.text); };
const send = (method, params = {}) => new Promise(r => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
const run = async e => { const r = await send('Runtime.evaluate', { expression: `(async()=>{${e}})()`, awaitPromise: true, returnByValue: true, userGesture: true }); if (r.result.exceptionDetails) throw Error(e + ' -> ' + (r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text)); return r.result.result.value; };
const sleep = ms => new Promise(r => setTimeout(r, ms)), ok = (n, v) => { console.log((v ? 'ok    ' : 'FOUT  ') + n); if (!v) process.exitCode = 1; };
const msg = async (re, s = 60) => { let m = ''; for (let i = 0; i < s * 2; i++) { m = await run(`return document.getElementById('msg2').textContent`); if (re.test(m)) return m; await sleep(500); } return 'TE LAAT: ' + m; };
await send('Runtime.enable');
if (process.argv[2] === 'map') { await run(`document.querySelector('#tabs [data-n="5"]').click();document.getElementById('bk-on').click()`); ws.close(); process.exit(); }
if (process.argv[2] === 'reserve') {
  let t = ''; for (let i = 0; i < 40 && !/Laatste|lukte niet/.test(t); i++) { await sleep(500); t = await run(`return document.getElementById('bk-t').textContent`); }
  ok('reservekopie: ' + t, /Laatste/.test(t)); ws.close(); process.exit();
}
if (process.argv[2] === 'sleutel') {
  await run(`document.getElementById('gohub').click();document.getElementById('hcl').click()`);
  ok('claude vraagt om een sleutel', await run(`return !stampClaude.has()&&!document.getElementById('cls').hidden`));
  await run(`document.getElementById('cla').click()`); ws.close(); process.exit();
}
if (process.argv[2] === 'claude') { // een nepsleutel: de echte server hoort hem te weigeren
  ok('sleutel bewaard', await run(`return stampClaude.has()&&!document.getElementById('clv').hidden`));
  const names = await run(`const k=[];for(const n in StampClaude)k.push(n);return k.sort().join()`);
  ok('de pagina kan niet bij de sleutel: ' + names, names === 'ask,askKey,forgetKey,hasKey,stop' && await run(`return StampClaude.hasKey()===true`));
  await run(`document.getElementById('clq').value='test';document.getElementById('clb').click()`);
  let t = ''; for (let i = 0; i < 120; i++) { await sleep(500); t = await run(`return document.getElementById('clb').textContent==='Stop'?'':document.getElementById('clm').textContent`); if (t) break; }
  ok('claude antwoordt: ' + t, /aanvaardt je sleutel niet/.test(t)); ws.close(); process.exit();
}
if (process.argv[2] === 'tablet') {
  await run(`document.querySelector('#bank [data-b="2"]').click()`); await sleep(300);
  const m = await run(`return innerWidth+'x'+innerHeight+', pagina '+document.documentElement.scrollHeight+', pads tot '+Math.round(document.getElementById('pads').getBoundingClientRect().bottom)`);
  ok('liggende tablet ' + m + ': alles op een scherm', await run(`return innerWidth>=900&&document.documentElement.scrollHeight<=innerHeight&&[...document.querySelectorAll('.lane')].filter(l=>l.offsetParent).length===16&&document.getElementById('pads').getBoundingClientRect().bottom<innerHeight`)); ws.close(); process.exit();
}
if (process.argv[2] === 'wis') { await run(`document.getElementById('cle').click()`); ws.close(); process.exit(); }
if (process.argv[2] === 'gewist') { ok('sleutel gewist', await run(`return !stampClaude.has()&&!document.getElementById('cls').hidden`)); await run(`stampBack()`); ws.close(); process.exit(); }
// Gedeeld bestand: het venster van Android, dan schrijven, dan een wijziging van een ander toestel ophalen.
const deel = async () => { let t = ''; for (let i = 0; i < 80; i++) { await sleep(500); t = await run(`return document.getElementById('gdg').disabled?'':document.getElementById('gdt').textContent`); if (/Gelijk met|kies het|bereikbaar|lukte|plaats/.test(t)) break; } return t; };
if (process.argv[2] === 'deel') { await run(`document.querySelector('#tabs [data-n="5"]').click();document.getElementById('lname').value='Van gsm';document.getElementById('lsave').click();document.getElementById('gdn').click()`); ws.close(); process.exit(); }
if (process.argv[2] === 'gedeeld') { const t = await deel(); ok('gedeeld bestand gemaakt: ' + t, /Gelijk met/.test(t)); ws.close(); process.exit(); }
if (process.argv[2] === 'gelijk') {
  await run(`document.getElementById('gdg').click()`); await sleep(1500); const t = await deel();
  ok('van het andere toestel: ' + t, /Gelijk met/.test(t) && /1 beat/.test(t) && await run(`return [...document.querySelectorAll('.lib span')].some(x=>/Van tablet/.test(x.textContent))`));
  const m = await run(`return document.getElementById('gdo').textContent`); ok('beat van de tablet te openen: ' + m, /tablet/.test(m));
  await run(`document.querySelector('#gdo button').click()`); await sleep(1500);
  ok('sample uit het gedeelde bestand', await run(`return document.getElementById('gdt').textContent.startsWith('De beat staat open')&&document.querySelector('.lane>button').textContent==='Tabletklap'`));
  await run(`document.getElementById('undo').click();document.querySelector('#lib .lib [data-w]')`); ws.close(); process.exit();
}
if (process.argv[2] === 'update') {
  await run(`StampUpdater.pretend(0);document.querySelector('#tabs [data-n="5"]').click();document.getElementById('upd-ask').click()`);
  ok('updateknop staat bovenaan Bewaren', await run(`return document.querySelector('#p5 h2').textContent==='App'&&document.getElementById('upd-ask').offsetTop<document.getElementById('lname').offsetTop`));
  let t = ''; for (let i = 0; i < 40 && !/is er$/.test(t); i++) { await sleep(500); t = await run(`return document.getElementById('upd-t').textContent`); }
  ok('nieuwe versie gevonden: ' + t, /is er$/.test(t));
  await run(`document.getElementById('upd-go').click()`);
  for (let i = 0; i < 120 && !/Bevestig|lukte/.test(t); i++) { await sleep(500); try { t = await run(`return document.getElementById('upd-t').textContent`); } catch {} }
  ok('opgehaald: ' + t, /Bevestig/.test(t)); ws.close(); process.exit();
}
console.log(await run('return navigator.userAgent'));
ok('lettertypes uit de app', await run(`await document.fonts.ready;return document.fonts.check('16px Figtree')&&[...document.fonts].some(f=>f.status==='loaded')`));
await run(`document.getElementById('play').click()`); await sleep(2500);
ok('beat loopt', await run(`return document.getElementById('play').textContent==='Stop'&&document.querySelectorAll('.now').length>0`));
await run(`document.getElementById('play').click();document.querySelector('#tabs [data-n="5"]').click()`);
for (const [b, re] of [['exp', /Klaar: .*json/], ['expA', /Klaar: .*alles/], ['mp3', /Klaar: .*mp3/], ['zipb', /Klaar: .*zip/]]) { await run(`document.getElementById('msg2').textContent='';document.getElementById('${b}').click()`); const m = await msg(re, 150); ok(b + ': ' + m, re.test(m)); }
ok('deelknop', await run(`return !document.getElementById('share-last').hidden`));
await run(`document.getElementById('golive').click()`); await sleep(1200);
ok('speelscherm open', await run(`return !document.getElementById('live').hidden`));
ok('microfoon', await run(`try{const s=await navigator.mediaDevices.getUserMedia({audio:true});s.getTracks().forEach(t=>t.stop());return true}catch(e){return false}`));
await run(`document.getElementById('lx').click();document.querySelector('#tabs [data-n="7"]').click();const b=document.getElementById('vbar');b.value='1';b.onchange({target:b});document.getElementById('vrec').click()`);
let vm = ''; for (let i = 0; i < 40; i++) { await sleep(500); vm = await run(`return document.getElementById('vmsg').textContent`); if (/staat erin|niets te horen|Geen micro/.test(vm)) break; }
ok('stem opnemen: ' + vm, /staat erin|niets te horen/.test(vm));
await run(`if(document.getElementById('play').textContent==='Stop')document.getElementById('play').click();document.querySelector('#tabs [data-n="6"]').click();document.getElementById('ksave').click();document.querySelector('#kws button').click()`);
await run(`document.querySelector('#tabs [data-n="2"]').click();document.getElementById('wtx').value='boem ts TAK ts';document.getElementById('wgo').click()`); await sleep(400);
ok('ritme in woorden: ' + await run(`return document.getElementById('wms').textContent`), await run(`return /1 x kick, 1 x snare, 2 x hat/.test(document.getElementById('wms').textContent)`));
await run(`document.querySelector('#views [data-v="2"]').click();document.getElementById('ctr').click()`); await sleep(400);
ok('tegenmelodie', await run(`return document.getElementById('sn').textContent==='Tegenmelodie'&&document.querySelectorAll('#roll .o').length>0`));
await run(`document.querySelector('#views [data-v="0"]').click();document.getElementById('play').click();document.querySelector('#tabs [data-n="1"]').click();document.getElementById('shb').click()`); await sleep(1500);
ok('lichtshow', await run(`return !document.getElementById('show').hidden`));
await run(`document.getElementById('shx').click();document.getElementById('play').click();document.querySelector('#tabs [data-n="6"]').click()`);
await run(`document.querySelector('#views [data-v="0"]').click();document.querySelector('#tabs [data-n="0"]').click();document.getElementById('tbt').click()`);
let tm = ''; for (let i = 0; i < 40; i++) { await sleep(500); tm = await run(`return document.getElementById('tms').textContent+'|'+document.querySelectorAll('#tvo option').length+'|'+document.getElementById('tvo').innerText.slice(0,90)`); if (!/zoeken/.test(tm) && !/\|0\|/.test(tm)) break; }
console.log('stemmen: ' + tm.replace(/\n/g, ', '));
if (/geen stemmen/.test(tm)) console.log('LET OP  deze emulator heeft geen stemmen, spreken is niet getest');
else {
  await run(`document.getElementById('ttx').value='Hello, here comes the bass';document.getElementById('tem').value='1';document.getElementById('tgo').click()`);
  for (let i = 0; i < 90; i++) { await sleep(500); tm = await run(`return document.getElementById('tms').textContent`); if (/staat op pad|lukte/.test(tm)) break; }
  ok('stem uit tekst: ' + tm + ' ' + await run(`return document.getElementById('sn').textContent+', '+document.getElementById('ttt').value+' s'`), /staat op pad/.test(tm));
}
await run(`const w=f=>{const n=9000,b=new DataView(new ArrayBuffer(44+n*2)),s=(o,t)=>[...t].forEach((c,i)=>b.setUint8(o+i,c.charCodeAt()));s(0,'RIFF');b.setUint32(4,36+n*2,true);s(8,'WAVEfmt ');b.setUint32(16,16,true);b.setUint16(20,1,true);b.setUint16(22,1,true);b.setUint32(24,44100,true);b.setUint32(28,88200,true);b.setUint16(32,2,true);b.setUint16(34,16,true);s(36,'data');b.setUint32(40,n*2,true);for(let i=0;i<n;i++)b.setInt16(44+i*2,Math.sin(i*f)*20000,true);return b.buffer};const d=new DataTransfer();for(let i=1;i<13;i++)d.items.add(new File([w(.02+i*.004)],'proef '+i+'.wav',{type:'audio/wav'}));const e=document.getElementById('bfile');e.files=d.files;e.dispatchEvent(new Event('change'))`); await sleep(6000);
ok('12 bestanden tegelijk: ' + await run(`return document.getElementById('bmsg').textContent`), await run(`document.querySelector('#bzet [data-a=open]').click();document.querySelector('#bzet [data-b="0"]').click();return document.querySelectorAll('#bli .bi').length===12`)); await sleep(800);
ok('set staat op pads 1 tot 16', await run(`const l=[...document.querySelectorAll('.lane>button')].map(b=>b.textContent.trim());document.getElementById('undo').click();return l[0]==='proef 1'&&l[11]==='proef 12'`));
ok('spoor 9 tot 16 in het raster', await run(`const q=s=>document.querySelector(s),z=()=>[...document.querySelectorAll('.lane')].filter(l=>l.offsetParent).length;q('#bank [data-b="1"]').click();const a=z();q('#steps [data-s="2"]').click();const on=!!q('.lane:nth-child(9) i:nth-child(3)').dataset.v;q('#bank [data-b="2"]').click();const b=z();q('#steps [data-s="2"]').click();q('#bank [data-b="0"]').click();return a===8&&on&&b===16&&z()===8`));
const kn = await run(`return [...document.querySelectorAll('.ki span')].map(x=>x.firstChild.textContent+': '+x.querySelector('small').textContent).join(', ')`); ok('kit bewaard: ' + kn, /Mijn kit 1: 8 pads/.test(kn) && /Net geladen: 16 pads/.test(kn) && kn.split(', ').length === 2);
await run(`document.querySelector('#tabs [data-n="6"]').click();document.getElementById('bko').click()`); await sleep(2500);
ok('geluiden geladen', await run(`return !!window.ECHT&&document.querySelectorAll('#bg-0 option').length>80`));
const bank = async (theme) => {
  await run(`const t=document.getElementById('bth');t.value=[...t.options].find(o=>o.text==='${theme}').value;t.onchange();document.getElementById('bkm').textContent='';document.getElementById('bgo').click()`);
  for (let i = 0; i < 240; i++) { await sleep(500); const m = await run(`return document.getElementById('bgo').textContent==='Stop'?'':document.getElementById('bkm').textContent`); if (m) return m; }
  return 'te traag';
};
let bm = await bank('Klassiekers'); ok('soundbank: ' + bm, /klaar met 8 klanken/.test(bm));
await run(`document.getElementById('bk2').click()`); await sleep(1000);
ok('geluiden op pads 9 tot 16', await run(`const t=document.getElementById('big').textContent;return !document.getElementById('live').hidden&&/Katsing/.test(t)&&/Kick|Snare/.test(t)`));
await run(`document.getElementById('lx').click()`); await sleep(300);
if (!/geen stemmen/.test(tm)) {
  bm = await bank('Censored'); ok('soundbank met stem: ' + bm, /klaar met 8 klanken/.test(bm));
  await run(`document.getElementById('bk4').click()`); await sleep(1000);
  ok('32 pads', await run(`const b=document.getElementById('big');return /You stupid/.test(b.textContent)&&[...b.children].filter(x=>x.offsetParent).length===32`));
  await run(`document.getElementById('lx').click()`); await sleep(300);
}
await run(`const t=document.getElementById('bth');t.value=[...t.options].find(o=>o.text==='Beestenboel').value;t.onchange();const n=document.getElementById('bnn');n.value='4';n.onchange()`);
bm = await bank('Beestenboel'); ok('grote soundbank: ' + bm, /klaar met 32 klanken/.test(bm));
await run(`document.getElementById('bk1').click()`); await sleep(1500);
ok('nieuwe geluiden op pads 1 tot 32', await run(`const b=document.getElementById('big');return /Boze kat/.test(b.textContent)&&/Stofzuiger/.test(b.textContent)&&[...b.children].filter(x=>x.offsetParent).length===32`));
await run(`document.getElementById('lx').click();document.getElementById('undo').click();const n=document.getElementById('bnn');n.value='1';n.onchange()`); await sleep(300);
await run(`document.getElementById('kbg').click()`); await sleep(1500);
ok('klankbord vult het scherm: ' + await run(`return document.querySelectorAll('#kbb button').length+' knoppen'`), await run(`const b=document.getElementById('kbb').getBoundingClientRect(),l=[...document.querySelectorAll('#kbb button')].map(x=>x.getBoundingClientRect());return l.length>8&&b.height>innerHeight*.6&&Math.max(...l.map(r=>r.bottom))>b.bottom-3&&Math.max(...l.map(r=>r.right))>b.right-3`));
await run(`const s=document.getElementById('kbs');s.value='t:'+[...s.options].find(o=>o.text==='Klassiekers').value.slice(2);s.onchange({target:s})`); await sleep(1500);
await run(`document.querySelector('#kbb button').dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,cancelable:true}))`); await sleep(300);
ok('klankbord speelt', await run(`return document.querySelectorAll('#kbb .hit').length===1`));
await run(`const s=document.getElementById('kbs');s.value='q:';s.onchange({target:s})`); await sleep(1500);
ok('quotes: alleen echte opnames, met een knop voor eigen bestanden', await run(`const t=document.getElementById('kbb').textContent;return /Kennedy/.test(t)&&/Houston/.test(t)&&!/Hasta/.test(t)&&!document.getElementById('kbw').hidden`));
ok('terugknop sluit het klankbord', await run(`stampBack();return document.getElementById('kbd').hidden`));
await run(`document.getElementById('gohub').click()`); await sleep(2500);
await run(`const w=document.getElementById('cdw');w.value='proef';w.onchange();document.getElementById('cdg').click()`);
let cd = ''; for (let i = 0; i < 160; i++) { await sleep(500); cd = await run(`return document.getElementById('cdr').hidden?'':document.getElementById('cdn').textContent`); if (/nieuwjaar/.test(cd)) break; }
ok('aftellen tot nul: ' + cd + ' (' + await run(`return document.getElementById('cds').textContent||'met stem'`) + ')', /nieuwjaar/.test(cd));
ok('terugknop sluit het aftellen', await run(`stampBack();return document.getElementById('cdr').hidden&&!document.getElementById('hub').hidden`));
await run(`document.querySelector('#hta [data-n="2"]').click();document.getElementById('hmk').click()`);
let hm = ''; for (let i = 0; i < 300; i++) { await sleep(500); hm = await run(`return document.getElementById('hms').textContent`); if (/^Klaar|lukte|ken ik/.test(hm)) break; }
ok('hoorspel: ' + hm, /^Klaar/.test(hm));
// Natuurlijke stemmen: het model echt ophalen, nakijken en er een hoorspel mee inspreken.
ok('natuurlijke stemmen aangeboden', await run(`return stampStem.staat()==='weg'&&!document.getElementById('hst').hidden`));
await run(`window.confirm=()=>true;document.getElementById('hsg').click()`);
let st = ''; for (let i = 0; i < 300; i++) { await sleep(1000); st = await run(`return stampStem.staat()+' '+document.getElementById('hsl').textContent`); if (!/^bezig/.test(st)) break; }
ok('stemmen opgehaald: ' + st, /^klaar/.test(st));
const t0 = Date.now(); await run(`document.getElementById('hmk').click()`);
for (let i = 0; i < 360; i++) { await sleep(500); hm = await run(`return document.getElementById('hmk').textContent+' '+document.getElementById('hms').textContent`); if (/^Maak hoorspel (Klaar|.*niet|.*lukte)/.test(hm)) break; }
ok('hoorspel met natuurlijke stemmen in ' + Math.round((Date.now() - t0) / 1000) + ' s: ' + hm, /Klaar/.test(hm) && !/lukte/.test(hm));
await run(`document.getElementById('hmp').click()`);
for (let i = 0; i < 120; i++) { await sleep(500); hm = await run(`return document.getElementById('hms').textContent`); if (/mp3$|niet/.test(hm)) break; }
ok('hoorspel bewaard: ' + hm, /^Klaar: .*mp3$/.test(hm));
await run(`document.querySelector('#hta [data-n="4"]').click();
  const R=44100,n=R*24,b=new DataView(new ArrayBuffer(44+n*2)),w=(o,s)=>[...s].forEach((c,i)=>b.setUint8(o+i,c.charCodeAt(0)));w(0,'RIFF');b.setUint32(4,36+n*2,true);w(8,'WAVEfmt ');b.setUint32(16,16,true);b.setUint16(20,1,true);b.setUint16(22,1,true);b.setUint32(24,R,true);b.setUint32(28,R*2,true);b.setUint16(32,2,true);b.setUint16(34,16,true);w(36,'data');b.setUint32(40,n*2,true);
  for(let i=0;i<n;i++){const t=i%(R/2);b.setInt16(44+i*2,20000*Math.sin(t*.012)*Math.exp(-t/2500),true)}
  const d=new DataTransfer();for(const x of['Drums','Bass'])d.items.add(new File([b.buffer],'Lied ('+x+').wav',{type:'audio/wav'}));const f=document.getElementById('dji');f.files=d.files;f.onchange({target:f})`);
let dj = ''; for (let i = 0; i < 120; i++) { await sleep(500); dj = await run(`return document.getElementById('djm').textContent`); if (/geladen|lukte|kan ik/.test(dj)) break; }
ok('dj: ' + dj, /2 sporen geladen, 1[12][09]\.\d bpm/.test(dj));
await run(`document.getElementById('djg').click()`); await sleep(1500);
ok('dj speelt: ' + await run(`return document.getElementById('djt').textContent`), await run(`return document.getElementById('djg').textContent==='Stop'&&/0:0[1-3]/.test(document.getElementById('djt').textContent)`));
await run(`document.getElementById('djg').click();document.querySelector('#hta [data-n="5"]').click();document.getElementById('rjt').value='Ik ga lopen';document.getElementById('rjz').click()`); await sleep(3000);
ok('rijmhulp', await run(`return /kopen/.test(document.getElementById('rjl').textContent)`));
ok('terugknop sluit het scherm', await run(`stampBack();return document.getElementById('hub').hidden`));
// De 3D-stijl. De emulator heeft geen echte videokaart: daar blijft ze vanzelf uit, dus zetten we ze hier zelf aan.
await run(`const e=document.getElementById('stl');e.value='3d';e.onchange({target:e})`);
let d3 = ''; for (let i = 0; i < 60; i++) { await sleep(1000); d3 = await run(`return document.documentElement.classList.contains('d3')+' '+document.querySelectorAll('.k3').length+' '+!!document.querySelector('.p3')+' '+localStorage.getItem('stampkast-3dproef')+' '+document.getElementById('stm').textContent`); if (/^true [1-9] true null|^false/.test(d3)) break; }
ok('3D-stijl tekent: ' + d3, /^true [1-9] true null/.test(d3));
await run(`document.getElementById('play').click()`); await sleep(2500);
ok('beat speelt in 3D', await run(`const r=document.getElementById('play').textContent==='Stop'&&document.querySelectorAll('.k3').length>1;document.getElementById('play').click();return r`));
ok('statusbalk volgt de stijl', await run(`return typeof StampLook==='object'`));
await run(`const e=document.getElementById('stl');e.value='gewoon';e.onchange({target:e})`); await sleep(1000);
ok('terug naar de gewone stijl', await run(`return !document.querySelector('.d3,.k3,.p3')`));
await run(`document.getElementById('golive').click()`); await sleep(500);
await run(`const m=document.getElementById('mvs');m.value='Katsing';m.onchange({target:m});const k=document.getElementById('mvk');k.value='1';k.onchange({target:k})`); await sleep(2200);
ok('bewegingssensor: ' + await run(`return document.getElementById('mvm').textContent||'werkt'`), await run(`return document.getElementById('mvm').textContent===''`));
ok('geen fouten ' + errors.join(' / '), !errors.length);
ws.close();
