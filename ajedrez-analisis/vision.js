// =====================================================================
//  Visión del tablero: 4 ejercicios cortos para dejar de colgar piezas.
//  Posiciones: solo los puzzles reales de Lichess que ya tiene la app.
//  Atacantes y defensores: reglas de movimiento sobre el tablero (nunca Stockfish).
// =====================================================================
(() => {
const V_KEY = 'juego-ajedrez-vision';
const KINDS = {
  colgado:  {icon:'🎯', name:'¿Qué está colgado?', sub:'Toca las piezas atacadas y sin defensor, de los dos colores.'},
  eca:      {icon:'⚔️', name:'Jaques, capturas, amenazas', sub:'Antes de mover: ¿qué jaques, qué capturas, qué tienes colgado?'},
  fantasma: {icon:'👻', name:'Tablero fantasma', sub:'Mira la posición 5 segundos y recuerda dónde estaba cada pieza.'},
  calcula:  {icon:'🧠', name:'Calcula 2 jugadas', sub:'Elige tu jugada y la respuesta del rival antes de mover.'}
};
const ORDER = ['colgado', 'eca', 'fantasma', 'calcula'];
const NAME = {p:'peón', n:'caballo', b:'alfil', r:'torre', q:'dama', k:'rey'};
const PLURAL = {p:'peones', n:'caballos', b:'alfiles', r:'torres', q:'damas', k:'reyes'};
const fem = t => t === 'r' || t === 'q';
const GHOST_N = {1:4, 2:6, 3:8};

// ---------- Ataques con las reglas de movimiento ----------
const xy = s => [s.charCodeAt(0) - 97, +s[1] - 1];
const sqn = (x, y) => FILES[x] + (y + 1);
const inB = (x, y) => x >= 0 && x < 8 && y >= 0 && y < 8;
const colorOf = p => p === p.toUpperCase() ? 'w' : 'b';
// Casillas de las piezas de `color` que atacan `sq` en el mapa {e4:'P', ...}
function attackers(map, sq, color){
  const [x, y] = xy(sq), out = [];
  const pc = (x, y) => inB(x, y) ? map[sqn(x, y)] : undefined;
  const mine = (p, types) => p && colorOf(p) === color && types.includes(p.toLowerCase());
  const pdy = color === 'w' ? -1 : 1;
  for (const dx of [-1, 1]) if (mine(pc(x + dx, y + pdy), 'p')) out.push(sqn(x + dx, y + pdy));
  for (const [dx, dy] of [[1,2],[2,1],[-1,2],[-2,1],[1,-2],[2,-1],[-1,-2],[-2,-1]]) if (mine(pc(x + dx, y + dy), 'n')) out.push(sqn(x + dx, y + dy));
  for (let dx = -1; dx <= 1; dx++) for (let dy = -1; dy <= 1; dy++) if ((dx || dy) && mine(pc(x + dx, y + dy), 'k')) out.push(sqn(x + dx, y + dy));
  const ray = (dirs, types) => dirs.forEach(([dx, dy]) => {
    let cx = x + dx, cy = y + dy;
    while (inB(cx, cy)){
      const p = map[sqn(cx, cy)];
      if (p){ if (mine(p, types)) out.push(sqn(cx, cy)); break; }
      cx += dx; cy += dy;
    }
  });
  ray([[1,0],[-1,0],[0,1],[0,-1]], 'rq');
  ray([[1,1],[1,-1],[-1,1],[-1,-1]], 'bq');
  return out;
}
// Estado de una pieza: colgada = atacada y nadie la defiende.
// El rey solo cuenta como defensor si un único rival ataca esa casilla (si no, no podría recapturar).
function pieceState(map, sq){
  const c = colorOf(map[sq]), e = c === 'w' ? 'b' : 'w';
  const A = attackers(map, sq, e);
  const D = attackers(map, sq, c).filter(d => map[d].toLowerCase() !== 'k' || A.length <= 1);
  return {A, D, state: A.length ? (D.length ? 'amarilla' : 'colgada') : (D.length ? 'verde' : 'sola')};
}
const hangingOf = (map, color) => Object.keys(map).filter(s => map[s].toLowerCase() !== 'k' && (!color || colorOf(map[s]) === color) && pieceState(map, s).state === 'colgada');

// ---------- Textos ----------
let V = null;   // ejercicio en curso
const who = sq => {
  const p = V.map[sq], t = p.toLowerCase();
  return colorOf(p) === V.me ? `tu ${NAME[t]} de ${sq}` : `${fem(t) ? 'la' : 'el'} ${NAME[t]} rival de ${sq}`;
};
const Who = sq => { const s = who(sq); return s[0].toUpperCase() + s.slice(1); };
const oa = sq => fem(V.map[sq].toLowerCase()) ? 'a' : 'o';
const lo = sq => fem(V.map[sq].toLowerCase()) ? 'la' : 'lo';
function whyNotHanging(sq){
  const s = pieceState(V.map, sq);
  if (!s.A.length) return `${Who(sq)} no estaba colgad${oa(sq)}: nadie ${lo(sq)} atacaba.`;
  return `${Who(sq)} no estaba colgad${oa(sq)}: ${lo(sq)} defendía ${who(s.D[0])}.`;
}

// ---------- Progreso ----------
function vState(){
  const s = load(V_KEY) || {};
  s.level = s.level || 1; s.recent = s.recent || []; s.failRun = s.failRun || 0;
  s.streak = s.streak || 0; s.best = s.best || 0; s.sessions = s.sessions || [];
  s.kinds = s.kinds || {}; ORDER.forEach(k => { s.kinds[k] = s.kinds[k] || {ok:0, n:0}; });
  return s;
}
function record(kind, ok){
  const s = vState();
  s.kinds[kind].n++; if (ok) s.kinds[kind].ok++;
  s.streak = ok ? s.streak + 1 : 0; s.best = Math.max(s.best, s.streak);
  s.recent.push(!!ok); if (s.recent.length > 10) s.recent.shift();
  s.failRun = ok ? 0 : s.failRun + 1;
  let change = '';
  if (s.recent.length >= 10 && s.recent.filter(Boolean).length >= 8 && s.level < 3){
    s.level++; s.recent = []; s.failRun = 0; change = `⬆️ ¡Subiste a nivel ${s.level}!`;
  } else if (s.failRun >= 4 && s.level > 1){
    s.level--; s.recent = []; s.failRun = 0; change = `⬇️ Bajaste a nivel ${s.level} para afinar.`;
  }
  store(V_KEY, s);
  return change;
}

// ---------- Tablero propio de la vista (mismas casillas y piezas que el de la app) ----------
const vb = () => $('vBoard');
let vsq = {};
function vBuild(flip){
  vb().innerHTML = ''; vsq = {};
  const ranks = flip ? [1,2,3,4,5,6,7,8] : [8,7,6,5,4,3,2,1];
  const files = flip ? [7,6,5,4,3,2,1,0] : [0,1,2,3,4,5,6,7];
  ranks.forEach((r, ri) => files.forEach((f, fi) => {
    const name = FILES[f] + r, d = document.createElement('div');
    d.className = 'sq ' + ((f + r) % 2 ? 'l' : 'd'); d.dataset.sq = name;
    if (ri === 7) d.insertAdjacentHTML('beforeend', `<span class="coord f">${FILES[f]}</span>`);
    if (fi === 0) d.insertAdjacentHTML('beforeend', `<span class="coord r">${r}</span>`);
    vb().appendChild(d); vsq[name] = d;
  }));
}
function vDraw(){
  const map = fenToMap(V.g.fen());
  for (const n in vsq){
    const d = vsq[n], old = d.querySelector('.pc'); if (old) old.remove();
    d.classList.toggle('last', !!V.last && V.last.includes(n));
    const p = map[n];
    if (p && (!V.hide || (V.shown && V.shown.has(n))))
      d.insertAdjacentHTML('afterbegin', `<span class="pc ${colorOf(p)}">${GLYPH[p.toLowerCase()]}︎</span>`);
  }
}
const MARKS = ['vsel', 'vring', 'vx', 'vok', 'vwarn', 'vbad', 'move', 'cap', 'hint', 'vplan'];
const clearMarks = (...only) => Object.values(vsq).forEach(d => d.classList.remove(...(only.length ? only : MARKS)));
const mark = (sqs, cls) => sqs.forEach(s => vsq[s] && vsq[s].classList.add(cls));

const ask = html => { $('vAsk').innerHTML = html; };
const msg = (html, cls) => { $('vMsg').innerHTML = html || ''; $('vMsg').className = cls || ''; };
function buttons(list){
  $('vBtns').innerHTML = '';
  list.forEach(([label, fn, cls]) => {
    const b = document.createElement('button'); b.className = 'btn ' + (cls || ''); b.textContent = label;
    b.onclick = fn; $('vBtns').appendChild(b);
  });
}
const legend = on => { $('vLegend').hidden = !on; };

// ---------- Tocar el tablero ----------
document.addEventListener('click', e => {
  const d = e.target.closest('#vBoard .sq'); if (!d || !V) return;
  const sq = d.dataset.sq;
  if (V.onPick){ V.onPick(sq); return; }
  if (V.moveMode) moveTap(sq);
});
// Elegir piezas (toca para marcar o desmarcar)
function pickPieces(onDone, filter){
  V.sel = new Set(); V.moveMode = null;
  const label = () => V.sel.size ? `Listo ✓ (${V.sel.size})` : 'No hay ninguna ✓';
  V.onPick = sq => {
    if (!V.map[sq] || (filter && !filter(sq))) return;
    V.sel.has(sq) ? V.sel.delete(sq) : V.sel.add(sq);
    vsq[sq].classList.toggle('vsel', V.sel.has(sq));
    $('vBtns').firstChild.textContent = label();
  };
  buttons([[label(), () => { V.onPick = null; onDone(V.sel); }, 'main']]);
}
// Mover tocando: pieza y luego casilla
function moveTap(sq){
  const mm = V.moveMode, g = mm.game || V.g;
  if (mm.from){
    const m = g.moves({square:mm.from, verbose:true}).find(x => x.to === sq);
    if (m){ const f = mm.from; mm.from = null; clearMarks('vsel', 'move', 'cap'); mm.onMove(f, sq); return; }
  }
  clearMarks('vsel', 'move', 'cap');
  const p = g.get(sq);
  if (p && p.color === g.turn()){
    mm.from = sq; vsq[sq].classList.add('vsel');
    g.moves({square:sq, verbose:true}).forEach(m => vsq[m.to].classList.add(m.captured ? 'cap' : 'move'));
  } else mm.from = null;
}
const enableMoves = (onMove, game) => { V.onPick = null; V.moveMode = {onMove, game, from:null}; };
const sameSet = (a, b) => a.size === b.size && [...a].every(x => b.has(x));
const uciMove = (g, u) => g.move({from:u.slice(0, 2), to:u.slice(2, 4), promotion:u[4] || 'q'});

// Resolver la línea del puzzle: tus jugadas y la respuesta real del rival
function solveLine(fromStep, done){
  const t = V.t, tok = V.tok; let misses = 0;
  V.step = fromStep;
  const onMove = (f, to) => {
    const want = t.sol[V.step], g = V.g;
    let ok = f + to === want.slice(0, 4), san;
    if (!ok){
      const h = new Chess(g.fen()), r = h.move({from:f, to, promotion:'q'}); san = toEs(r.san);
      ok = V.step === t.sol.length - 1 && h.in_checkmate();      // otro mate también vale
    }
    if (!ok){
      misses++;
      msg(`❌ ${san} no es. ${misses >= 2 ? `💡 Mueve la pieza de ${want.slice(0, 2)}.` : 'Prueba otra.'}`, 'bad');
      if (misses >= 2) mark([want.slice(0, 2)], 'hint');
      return;
    }
    clearMarks('hint');
    const m = f + to === want.slice(0, 4) ? uciMove(g, want) : g.move({from:f, to, promotion:'q'});
    V.last = [m.from, m.to]; V.map = fenToMap(g.fen()); vDraw();
    V.moveMode = null;
    if (V.step + 1 >= t.sol.length){ done(misses === 0, toEs(m.san)); return; }
    msg(`✅ ${toEs(m.san)}. Ahora responde el rival…`, 'ok');
    setTimeout(() => {
      if (tok !== V.tok) return;
      const r = uciMove(g, t.sol[V.step + 1]);
      V.last = [r.from, r.to]; V.map = fenToMap(g.fen()); vDraw();
      V.step += 2;
      msg(`Él jugó ${toEs(r.san)}. Tu turno.`);
      enableMoves(onMove);
    }, 700);
  };
  enableMoves(onMove);
}

// =====================================================================
//  Generadores: toman un puzzle real y lo validan. Si no sirve, no se muestra.
// =====================================================================
function pick(test){
  const list = V.list;
  for (let i = 0; i < 400; i++){
    const t = list[Math.random() * list.length | 0];
    if (S.used.has(t.id)) continue;
    const r = test(t);
    if (r){ S.used.add(t.id); return r; }
  }
  return null;
}
const GEN = {
  colgado: () => pick(t => { const H = hangingOf(fenToMap(t.fen)); return H.length >= 1 && H.length <= 4 ? {t, H} : null; }),
  eca: () => pick(t => {
    const g = new Chess(t.fen), me = g.turn(), map = fenToMap(t.fen), ms = g.moves({verbose:true});
    if (!ms.length) return null;
    const first = (pred) => { const o = {}; ms.filter(pred).forEach(m => { o[m.from] = o[m.from] || m; }); return o; };
    const checks = first(m => /[+#]/.test(m.san)), caps = first(m => m.flags.includes('c') || m.flags.includes('e'));
    const threats = hangingOf(map, me);
    if (!Object.keys(checks).length && !Object.keys(caps).length && !threats.length) return null;
    return {t, checks, caps, threats};
  }),
  fantasma: () => pick(t => {
    if (!(t.temas || []).includes('middlegame')) return null;
    const map = fenToMap(t.fen), groups = {};
    Object.keys(map).forEach(s => { (groups[map[s]] = groups[map[s]] || []).push(s); });
    const n = GHOST_N[S.level];
    if (Object.keys(groups).length < n || !groups.K || !groups.k) return null;
    const rest = Object.keys(groups).filter(k => k.toLowerCase() !== 'k').sort(() => Math.random() - .5)
      .sort((a, b) => (b.toLowerCase() === 'q') - (a.toLowerCase() === 'q'));
    const keys = ['k', 'K', ...rest].slice(0, n).sort(() => Math.random() - .5);
    return {t, qs: keys.map(k => ({p:k, sqs:groups[k]}))};
  }),
  calcula: () => pick(t => t.sol.length === 3 ? {t} : null)
};

// =====================================================================
//  Ejercicios
// =====================================================================
function setup(kind, data){
  V = {tok:(V ? V.tok : 0) + 1, kind, t:data.t, data, g:new Chess(data.t.fen), last:null, hide:false, shown:null, onPick:null, moveMode:null};
  V.me = V.g.turn(); V.map = fenToMap(data.t.fen);
  vBuild(V.me === 'b'); vDraw(); legend(false); msg('');
  const k = KINDS[kind];
  $('vHead').innerHTML = `<b>${S.idx + 1} de ${S.plan.length}</b> · ${k.icon} ${esc(k.name)}`;
  window.scrollTo(0, Math.max(0, $('vPlay').getBoundingClientRect().top + scrollY - $('appbar').offsetHeight - 8));
  RUN[kind]();
}
const side = () => V.me === 'w' ? 'blancas' : 'negras';

const RUN = {
  // ---- 1. ¿Qué está colgado? ----
  colgado(){
    const H = new Set(V.data.H);
    ask(`Juegan ${side()}. <b>Toca todas las piezas atacadas y sin defensor, de los dos colores.</b>`);
    pickPieces(sel => {
      const ok = sameSet(sel, H);
      const missed = [...H].filter(s => !sel.has(s)), extra = [...sel].filter(s => !H.has(s));
      Object.keys(V.map).forEach(s => {
        if (V.map[s].toLowerCase() === 'k') return;
        const st = pieceState(V.map, s).state;
        if (st !== 'sola') vsq[s].classList.add(st === 'colgada' ? 'vbad' : st === 'amarilla' ? 'vwarn' : 'vok');
      });
      clearMarks('vsel'); mark(missed, 'vring'); mark(extra, 'vx'); legend(true);
      if (ok) msg(`✅ ¡Las encontraste todas! (${H.size})`, 'ok');
      else if (missed.length){ const s = missed[0], a = pieceState(V.map, s).A[0];
        msg(`❌ Se te pasó ${who(s)}: ${lo(s)} ataca ${who(a)} y nadie ${lo(s)} defiende.`, 'bad'); }
      else msg('❌ ' + whyNotHanging(extra[0]), 'bad');
      finish(ok, {hang:H.size, missed:missed.length});
    });
  },

  // ---- 2. Jaques, capturas, amenazas ----
  eca(){
    const d = V.data, Qs = [
      {q:'¿Qué jaques tienes? Toca las piezas que pueden dar jaque.', ans:new Set(Object.keys(d.checks)),
       yes: s => `${Who(s)} daba jaque con ${toEs(d.checks[s].san)}.`, no: s => `${Who(s)} no podía dar jaque.`,
       sum: a => a.size ? 'Jaques: ' + [...a].map(s => toEs(d.checks[s].san)).join(', ') + '.' : 'No había jaques.'},
      {q:'¿Qué capturas tienes? Toca las piezas que pueden comer algo.', ans:new Set(Object.keys(d.caps)),
       yes: s => { const m = d.caps[s]; return m.flags.includes('e') ? `${Who(s)} podía comer un peón al paso.` : `${Who(s)} podía capturar ${who(m.to)}.`; },
       no: s => `${Who(s)} no podía capturar nada.`,
       sum: a => a.size ? 'Capturas: ' + [...a].map(s => toEs(d.caps[s].san)).join(', ') + '.' : 'No había capturas.'},
      {q:'¿Qué pieza tuya está atacada y sin defensor?', ans:new Set(d.threats),
       yes: s => `${Who(s)} estaba atacad${oa(s)} por ${who(pieceState(V.map, s).A[0])} y nadie ${lo(s)} defendía.`,
       no: s => whyNotHanging(s),
       sum: a => a.size ? 'Colgadas tuyas: ' + [...a].map(who).join(', ') + '.' : 'No tenías nada colgado.'}
    ];
    let qi = 0, allOk = true;
    const next = () => {
      clearMarks(); msg('');
      const Q = Qs[qi];
      ask(`Juegan ${side()}. Pregunta ${qi + 1} de 3: <b>${Q.q}</b><br><span class="muted small">Todavía no puedes mover.</span>`);
      pickPieces(sel => {
        const ok = sameSet(sel, Q.ans); allOk = allOk && ok;
        const missed = [...Q.ans].filter(s => !sel.has(s)), extra = [...sel].filter(s => !Q.ans.has(s));
        clearMarks('vsel'); mark([...Q.ans], ok ? 'vok' : 'vring'); mark(extra, 'vx');
        if (ok) msg('✅ ' + Q.sum(Q.ans), 'ok');
        else msg('❌ ' + (missed.length ? Q.yes(missed[0]) : (Q.ans.size ? Q.no(extra[0]) : 'No había ninguna. ' + Q.no(extra[0]))), 'bad');
        qi++;
        buttons([[qi < 3 ? 'Siguiente pregunta ›' : 'Ahora juega ›', qi < 3 ? next : play, 'main']]);
      });
    };
    const play = () => {
      clearMarks(); msg('');
      ask(`Ya revisaste todo. <b>Ahora resuelve: juegan ${side()}.</b> Toca tu pieza y luego la casilla.`);
      buttons([]);
      solveLine(0, (clean, san) => { msg(`✅ ¡Resuelto con ${san}!`, 'ok'); finish(allOk); });
    };
    next();
  },

  // ---- 3. Tablero fantasma ----
  fantasma(){
    const qs = V.data.qs, exact = S.level >= 3, tok = V.tok;
    let left = 5, qi = 0, fails = 0;
    buttons([]);
    const tick = () => {
      if (tok !== V.tok) return;
      if (left > 0){ ask(`👀 Memoriza la posición: <b>${left}</b>`); left--; setTimeout(tick, 1000); return; }
      V.hide = true; V.shown = new Set(); vDraw(); askQ();
    };
    const label = q => {
      const t = q.p.toLowerCase(), mine = colorOf(q.p) === V.me, many = q.sqs.length > 1;
      if (mine) return many ? `${fem(t) ? 'una' : 'uno'} de tus ${PLURAL[t]}` : `tu ${NAME[t]}`;
      const col = colorOf(q.p) === 'w' ? (fem(t) ? 'blanca' : 'blanco') : (fem(t) ? 'negra' : 'negro');
      return many ? `${fem(t) ? 'una de las' : 'uno de los'} ${PLURAL[t]} ${col}s` : `${fem(t) ? 'la' : 'el'} ${NAME[t]} ${col}`;
    };
    const askQ = () => {
      const q = qs[qi];
      ask(`Pieza ${qi + 1} de ${qs.length}: <b>¿Dónde estaba ${label(q)}?</b><br><span class="muted small">Toca la casilla${exact ? ' exacta' : ' (vale también una de al lado)'}.</span>`);
      V.onPick = sq => {
        V.onPick = null;
        const near = s => { const [a, b] = xy(s), [c, d] = xy(sq); return Math.max(Math.abs(a - c), Math.abs(b - d)) <= (exact ? 0 : 1); };
        const hit = q.sqs.find(near);
        q.sqs.forEach(s => V.shown.add(s)); vDraw();
        mark(q.sqs, hit ? 'vok' : 'vring'); if (!hit || hit !== sq) mark([sq], hit ? 'vsel' : 'vx');
        if (!hit) fails++;
        msg(hit ? `✅ Bien: estaba en ${q.sqs.join(' o ')}.` : `❌ Estaba en ${q.sqs.join(' o ')}.`, hit ? 'ok' : 'bad');
        setTimeout(() => {
          if (tok !== V.tok) return;
          clearMarks(); qi++;
          if (qi < qs.length){ msg(''); askQ(); return; }
          V.hide = false; vDraw();
          const ok = fails <= 1;
          ask(`Así era la posición. Recordaste <b>${qs.length - fails} de ${qs.length}</b>.`);
          msg(ok ? '✅ ¡Buena memoria!' : `❌ Fallaste ${fails}. Para que cuente necesitas fallar máximo 1.`, ok ? 'ok' : 'bad');
          finish(ok);
        }, 1100);
      };
    };
    tick();
  },

  // ---- 4. Calcula 2 jugadas ----
  calcula(){
    const t = V.t, base = V.g;
    let mine = null, his = null;
    const chooseMine = () => {
      mine = his = null; clearMarks(); msg('');
      ask(`Juegan ${side()}. <b>Paso 1: elige tu jugada.</b> Toca tu pieza y la casilla. Las piezas no se mueven todavía.`);
      buttons([]);
      enableMoves((f, to) => {
        const h = new Chess(base.fen()); const m = h.move({from:f, to, promotion:'q'});
        mine = {f, to, san:toEs(m.san), after:h};
        mark([f, to], 'vplan');
        if (h.game_over()){ ask(`Tu jugada: <b>${mine.san}</b>. El rival ya no tiene jugadas.`); buttons([['Ver qué pasa ▶', reveal, 'main'], ['Cambiar', chooseMine]]); V.moveMode = null; return; }
        chooseHis();
      });
    };
    const chooseHis = () => {
      ask(`Tu jugada: <b>${mine.san}</b>. <b>Paso 2: ¿qué contesta el rival?</b> Toca su pieza y la casilla (imagina tu jugada ya hecha).`);
      buttons([['Cambiar mi jugada', chooseMine]]);
      enableMoves((f, to) => {
        const h = new Chess(mine.after.fen()); const m = h.move({from:f, to, promotion:'q'});
        his = {f, to, san:toEs(m.san)};
        clearMarks('vplan'); mark([mine.f, mine.to], 'vplan'); mark([f, to], 'hint');
        ask(`Tu plan: <b>${mine.san}</b> y él contesta <b>${his.san}</b>.`);
        buttons([['Ver qué pasa ▶', reveal, 'main'], ['Cambiar', chooseMine]]);
        V.moveMode = null;
      }, mine.after);
    };
    const reveal = () => {
      V.moveMode = null; clearMarks(); buttons([]);
      const tok = V.tok, s0 = t.sol[0], s1 = t.sol[1];
      const myOk = mine.f + mine.to === s0.slice(0, 4);
      const g = V.g, a = uciMove(g, s0); V.last = [a.from, a.to]; V.map = fenToMap(g.fen()); vDraw();
      const goodSan = toEs(a.san);
      setTimeout(() => {
        if (tok !== V.tok) return;
        const r = uciMove(g, s1); V.last = [r.from, r.to]; V.map = fenToMap(g.fen()); vDraw();
        const hisOk = myOk && his && his.f + his.to === s1.slice(0, 4);
        let text;
        if (!myOk) text = `❌ Tu jugada ${mine.san} no era la buena. Era <b>${goodSan}</b>, y él contesta ${toEs(r.san)}.`;
        else if (hisOk) text = `✅ ¡Viste las dos! Tu ${goodSan} y su ${toEs(r.san)}.`;
        else text = `⚠️ Viste tu jugada, no viste la de él: jugó <b>${toEs(r.san)}</b>${his ? `, tú pensabas ${his.san}` : ''}.`;
        msg(text, hisOk ? 'ok' : 'bad');
        ask(`<b>Paso 3: remata.</b> Encuentra tu segunda jugada.`);
        solveLine(2, (clean, san) => {
          ask(`Línea completa: ${goodSan}, ${toEs(r.san)}, ${san}.`);
          msg(text + `<br>✅ Remate: ${san}.`, hisOk ? 'ok' : 'bad');
          finish(hisOk);
        });
      }, 900);
    };
    chooseMine();
  }
};

// =====================================================================
//  Sesión: 10 mezclados (o 5 de uno solo), empieza por "colgado"
// =====================================================================
let S = null;
const shuffle = a => { for (let i = a.length - 1; i > 0; i--){ const j = Math.random() * (i + 1) | 0; [a[i], a[j]] = [a[j], a[i]]; } return a; };
async function startSession(only){
  const st = vState();
  const plan = only ? Array(5).fill(only) : ['colgado', ...shuffle(['colgado', 'colgado', 'colgado', 'eca', 'eca', 'fantasma', 'fantasma', 'calcula', 'calcula'])];
  S = {plan, idx:0, results:[], used:new Set(), level:st.level, only};
  $('vLobby').hidden = true; $('vEnd').hidden = true; $('vPlay').hidden = false;
  $('vHead').textContent = 'Cargando posiciones…'; ask(''); msg(''); buttons([]);
  try{ V = V || {tok:0}; V.list = await levelList(LEVELS[st.level]); }
  catch(e){ msg('No se pudieron cargar las posiciones. Revisa tu conexión.', 'bad'); buttons([['← Volver', exitSession]]); return; }
  nextEx();
}
function nextEx(){
  if (S.idx >= S.plan.length){ endSession(); return; }
  const list = V.list;
  let kind = S.plan[S.idx], data = GEN[kind]();
  for (const k of ORDER){ if (data) break; kind = k; data = GEN[k](); }   // si no se puede validar, se cambia de ejercicio
  if (!data){ msg('No encontré posiciones válidas para este nivel.', 'bad'); buttons([['← Volver', exitSession]]); return; }
  S.plan[S.idx] = kind;
  setup(kind, data); V.list = list;
}
function finish(ok, extra){
  if (V.done) return; V.done = true;
  S.results.push(Object.assign({kind:V.kind, ok:!!ok}, extra || {}));
  const change = record(V.kind, ok);
  if (change) $('vMsg').insertAdjacentHTML('beforeend', `<br><b>${change}</b>`);
  S.idx++;
  buttons([[S.idx < S.plan.length ? 'Siguiente ›' : 'Ver resultado', nextEx, 'main'], ['Salir', exitSession]]);
}
function endSession(){
  const st = vState(), R = S.results, ok = R.filter(r => r.ok).length;
  const hang = R.filter(r => r.kind === 'colgado'), missed = hang.reduce((a, r) => a + r.missed, 0), total = hang.reduce((a, r) => a + r.hang, 0);
  const prev = st.sessions.slice().reverse().find(s => s.hang > 0);
  const sess = {d:Date.now(), ok, n:R.length, hang:total, missed, kinds:{}};
  ORDER.forEach(k => { const x = R.filter(r => r.kind === k); if (x.length) sess.kinds[k] = [x.filter(r => r.ok).length, x.length]; });
  st.sessions.push(sess); if (st.sessions.length > 30) st.sessions.shift(); store(V_KEY, st);
  let hangLine = '';
  if (total){
    hangLine = `Piezas colgadas que se te pasaron: <b>${missed} de ${total}</b>.`;
    if (prev){ const before = `${prev.missed} de ${prev.hang}`;
      hangLine += prev.missed / prev.hang > missed / total ? ` Mejor que la vez pasada (${before}).` : prev.missed / prev.hang < missed / total ? ` La vez pasada fueron ${before}.` : ` Igual que la vez pasada (${before}).`; }
  }
  const lastSame = st.sessions.length > 1 ? st.sessions[st.sessions.length - 2] : null;
  V.tok++; V.moveMode = null; V.onPick = null;
  $('vPlay').hidden = true; $('vEnd').hidden = false;
  $('vEnd').innerHTML = `<div class="card lesson"><h3>Resultado de hoy</h3>
      <p class="bigNum">${ok}/${R.length}</p>
      <p>${lastSame ? `Sesión anterior: ${lastSame.ok}/${lastSame.n}.` : 'Es tu primera sesión.'}</p>
      ${hangLine ? `<p>${hangLine}</p>` : ''}
      <ul class="vKinds">${ORDER.filter(k => sess.kinds[k]).map(k => `<li>${KINDS[k].icon} ${esc(KINDS[k].name)}: <b>${sess.kinds[k][0]}/${sess.kinds[k][1]}</b></li>`).join('')}</ul>
      <p>Nivel ${st.level} · racha ${st.streak} · últimos ${st.recent.length}: ${st.recent.filter(Boolean).length} bien${st.level < 3 ? ' (para subir: 8 de 10)' : ''}.</p>
      <button class="btn main big" id="vAgain">Otra sesión</button>
      <button class="btn" id="vBack">← Volver</button></div>`;
  $('vAgain').onclick = () => startSession(S.only);
  $('vBack').onclick = exitSession;
}
function exitSession(){
  if (V){ V.tok++; V.moveMode = null; V.onPick = null; }
  S = null; renderVision();
}

// =====================================================================
//  Vista
// =====================================================================
function renderVision(){
  if (S) return;   // si hay sesión en curso, se queda como estaba
  const st = vState(), r = st.recent.filter(Boolean).length;
  $('vPlay').hidden = true; $('vEnd').hidden = true; $('vLobby').hidden = false;
  $('vLobby').innerHTML = `<div class="kpis three">
      <div class="kpi"><b>${st.level}</b><span>Nivel</span></div>
      <div class="kpi"><b>${st.streak}</b><span>Racha</span></div>
      <div class="kpi"><b>${r}/${st.recent.length}</b><span>Últimos 10</span></div></div>
    <p class="muted small">Subes de nivel con 8 de 10 bien. Bajas si fallas 4 seguidas. Nivel ${st.level}: puzzles de ${LEVELS[st.level].sub.replace('Rating ', '')} y ${GHOST_N[st.level]} piezas en el fantasma.</p>
    <button class="btn main big" data-vs="mix">▶ Sesión de 10 (unos 5 min)</button>
    ${ORDER.map(k => { const s = st.kinds[k]; return `<div class="card lesson"><h3>${KINDS[k].icon} ${esc(KINDS[k].name)}</h3>
      <p>${esc(KINDS[k].sub)}</p><p class="small">Aciertos: <b>${s.ok} de ${s.n}</b></p>
      <button class="btn" data-vs="${k}">Practicar 5</button></div>`; }).join('')}`;
}
$('vLobby').addEventListener('click', e => { const b = e.target.closest('[data-vs]'); if (b) startSession(b.dataset.vs === 'mix' ? null : b.dataset.vs); });
$('vExit').onclick = exitSession;

VIEWS.vision = 'vision'; TITLES.vision = 'Visión'; RENDER.vision = renderVision;
if (window.__ajedrez) Object.defineProperties(window.__ajedrez, Object.getOwnPropertyDescriptors({
  vision: {attackers, pieceState, hangingOf, vState, record, GEN, get V(){ return V; }, get S(){ return S; }}
}));
})();
