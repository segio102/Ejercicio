'use strict';
// =====================================================================
//  Ajedrez con análisis — tablero en CSS Grid, reglas con chess.js,
//  análisis con Stockfish en un Web Worker local (lib/stockfish.js).
// =====================================================================

const START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
const FILES = 'abcdefgh';
const GLYPH = {k:'♚', q:'♛', r:'♜', b:'♝', n:'♞', p:'♟'};
const $ = id => document.getElementById(id);
const boardEl = $('board');

// ---------- Tablero: se construye YA, sin esperar a nada ----------
const squares = {};   // 'e4' -> div
(function buildBoard(){
  for (let r = 8; r >= 1; r--){
    for (let f = 0; f < 8; f++){
      const name = FILES[f] + r;
      const d = document.createElement('div');
      d.className = 'sq ' + ((f + r) % 2 ? 'l' : 'd');
      d.dataset.sq = name;
      if (r === 1) d.insertAdjacentHTML('beforeend', `<span class="coord f">${FILES[f]}</span>`);
      if (f === 0) d.insertAdjacentHTML('beforeend', `<span class="coord r">${r}</span>`);
      boardEl.appendChild(d);
      squares[name] = d;
    }
  }
})();

// FEN -> {e4:'P', ...}  (no necesita chess.js)
function fenToMap(fen){
  const map = {}, rows = fen.split(' ')[0].split('/');
  rows.forEach((row, i) => {
    let f = 0;
    for (const ch of row){
      if (/\d/.test(ch)) f += +ch;
      else { map[FILES[f] + (8 - i)] = ch; f++; }
    }
  });
  return map;
}

function drawPieces(fen){
  const map = fenToMap(fen);
  for (const name in squares){
    const d = squares[name];
    const old = d.querySelector('.pc'); if (old) old.remove();
    const p = map[name];
    if (p){
      const white = p === p.toUpperCase();
      d.insertAdjacentHTML('afterbegin', `<span class="pc ${white ? 'w' : 'b'}">${GLYPH[p.toLowerCase()]}︎</span>`);
    }
  }
}

drawPieces(START_FEN);   // el tablero inicial se ve aunque todo lo demás falle

// Si chess.js no cargó, nos quedamos con el tablero dibujado y avisamos.
if (typeof Chess !== 'function'){
  $('status').textContent = 'No se pudo cargar chess.js · tablero de solo vista';
  $('status').className = 'check';
  $('engine').textContent = '';
  throw new Error('chess.js no disponible');
}

// =====================================================================
//  Configuración de la revisión
// =====================================================================
const DEPTH = 15;
const ENGINE_TIMEOUT_MS = 5000;
const CLS = {
  brillante:  {label:'Brillante',    icon:'!!', color:'#1baca6'},
  genial:     {label:'Genial',       icon:'!',  color:'#5c8bb0'},
  mejor:      {label:'Mejor',        icon:'★',  color:'#81b64c'},
  excelente:  {label:'Excelente',    icon:'👍', color:'#96bc4b'},
  buena:      {label:'Buena',        icon:'✓',  color:'#77915f'},
  inexactitud:{label:'Inexactitud',  icon:'?!', color:'#e6b12e'},
  error:      {label:'Error',        icon:'?',  color:'#e58f2a'},
  grave:      {label:'Error grave',  icon:'??', color:'#ca3431'}
};
const ORDER = ['brillante','genial','mejor','excelente','buena','inexactitud','error','grave'];
const VAL = {p:1, n:3, b:3, r:5, q:9, k:0};

// =====================================================================
//  Estado
// =====================================================================
const game = new Chess();
let plies = [];          // {san,from,to,color,piece,captured,promotion,uci,fenBefore,fenAfter,cls,loss,best,evalAfter}
const evals = {};        // fen -> {cp (perspectiva blancas), best (uci), second (cp), nLegal}
const moveEvals = {};    // fen|uci -> cp de la jugada hecha, medida en la búsqueda de la posición anterior
let summaryShown = false;
let selected = null;     // casilla seleccionada
let targets = [];        // jugadas legales desde 'selected'

