// Alleen in de Android-app: geeft de webpagina dezelfde bewaarfunctie als op claude.ai,
// maar dan via Android (map Download/Stampkast), en regelt terugknop en schermvullend spelen.
(() => {
  const A = window.StampAndroid;
  if (!A) return;
  const b64 = u => { let s = ''; for (let i = 0; i < u.length; i += 8190) s += String.fromCharCode.apply(null, u.subarray(i, i + 8190)); return btoa(s); };
  let busy = Promise.resolve();
  const save = ({ filename, data }) => busy = busy.catch(() => {}).then(async () => {
    const u = new Uint8Array(await new Blob([data]).arrayBuffer());
    const fail = code => { throw Object.assign(new Error(code), { code }); };
    if (!A.begin(String(filename))) fail('unavailable');
    for (let i = 0; i < u.length; i += 1572864) {           // veelvoud van 3: geen opvulling in base64
      if (!A.chunk(b64(u.subarray(i, i + 1572864)))) { A.abort(); fail('unavailable'); }
      await new Promise(r => setTimeout(r));
    }
    if (!A.finish()) fail('unavailable');
    const s = document.getElementById('share-last'); if (s) s.hidden = false;
    if (/^kit-/.test(filename)) A.share();                   // een kit bewaar je om te delen
    return { status: 'saved' };
  });
  window.claude = { use: async n => n === 'downloads' ? { save } : null };

  window.stampBack = () => {                                // true: de pagina heeft de terugknop afgehandeld
    const l = document.getElementById('live');
    if (l && !l.hidden) { document.getElementById('lx').click(); return true; }
    return false;
  };
  addEventListener('DOMContentLoaded', () => {
    const l = document.getElementById('live');
    new MutationObserver(() => A.immersive(!l.hidden)).observe(l, { attributes: true, attributeFilter: ['hidden'] });
    if (!l.hidden) A.immersive(true);
    const m = document.getElementById('msg2'), b = document.createElement('button');
    b.id = 'share-last'; b.hidden = true; b.textContent = 'Deel laatste bestand'; b.onclick = () => A.share();
    m.after(b);
  });
  // Updates: een balk bovenaan als er een nieuwe versie is, en een knop bij Bewaren.
  const U = window.StampUpdater;
  if (U) addEventListener('DOMContentLoaded', () => {
    const el = (t, p) => Object.assign(document.createElement(t), p), bar = el('div', { id: 'upd', hidden: true });
    bar.style.cssText = 'display:grid;grid-template-columns:minmax(0,1fr) auto auto;gap:7px;align-items:center;background:var(--key2);color:#10211f;border-radius:12px;padding:8px 8px 8px 14px;margin-bottom:9px;font-weight:600;font-size:15px';
    const txt = el('span', { id: 'upd-t' }), go = el('button', { id: 'upd-go', textContent: 'Werk bij' }), no = el('button', { textContent: 'Later' });
    bar.append(txt, go, no); document.querySelector('main').prepend(bar);
    const h = el('h2', { textContent: 'App' }), row = el('div', { className: 'row' }), ver = el('p', { id: 'upd-v', textContent: 'Versie ' + U.version() }), ask = el('button', { id: 'upd-ask', textContent: 'Zoek update' });
    row.append(ver, ask); document.getElementById('p5').append(h, row);
    let asked = false;
    const look = by => { asked = by; if (by) ver.textContent = 'Even kijken'; U.check(); try { localStorage.setItem('stampkast-update', Date.now()); } catch {} };
    window.stampUpdate = ({ s, v }) => {
      if (s === 'new') { txt.textContent = `Versie ${v} is er`; go.hidden = false; bar.hidden = false; ver.textContent = `Versie ${v} staat klaar, bovenaan`; if (asked) bar.scrollIntoView({ block: 'center' }); }
      else if (s === 'none') ver.textContent = `Versie ${U.version()} is de nieuwste`;
      else if (s === 'load') { go.hidden = true; txt.textContent = `Ophalen: ${v} %`; }
      else if (s === 'perm') { go.hidden = false; txt.textContent = 'Sta toe dat Stampkast apps installeert, kom terug en tik nog eens op Werk bij'; }
      else if (s === 'ready') { go.hidden = false; txt.textContent = 'Bevestig de installatie in het scherm van Android'; }
      else if (s === 'err') { go.hidden = false; const m = 'Dat lukte niet. Controleer je internet en probeer opnieuw.'; if (!bar.hidden) txt.textContent = m; if (asked) ver.textContent = m; }
    };
    ask.onclick = () => look(true); no.onclick = () => { bar.hidden = true; };
    go.onclick = () => { go.hidden = true; txt.textContent = 'Ophalen'; U.install(); };
    let t = 0; try { t = +localStorage.getItem('stampkast-update') || 0; } catch {}
    if (Date.now() - t > 6 * 3600e3 && navigator.onLine) setTimeout(() => look(false), 3000);
  });
  document.addEventListener('visibilitychange', () => {     // muziek stopt als je de app verlaat
    const p = document.getElementById('play');
    if (document.hidden && p && p.getAttribute('aria-pressed') === 'true') p.click();
  });
})();
