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
  document.addEventListener('visibilitychange', () => {     // muziek stopt als je de app verlaat
    const p = document.getElementById('play');
    if (document.hidden && p && p.getAttribute('aria-pressed') === 'true') p.click();
  });
})();