// ---------- Utilidades ----------
const toEs = san => san.replace(/[NBRQK]/g, c => ({N:'C', B:'A', R:'T', Q:'D', K:'R'})[c]);
const clamp = x => Math.max(-1000, Math.min(1000, x));
const winPct = cp => 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * cp)) - 1);
function fmtEval(cp){
  if (Math.abs(cp) === 10000) return '#';
  if (Math.abs(cp) >= 9000) return (cp > 0 ? '+M' : '-M') + (10000 - Math.abs(cp));
  return (cp >= 0 ? '+' : '') + (cp / 100).toFixed(2);
}
function uciToSan(fen, uci){
  if (!uci) return null;
  const g = new Chess(fen);
  const m = g.move({from:uci.slice(0, 2), to:uci.slice(2, 4), promotion:uci[4] || 'q'});
  return m ? toEs(m.san) : uci;
}

// =====================================================================
//  Dibujo del tablero
// =====================================================================
function render(){
  drawPieces(game.fen());
  const last = plies[plies.length - 1];
  let checkSq = null;
  if (game.in_check()){
    const king = game.turn() === 'w' ? 'K' : 'k';
    const map = fenToMap(game.fen());
    checkSq = Object.keys(map).find(s => map[s] === king);
  }
  for (const name in squares){
    const d = squares[name];
    d.classList.toggle('last', !!last && (name === last.from || name === last.to));
    d.classList.toggle('sel', name === selected);
    d.classList.toggle('chk', name === checkSq);
    const t = targets.find(m => m.to === name);
    d.classList.toggle('move', !!t && !t.captured);
    d.classList.toggle('cap', !!t && !!t.captured);
    const b = d.querySelector('.badge'); if (b) b.remove();
  }
  if (last && last.cls){
    const c = CLS[last.cls];
    squares[last.to].insertAdjacentHTML('beforeend', `<div class="badge" style="background:${c.color}">${c.icon}</div>`);
  }
}

// =====================================================================
//  Interacción: arrastrar (mouse y dedo) o tocar origen + destino
// =====================================================================
const dragEl = document.createElement('span');
dragEl.id = 'drag';
document.body.appendChild(dragEl);
let drag = null;   // {from, pointerId, moved}

function select(sq){
  selected = sq;
  targets = sq ? game.moves({square:sq, verbose:true}) : [];
  render();
}
function ownPieceAt(sq){
  const p = game.get(sq);
  return p && p.color === game.turn() && !game.game_over();
}
function squareAt(x, y){
  const el = document.elementFromPoint(x, y);
  const sq = el && el.closest && el.closest('.sq');
  return sq ? sq.dataset.sq : null;
}

boardEl.addEventListener('pointerdown', e => {
  const sqEl = e.target.closest('.sq'); if (!sqEl) return;
  const sq = sqEl.dataset.sq;
  e.preventDefault();
  // ¿Es destino de la pieza ya seleccionada? (modo tocar-tocar)
  if (selected && targets.some(m => m.to === sq)){ tryMove(selected, sq); return; }
  if (!ownPieceAt(sq)){ select(null); return; }
  select(sq);
  // Empieza arrastre
  const pc = sqEl.querySelector('.pc');
  drag = {from:sq, pointerId:e.pointerId, moved:false, x:e.clientX, y:e.clientY};
  dragEl.className = pc.className;
  dragEl.textContent = pc.textContent;
  dragEl.style.fontSize = getComputedStyle(pc).fontSize;
  boardEl.setPointerCapture(e.pointerId);
});

