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

  // Stem uit tekst: Android spreekt de zin in een bestand, de pagina maakt er een sample van.
  const T = window.StampSpeaker;
  if (T) {
    const open = new Map(); let n = 0;
    const ask = (f, s) => new Promise((ok, no) => { const id = String(++n), to = setTimeout(() => { open.delete(id); no(new Error('te laat')); }, s * 1000); open.set(id, m => { clearTimeout(to); m.ok ? ok([id, m.v]) : no(new Error('stem')); }); f(id); });
    window.stampSpoken = m => { const f = open.get(m.id); open.delete(m.id); f?.(m); };
    window.stampSpeech = {
      voices: async () => (await ask(id => T.voices(id), 15))[1],
      say: async ({ text, voice, rate, pitch }) => { const [id] = await ask(i => T.say(i, text, voice, rate, pitch), 40), b = atob(T.take(id)), u = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u.buffer; },
      install: () => T.install(),
    };
    // Natuurlijke stemmen: een eigen spraakmotor op het toestel, met een model dat je een keer ophaalt.
    const V = window.StampVoices;
    if (V && V.state() !== 'geen') {
      let wait = null;
      window.stampStemStand = ({ p }) => wait?.p(p);
      window.stampStemKlaar = ({ ok, waarom }) => { const w = wait; wait = null; ok ? w?.ok() : w?.no(new Error(waarom)); };
      window.stampStem = {
        staat: () => V.state(), metered: () => V.metered(), stop: () => V.stop(), wis: () => V.remove(),
        haal: p => new Promise((ok, no) => { wait = { p, ok, no }; V.fetch(); }),
        zeg: async q => { const [id] = await ask(i => V.say(i, q.tekst, q.sid, q.tempo, q.stap, q.taal), 180), b = atob(T.take(id)), u = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u.buffer; },
      };
    }
  }

  // Claude: de app stuurt de vraag. De sleutel blijft in Android, deze pagina krijgt hem nooit te zien.
  const C = window.StampClaude;
  if (C) {
    let wait = null, n = 0;
    window.stampClaudeDone = m => { if (wait?.id === m.id) { const w = wait; wait = null; w.ok({ status: m.status, body: m.body }); } };
    window.stampClaudeKey = ({ s }) => window.stampClaude.onkey?.(s);
    window.stampClaude = {
      has: () => C.hasKey(), key: () => C.askKey(), forget: () => C.forgetKey(),
      ask: body => new Promise((ok, no) => { const id = String(++n); if (wait) return no(new Error('bezig')); wait = { id, ok, no }; if (!C.ask(id, JSON.stringify(body))) { wait = null; no(new Error('bezig')); } }),
      stop: () => { C.stop(); const w = wait; wait = null; w?.no(new Error('gestopt')); },
    };
  }

  window.stampBack = () => {                                // true: de pagina heeft de terugknop afgehandeld
    for (const [box, close] of [['show', 'shx'], ['cdr', 'cdo'], ['hub', 'hux'], ['kbd', 'kbx'], ['live', 'lx']]) if (document.getElementById(box)?.hidden === false) { document.getElementById(close).click(); return true; }
    return false;
  };
  addEventListener('DOMContentLoaded', () => {
    const full = ['live', 'show', 'cdr'].map(i => document.getElementById(i)), look = () => A.immersive(full.some(e => !e.hidden));
    for (const e of full) new MutationObserver(look).observe(e, { attributes: true, attributeFilter: ['hidden'] });
    look();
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
    row.append(ver, ask); document.getElementById('p5').prepend(h, row);   // bovenaan, anders vind je hem niet
    let asked = false, last = 0, later = '';
    const look = by => { asked = by; last = Date.now(); if (by) ver.textContent = 'Even kijken'; U.check(); };
    window.stampUpdate = ({ s, v }) => {
      if (s === 'new' && v === later && !asked) ver.textContent = `Versie ${v} staat klaar. Tik op Zoek update`;
      else if (s === 'new') { later = ''; bar.dataset.v = v; txt.textContent = `Versie ${v} is er`; go.hidden = false; bar.hidden = false; ver.textContent = `Versie ${v} staat klaar, bovenaan`; if (asked) bar.scrollIntoView({ block: 'center' }); }
      else if (s === 'none') ver.textContent = `Versie ${U.version()} is de nieuwste`;
      else if (s === 'load') { go.hidden = true; txt.textContent = `Ophalen: ${v} %`; }
      else if (s === 'perm') { go.hidden = false; txt.textContent = 'Sta toe dat Stampkast apps installeert, kom terug en tik nog eens op Werk bij'; }
      else if (s === 'ready') { go.hidden = false; txt.textContent = 'Bevestig de installatie in het scherm van Android'; }
      else if (s === 'err') { go.hidden = false; const m = 'Dat lukte niet. Controleer je internet en probeer opnieuw.'; if (!bar.hidden) txt.textContent = m; if (asked) ver.textContent = m; }
    };
    ask.onclick = () => look(true); no.onclick = () => { bar.hidden = true; later = bar.dataset.v || ''; ver.textContent = `Versie ${later} staat klaar. Tik op Zoek update`; };
    go.onclick = () => { go.hidden = true; txt.textContent = 'Ophalen'; U.install(); };
    // Bij elke start, en als je na een half uur terugkomt. Niet terwijl er al een update klaarstaat of loopt.
    const auto = () => { if (navigator.onLine && bar.hidden && !document.hidden) look(false); };
    setTimeout(auto, 3000);
    document.addEventListener('visibilitychange', () => { if (!document.hidden && Date.now() - last > 18e5) setTimeout(auto, 1000); });
  });
  // Reservekopie: een keer per dag alles naar een map die je zelf kiest. De laatste vijf blijven staan.
  const B = window.StampBackup;
  if (B) addEventListener('DOMContentLoaded', () => {
    const el = (t, p) => Object.assign(document.createElement(t), p), say = el('p', { id: 'bk-t' }), row = el('div', { className: 'row' });
    const on = el('button', { id: 'bk-on' }), now = el('button', { id: 'bk-now', textContent: 'Nu bewaren' }), off = el('button', { textContent: 'Zet uit' });
    say.setAttribute('role', 'status'); row.append(on, now, off);
    document.getElementById('p5').append(el('h2', { textContent: 'Automatische reservekopie' }), say, row);
    const show = m => {
      const f = B.folder(), t = +B.last(); on.textContent = f ? 'Andere map' : 'Kies een map'; now.hidden = off.hidden = !f;
      say.textContent = m || (f ? `Elke dag naar de map ${f}. ${t ? 'Laatste: ' + new Date(t).toLocaleString('nl-BE', { dateStyle: 'medium', timeStyle: 'short' }) + '.' : ''} Terugzetten doe je met Open.` : 'Staat uit. Kies een map, dan bewaart de app elke dag al je beats en samples.');
    };
    let busy = false;
    const run = async () => {
      if (busy || !B.folder()) return; busy = true; show('Reservekopie maken');
      let ok = false;
      try {
        const s = await window.stampBackup();
        if (B.begin()) {
          ok = true;
          for (let i = 0; ok && i < s.length; i += 524288) { ok = B.chunk(s.slice(i, i + 524288)); await new Promise(r => setTimeout(r)); }
          if (ok) ok = B.finish(); else B.abort();
        }
      } catch (e) { console.error('reservekopie', e); B.abort(); ok = false; }
      busy = false; show(ok ? '' : 'De reservekopie lukte niet. Kies de map opnieuw.');
    };
    window.stampFolder = ({ ok }) => { show(); if (ok) run(); };
    on.onclick = () => B.pick(); now.onclick = run; off.onclick = () => { B.off(); show(); };
    show();
    // Niet tijdens het spelen: dan wachten we tot het stil is.
    const due = () => { if (!B.folder() || Date.now() - B.last() < 20 * 3600e3) return; if (document.hidden || document.getElementById('play').getAttribute('aria-pressed') === 'true') setTimeout(due, 60000); else run(); };
    setTimeout(due, 12000); setInterval(due, 6 * 3600e3);
  });
  document.addEventListener('visibilitychange', () => {     // muziek stopt als je de app verlaat
    const p = document.getElementById('play');
    if (document.hidden && p && p.getAttribute('aria-pressed') === 'true') p.click();
  });
})();