boardEl.addEventListener('pointermove', e => {
  if (!drag || e.pointerId !== drag.pointerId) return;
  e.preventDefault();
  if (!drag.moved && Math.hypot(e.clientX - drag.x, e.clientY - drag.y) < 6) return;
  if (!drag.moved){
    drag.moved = true;
    dragEl.style.display = 'block';
    const pc = squares[drag.from].querySelector('.pc'); if (pc) pc.classList.add('ghost');
  }
  dragEl.style.left = e.clientX + 'px';
  dragEl.style.top = e.clientY + 'px';
});

function endDrag(e, cancel){
  if (!drag || e.pointerId !== drag.pointerId) return;
  const d = drag; drag = null;
  dragEl.style.display = 'none';
  if (!d.moved) return;                   // fue un toque: queda seleccionada
  const to = cancel ? null : squareAt(e.clientX, e.clientY);
  if (to && to !== d.from && targets.some(m => m.to === to)) tryMove(d.from, to);
  else select(null);                      // ilegal o fuera: la pieza regresa sola
}
boardEl.addEventListener('pointerup', e => endDrag(e, false));
boardEl.addEventListener('pointercancel', e => endDrag(e, true));
// En celular, que arrastrar no mueva la página
['touchstart', 'touchmove'].forEach(ev => boardEl.addEventListener(ev, e => e.preventDefault(), {passive:false}));

function tryMove(from, to){
  const fenBefore = game.fen();
  const move = game.move({from, to, promotion:'q'});   // chess.js valida; coronación automática a dama
  selected = null; targets = [];
  if (move === null){ render(); return; }
  const ply = {san:move.san, from:move.from, to:move.to, color:move.color, piece:move.piece,
               captured:move.captured, promotion:move.promotion, fenBefore, fenAfter:game.fen(), cls:null,
               uci:move.from + move.to + (move.promotion || '')};
  plies.push(ply);
  enqueue(fenBefore);
  enqueueMove(fenBefore, ply.uci);
  enqueue(game.fen());
  updateAll();
}

// =====================================================================
//  Stockfish (Web Worker local)
// =====================================================================
let engine = null, engineReady = false, engineFailed = false, queue = [], job = null;

function engineMsg(t){ $('engine').textContent = t; }

function engineUnavailable(){
  if (engineReady) return;
  engineFailed = true;
  engineMsg('⚠️ Análisis no disponible · puedes jugar normal');
  renderReview(); renderHistory();
}

function initEngine(){
  setTimeout(engineUnavailable, ENGINE_TIMEOUT_MS);
  try{ engine = new Worker('lib/stockfish.js'); }
  catch(e){ engineUnavailable(); return; }
  engine.onerror = engineUnavailable;
  engine.onmessage = e => onEngineLine(String(e.data));
  engine.postMessage('uci');
}

function onEngineLine(line){
  if (line === 'uciok'){
    engine.postMessage('setoption name MultiPV value 2');
    engine.postMessage('isready');
    return;
  }
  if (line === 'readyok' && !engineReady){
    engineReady = true;
    if (engineFailed){ engineFailed = false; renderReview(); renderHistory(); }
    nextJob(); return;
  }
  if (!job) return;
  if (line.startsWith('info') && line.includes(' score ') && line.includes(' pv ')){
    const t = line.split(' ');
    const depth = +t[t.indexOf('depth') + 1];
    const mpv = t.includes('multipv') ? +t[t.indexOf('multipv') + 1] : 1;
    const si = t.indexOf('score');
    let v = +t[si + 2];
    if (t[si + 1] === 'mate') v = (v > 0 ? 1 : -1) * (10000 - Math.abs(v));
    const stmWhite = job.fen.split(' ')[1] === 'w';
    job.lines[mpv] = {cp: stmWhite ? v : -v, move: t[t.indexOf('pv') + 1], depth};
    if (mpv === 1 && !job.uci && job.fen === game.fen()) drawEvalBar(job.lines[1].cp);
    if (mpv === 1) engineMsg(`🔍 Analizando… profundidad ${depth}/${DEPTH}` + (queue.length ? ` · ${queue.length} en cola` : ''));
  } else if (line.startsWith('bestmove')){
    const done = job; job = null;
    if (!done.cancelled && done.lines[1] && done.uci){
      moveEvals[done.fen + '|' + done.uci] = done.lines[1].cp;
    } else if (!done.cancelled && done.lines[1]){
      evals[done.fen] = {
        cp: done.lines[1].cp,
        best: done.lines[1].move || line.split(' ')[1],
        second: done.lines[2] ? done.lines[2].cp : null,
        nLegal: new Chess(done.fen).moves().length
      };
    }
    afterEval();
    nextJob();
  }
}

const jobKey = (fen, uci) => uci ? 'M|' + fen + '|' + uci : 'P|' + fen;

function enqueueMove(fen, uci){
  const k = jobKey(fen, uci);
  if (moveEvals[fen + '|' + uci] != null || queue.includes(k) || (job && job.key === k && !job.cancelled)) return;
  queue.push(k); nextJob();
}

function enqueue(fen){
  const k = jobKey(fen);
  if (evals[fen] || queue.includes(k) || (job && job.key === k && !job.cancelled)) return;
  const g = new Chess(fen);
  if (g.game_over()){            // posición final: no hace falta motor
    let cp = 0;
    if (g.in_checkmate()) cp = g.turn() === 'w' ? -10000 : 10000;
    evals[fen] = {cp, best:null, second:null, nLegal:0};
    afterEval(); return;
  }
  queue.push(k); nextJob();
}

function nextJob(){
  if (!engineReady || job) return;
  if (!queue.length){ engineMsg('✅ Análisis al día · Stockfish profundidad ' + DEPTH); return; }
  const key = queue.shift();
  const [type, fen, uci] = key.split('|');
  if (type === 'M'){
    const e = evals[fen];
    if (e && e.best && e.best.slice(0, 4) === uci.slice(0, 4)){   // jugó la mejor: misma evaluación
      moveEvals[fen + '|' + uci] = e.cp; afterEval(); nextJob(); return;
    }
  }
  job = {key, fen, uci: type === 'M' ? uci : null, lines:{}, cancelled:false};
  engine.postMessage('position fen ' + fen);
  engine.postMessage('go depth ' + DEPTH + (job.uci ? ' searchmoves ' + job.uci : ''));
}

function pruneJobs(){   // tras deshacer / reiniciar
  const needed = new Set([jobKey(game.fen()), ...plies.flatMap(p => [jobKey(p.fenBefore), jobKey(p.fenAfter), jobKey(p.fenBefore, p.uci)])]);
  queue = queue.filter(k => needed.has(k));
  if (job && !needed.has(job.key)){ job.cancelled = true; engine.postMessage('stop'); }
}

// =====================================================================
//  Clasificación
// =====================================================================
function isSacrifice(p){
  if (p.piece === 'p' || p.piece === 'k') return false;
  const g = new Chess(p.fenAfter);
  const caps = g.moves({verbose:true}).filter(m => m.to === p.to);
  if (!caps.length) return false;
  caps.sort((a, b) => VAL[a.piece] - VAL[b.piece]);
  const c = caps[0];
  g.move(c);
  const canRecapture = g.moves({verbose:true}).some(m => m.to === p.to);
  const given = VAL[p.piece] - (canRecapture ? VAL[c.piece] : 0);
  const won = p.captured ? VAL[p.captured] : 0;
  return given > won;
}

function classify(p){
  const A = evals[p.fenBefore], played = moveEvals[p.fenBefore + '|' + p.uci];
  const s = p.color === 'w' ? 1 : -1;
  const before = s * clamp(A.cp), after = s * clamp(played);
  const loss = Math.max(0, before - after) / 100;
  const isBest = !!A.best && A.best.slice(0, 4) === p.from + p.to;
  p.loss = loss;
  p.best = isBest ? null : uciToSan(p.fenBefore, A.best);
  p.evalAfter = played;

  if ((isBest || loss <= 0.10) && isSacrifice(p) && after >= 0) return 'brillante';
  if (isBest && A.nLegal > 1){
    const second = A.second != null ? s * clamp(A.second) : null;
    const onlyMove = second != null && before - second >= 150 && before > -150;
    const hardSpot = before <= -100;
    if (onlyMove || hardSpot) return 'genial';
  }
  if (isBest) return 'mejor';
  if (loss <= 0.20) return 'excelente';
  if (loss <= 0.50) return 'buena';
  if (loss <= 1.00) return 'inexactitud';
  if (loss <= 2.00) return 'error';
  return 'grave';
}

function afterEval(){
  let changed = false;
  for (const p of plies){
    if (!p.cls && evals[p.fenBefore] && moveEvals[p.fenBefore + '|' + p.uci] != null){ p.cls = classify(p); changed = true; }
  }
  const e = evals[game.fen()];
  if (e) drawEvalBar(e.cp);
  if (changed){ renderReview(); renderHistory(); render(); }
  maybeSummary();
}

// =====================================================================
//  Interfaz
// =====================================================================
function drawEvalBar(cp){
  const pct = Math.max(2, Math.min(98, winPct(clamp(cp))));
  $('evalWhite').style.width = pct + '%';
  const t = $('evalTxt');
  t.textContent = fmtEval(cp);
  if (cp >= 0){ t.style.left = '8px'; t.style.right = ''; t.style.color = '#222'; }
  else { t.style.right = '8px'; t.style.left = ''; t.style.color = '#eee'; }
}

function drawReason(){
  if (game.in_stalemate()) return 'rey ahogado';
  if (game.in_threefold_repetition()) return 'triple repetición';
  if (game.insufficient_material()) return 'material insuficiente';
  return 'regla de 50 movimientos';
}
function resultText(){
  if (game.in_checkmate()) return `Jaque mate · Ganan las ${game.turn() === 'w' ? 'Negras' : 'Blancas'}`;
  return 'Empate por ' + drawReason();
}

function updateStatus(){
  const el = $('status');
  const turno = game.turn() === 'w' ? 'Blancas' : 'Negras';
  el.className = '';
  if (game.in_checkmate()){ el.textContent = `¡Jaque mate! Ganan las ${game.turn() === 'w' ? 'Negras' : 'Blancas'}`; el.className = 'end'; }
  else if (game.in_draw() || game.in_stalemate() || game.in_threefold_repetition()){ el.textContent = 'Empate: ' + drawReason(); el.className = 'end'; }
  else if (game.in_check()){ el.textContent = `¡Jaque! Turno: ${turno}`; el.className = 'check'; }
  else el.textContent = `Turno: ${turno}`;
}

function renderReview(){
  const p = plies[plies.length - 1];
  const icon = $('revIcon'), title = $('revTitle'), sub = $('revSub');
  icon.style.background = '#3a3835';
  if (!p){ icon.textContent = '♟'; title.textContent = 'Haz tu primera jugada'; sub.textContent = 'Arrastra una pieza o tócala y luego toca la casilla.'; return; }
  const san = toEs(p.san);
  if (!p.cls && engineFailed){ icon.textContent = '♟'; title.textContent = `Jugaste ${san}`; sub.textContent = 'Análisis no disponible.'; return; }
  if (!p.cls){ icon.textContent = '…'; title.textContent = `${san} · analizando`; sub.textContent = 'Esperando a Stockfish…'; return; }
  const c = CLS[p.cls];
  icon.style.background = c.color; icon.textContent = c.icon;
  title.innerHTML = `${san} es <span style="color:${c.color}">${c.label}</span>`;
  const mateAgainst = Math.abs(p.evalAfter) >= 9000 && (p.evalAfter > 0) !== (p.color === 'w');
  sub.textContent = (p.best ? `Mejor jugada era: ${p.best} · ` : '') + `Evaluación: ${fmtEval(p.evalAfter)}` +
    (mateAgainst ? ' · ¡permite mate!' : p.loss > 0.005 ? ` · pierdes ${p.loss.toFixed(2)}` : '');
}

function renderHistory(){
  const h = $('history');
  if (!plies.length){ h.innerHTML = '<span class="muted full">Todavía no hay jugadas.</span>'; return; }
  let html = '';
  for (let i = 0; i < plies.length; i += 2){
    html += `<span class="n">${i / 2 + 1}.</span>` + cell(plies[i]) + (plies[i + 1] ? cell(plies[i + 1]) : '<span></span>');
  }
  h.innerHTML = html;
  h.scrollTop = h.scrollHeight;
}
function cell(p){
  const c = p.cls ? CLS[p.cls] : null;
  return `<span class="mv"><b>${toEs(p.san)}</b>` +
    (c ? `<span class="tag" style="background:${c.color}">${c.icon} ${c.label}</span>` : engineFailed ? '' : '<span class="muted">…</span>') + '</span>';
}

function maybeSummary(){
  if (!game.game_over() || !plies.length || plies.some(p => !p.cls)) return;
  $('sumBtn').hidden = false;
  if (!summaryShown){ summaryShown = true; setTimeout(showSummary, 700); }
}

function showSummary(){
  const cnt = {w:{}, b:{}}, acc = {w:[], b:[]};
  for (const p of plies){
    cnt[p.color][p.cls] = (cnt[p.color][p.cls] || 0) + 1;
    const s = p.color === 'w' ? 1 : -1;
    const wb = winPct(s * evals[p.fenBefore].cp), wa = winPct(s * moveEvals[p.fenBefore + '|' + p.uci]);
    const a = wa >= wb ? 100 : 103.1668 * Math.exp(-0.04354 * (wb - wa)) - 3.1669;
    acc[p.color].push(Math.max(0, Math.min(100, a)));
  }
  const avg = a => a.length ? (a.reduce((x, y) => x + y, 0) / a.length).toFixed(1) + '%' : '–';
  $('accW').textContent = avg(acc.w);
  $('accB').textContent = avg(acc.b);
  $('sumRes').textContent = resultText();
  $('sumTable').innerHTML = '<tr><td></td><td>⚪</td><td>⚫</td></tr>' +
    ORDER.map(k => `<tr><td><span class="tag" style="background:${CLS[k].color}">${CLS[k].icon}</span> ${CLS[k].label}</td><td>${cnt.w[k] || 0}</td><td>${cnt.b[k] || 0}</td></tr>`).join('');
  $('modal').style.display = 'flex';
}

function updateAll(){
  render(); updateStatus(); renderReview(); renderHistory();
  const e = evals[game.fen()]; if (e) drawEvalBar(e.cp);
  maybeSummary();
}

// ---------- Botones ----------
$('undoBtn').onclick = () => {
  if (!game.undo()) return;
  plies.pop(); summaryShown = false; selected = null; targets = [];
  $('sumBtn').hidden = true;
  pruneJobs(); enqueue(game.fen());
  updateAll();
};
$('resetBtn').onclick = () => {
  game.reset(); plies = []; summaryShown = false; selected = null; targets = [];
  $('sumBtn').hidden = true;
  $('modal').style.display = 'none';
  pruneJobs(); enqueue(game.fen());
  drawEvalBar(evals[game.fen()] ? evals[game.fen()].cp : 0);
  updateAll();
};
$('sumBtn').onclick = showSummary;
$('closeSum').onclick = () => { $('modal').style.display = 'none'; };

// ---------- Arranque ----------
drawEvalBar(0);
updateAll();
// Stockfish al final: si tarda o falla, el juego sigue
setTimeout(() => { initEngine(); enqueue(game.fen()); }, 0);

// Para pruebas desde la consola
window.__ajedrez = {game, plies, evals, moveEvals, isSacrifice, tryMove};
