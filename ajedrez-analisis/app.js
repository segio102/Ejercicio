'use strict';
// =====================================================================
//  Ajedrez con análisis — tablero en CSS Grid, reglas con chess.js,
//  análisis con Stockfish 10 (lib/stockfish.js) y bots con
//  Stockfish 17.1 Lite (lib/sf17/…), cada uno en su propio Web Worker.
// =====================================================================

const START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
const FILES = 'abcdefgh';
const GLYPH = {k:'♚', q:'♛', r:'♜', b:'♝', n:'♞', p:'♟'};
const $ = id => document.getElementById(id);
const boardEl = $('board');

// ---------- Tablero: se construye YA, sin esperar a nada ----------
let squares = {};     // 'e4' -> div
let flipped = false;  // true = negras abajo
function buildBoard(flip){
  flipped = flip;
  boardEl.innerHTML = '';
  squares = {};
  const ranks = flip ? [1,2,3,4,5,6,7,8] : [8,7,6,5,4,3,2,1];
  const files = flip ? [7,6,5,4,3,2,1,0] : [0,1,2,3,4,5,6,7];
  ranks.forEach((r, ri) => files.forEach((f, fi) => {
    const name = FILES[f] + r;
    const d = document.createElement('div');
    d.className = 'sq ' + ((f + r) % 2 ? 'l' : 'd');
    d.dataset.sq = name;
    if (ri === 7) d.insertAdjacentHTML('beforeend', `<span class="coord f">${FILES[f]}</span>`);
    if (fi === 0) d.insertAdjacentHTML('beforeend', `<span class="coord r">${r}</span>`);
    boardEl.appendChild(d);
    squares[name] = d;
  }));
}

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

buildBoard(false);
drawPieces(START_FEN);   // el tablero inicial existe aunque todo lo demás falle

// Si chess.js no cargó: mostramos el tablero de solo vista y avisamos.
if (typeof Chess !== 'function'){
  $('menu').hidden = true; $('play').hidden = false;
  $('status').textContent = 'No se pudo cargar chess.js · tablero de solo vista';
  $('status').className = 'check';
  $('engine').textContent = '';
  throw new Error('chess.js no disponible');
}

// =====================================================================
//  Bots (personajes originales; ratings y categorías pedidos)
// =====================================================================
const BOTS = [
  {id:'pepe',    name:'Pepe',       flag:'🇲🇽', rating:250,  color:'#e0a32e', cat:'Principiante', hi:'¡Hola! Todavía me confundo con cómo se mueve el caballo.', start:'¡Suerte! La vas a necesitar menos que yo.'},
  {id:'lia',     name:'Lía',        flag:'🇦🇷', rating:400,  color:'#e86a8f', cat:'Principiante', hi:'Me encanta sacar la dama rapidísimo. ¿Qué podría salir mal?', start:'¡Che, a jugar!'},
  {id:'kenji',   name:'Kenji',      flag:'🇯🇵', rating:700,  color:'#5aa9e6', cat:'Principiante', hi:'Ya me aprendí un par de trampas de apertura. Cuidado.', start:'Que gane el mejor. O sea, yo.'},
  {id:'carmen',  name:'Carmen',     flag:'🇪🇸', rating:1100, color:'#c0504d', cat:'Intermedio',   hi:'Juego los domingos en el parque. No me subestimes.', start:'Venga, a ver qué traes.'},
  {id:'olaf',    name:'Olaf',       flag:'🇳🇴', rating:1100, color:'#4f81bd', cat:'Intermedio',   hi:'Frío como un fiordo, pero de vez en cuando me resbalo.', start:'Tranquilo y sin prisa.'},
  {id:'bruno',   name:'Bruno',      flag:'🇧🇷', rating:1300, color:'#2e9e5b', cat:'Intermedio',   hi:'Ataque, ataque y más ataque. Así juego yo.', start:'¡Vamos con todo!'},
  {id:'valen',   name:'Valentina',  flag:'🇨🇴', rating:1500, color:'#9b59b6', cat:'Avanzada',     hi:'Me gustan las posiciones tranquilas… hasta que dejan de serlo.', start:'Muéstrame tu mejor apertura.'},
  {id:'ines',    name:'Inés',       flag:'🇵🇪', rating:1600, color:'#d35400', cat:'Avanzada',     hi:'Repaso aperturas en el camión de regreso a casa.', start:'Ya me sé la teoría de esto.'},
  {id:'walter',  name:'Walter',     flag:'🇺🇸', rating:1800, color:'#7f8c8d', cat:'Avanzada',     hi:'Si dejas una pieza colgando, me la como. Sin piedad.', start:'Nada personal, solo ajedrez.'},
  {id:'mei',     name:'Mei',        flag:'🇨🇳', rating:2000, color:'#16a085', cat:'Maestro',      hi:'Calculo cinco jugadas antes de saludarte.', start:'Hola. Ya calculé.'},
  {id:'nadia',   name:'Nadia',      flag:'🇺🇦', rating:2200, color:'#2c3e50', cat:'Maestro',      hi:'Los finales son lo mío. Cambia piezas bajo tu propio riesgo.', start:'Te veo en el final.'},
  {id:'fermin',  name:'Don Fermín', flag:'🇲🇽', rating:2300, color:'#8e5b2e', cat:'Maestro',      hi:'Llevo cuarenta años en esto, mijo. Siéntese.', start:'A ver, enséñeme qué sabe.'}
];
const CATS = ['Principiante', 'Intermedio', 'Avanzada', 'Maestro'];
const SAY = {
  check:  ['¡Jaque!', '¡Cuidado con tu rey!', 'Jaque. ¿Y ahora?', '¡Te tengo en la mira!'],
  lost:   ['¡Ay, mi pieza!', 'Eso dolió…', 'No vi eso venir.', 'Bien jugado, me la ganaste.'],
  win:    ['¡Gané! Buena partida.', '¡Jaque mate! Otra vez será.', 'Esta fue mía. ¿Revancha?'],
  lose:   ['¡Me ganaste! Bien jugado.', 'Felicidades, merecido.', 'Me rindo ante tu juego.'],
  draw:   ['Tablas. Nadie pierde.', 'Empate justo.', 'Ni tú ni yo. ¿Otra?']
};
// Fuerza por rating (lo pedido): depth, Skill Level, % de error a propósito, umbral de "razonable" en centipeones
function botConfig(r){
  if (r <= 250)  return {depth:1, skill:0, err:0.35, thr:600};
  if (r <= 400)  return {depth:2, skill:1, err:0.25, thr:450};
  if (r <= 700)  return {depth:3, skill:3, err:0.15, thr:300};
  if (r <= 1100) return {depth:5, skill:6, err:0.08, thr:200};
  if (r < 1320)  return {depth:7, skill:9, err:0, thr:0};
  // 1320 en adelante: fuerza real limitada por Elo
  const depth = r >= 2300 ? 15 : r >= 2200 ? 14 : r >= 2000 ? 13 : r >= 1800 ? 12 : r >= 1600 ? 11 : 10;
  return {depth, elo:r, err:0, thr:0};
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
const NAME = {p:'peón', n:'caballo', b:'alfil', r:'torre', q:'dama', k:'rey'};
const UN = {p:'un peón', n:'un caballo', b:'un alfil', r:'una torre', q:'la dama', k:'el rey'};
const LO = t => (t === 'r' || t === 'q') ? 'la' : 'lo';

// =====================================================================
//  Estado
// =====================================================================
const game = new Chess();
let plies = [];          // {san,from,to,color,piece,captured,promotion,flags,uci,by,fenBefore,fenAfter,cls,loss,best,evalAfter,isBest,why}
const evals = {};        // fen -> {cp (perspectiva blancas), best (uci), second (cp), nLegal, pv}
const moveEvals = {};    // fen|uci -> cp de la jugada hecha, medida en la búsqueda de la posición anterior
const moveReplies = {};  // fen|uci -> respuesta del rival según Stockfish (uci)
let summaryShown = false;
let selected = null, targets = [];
let mode = 'bot';        // 'bot' | 'free'
let bot = BOTS[0], colorChoice = 'w', playerColor = 'w';
let gameOverSaid = false;
// Menú, variantes, entrenador, puzzles y ajustes (los usa views.js)
let variant = 'normal', gameVariant = 'normal', startFen = START_FEN, gameId = null;
let sound = true, showAnalysis = true, boardColor = 'cafe', playerName = '';
let drawerOpen = false, puzzleLock = false;
const COACH = {id:'coach', name:'Profe Tomás', flag:'🧔', rating:800, color:'#3f7d4e', cat:'Entrenador',
  hi:'Pídeme una pista cuando quieras. Yo te explico; tú decides y tú mueves.', start:'Aquí se aprende. Si te atoras, pide pista.'};
const isCoach = () => mode === 'bot' && bot === COACH;
const hook = (name, ...a) => (typeof window[name] === 'function' ? window[name](...a) : undefined);
// Turno del bot por fases: 'player' (tú) → 'reading' (lees tu tarjeta) → 'waitAnalysis' → 'thinking' → 'showing' (1 s) → 'player'
let phase = 'player';
let speed = 'lenta', analyzeBot = false;
const READ_MS = {lenta:10500, normal:6000, rapida:2500};   // tiempo para leer tu tarjeta antes de que el bot piense
let readEnd = 0, readTotal = 0, skipRead = false, myPlyRef = null, hesitating = false;
const openCards = new Set();     // tarjetas que abriste a mano
const closedCards = new Set();   // tarjetas recientes que cerraste a mano
const MOVE_SAY = {
  normal: ['Mmm, a ver qué haces ahora.', '¿Y qué tal esto?', 'Ahí te va.', 'Creo que esta es buena.', 'Tu turno.', 'Interesante…'],
  shy:    ['Eh… creo que así se mueve.', '¿Así está bien?', 'Mmm… no estoy seguro, pero va.'],
  capture:['¡Me la llevo!', 'Gracias por el regalo.', 'Eso es mío ahora.'],
  check:  SAY.check
};

// ---------- Utilidades ----------
const toEs = san => san.replace(/[NBRQK]/g, c => ({N:'C', B:'A', R:'T', Q:'D', K:'R'})[c]);
const clamp = x => Math.max(-1000, Math.min(1000, x));
const winPct = cp => 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * cp)) - 1);
const cap1 = s => s.charAt(0).toUpperCase() + s.slice(1);
const pick = a => a[Math.floor(Math.random() * a.length)];
const other = c => c === 'w' ? 'b' : 'w';
const colorOf = ch => ch === ch.toUpperCase() ? 'w' : 'b';
function fmtEval(cp){
  if (Math.abs(cp) === 10000) return '#';
  if (Math.abs(cp) >= 9000) return (cp > 0 ? '+M' : '-M') + (10000 - Math.abs(cp));
  return (cp >= 0 ? '+' : '') + (cp / 100).toFixed(2);
}
function uciMove(fen, uci){
  if (!uci) return null;
  const g = new Chess(fen);
  const m = g.move({from:uci.slice(0, 2), to:uci.slice(2, 4), promotion:uci[4] || 'q'});
  return m ? {m, fen:g.fen()} : null;
}
function uciToSan(fen, uci){ const r = uciMove(fen, uci); return r ? toEs(r.m.san) : uci; }
function store(k, v){ try{ localStorage.setItem(k, JSON.stringify(v)); }catch(e){} }
function load(k){ try{ return JSON.parse(localStorage.getItem(k)); }catch(e){ return null; } }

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
let drag = null;

function select(sq){
  selected = sq;
  targets = sq ? game.moves({square:sq, verbose:true}) : [];
  render();
}
function canMoveNow(){
  if (game.game_over()) return false;
  if (mode === 'bot' && (game.turn() !== playerColor || phase !== 'player')) return false;
  if (mode === 'puzzle' && (puzzleLock || game.turn() !== playerColor)) return false;
  return true;
}
function ownPieceAt(sq){
  const p = game.get(sq);
  return p && p.color === game.turn() && canMoveNow();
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
  if (selected && targets.some(m => m.to === sq) && canMoveNow()){ tryMove(selected, sq); return; }
  if (!ownPieceAt(sq)){ select(null); return; }
  select(sq);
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
  if (!d.moved) return;
  const to = cancel ? null : squareAt(e.clientX, e.clientY);
  if (to && to !== d.from && targets.some(m => m.to === to) && canMoveNow()) tryMove(d.from, to);
  else select(null);                       // ilegal o fuera: la pieza regresa sola
}
boardEl.addEventListener('pointerup', e => endDrag(e, false));
boardEl.addEventListener('pointercancel', e => endDrag(e, true));
['touchstart', 'touchmove'].forEach(ev => boardEl.addEventListener(ev, e => e.preventDefault(), {passive:false}));

// Aplica una jugada (del jugador o del bot) y la manda a analizar
function applyMove(from, to, promotion, by){
  const fenBefore = game.fen();
  const move = game.move({from, to, promotion: promotion || 'q'});
  selected = null; targets = [];
  if (move === null){ render(); return null; }
  const ply = {san:move.san, from:move.from, to:move.to, color:move.color, piece:move.piece,
               captured:move.captured, promotion:move.promotion, flags:move.flags, by,
               fenBefore, fenAfter:game.fen(), cls:null,
               uci:move.from + move.to + (move.promotion || '')};
  plies.push(ply);
  if (mode !== 'puzzle'){
    enqueue(fenBefore);
    enqueueMove(fenBefore, ply.uci);
    enqueue(game.fen());
  }
  hook('sfx', ply, game);
  updateAll();
  return ply;
}

function tryMove(from, to){
  if (mode === 'puzzle'){ const pz = applyMove(from, to, 'q', 'player'); if (pz) hook('puzzleMove', pz); return; }
  hook('clearHint');
  const ply = applyMove(from, to, 'q', mode === 'bot' ? 'player' : null);
  if (!ply || mode !== 'bot') return;
  if (ply.captured && VAL[ply.captured] >= 3) say('lost');
  if (!game.game_over()) beginBotTurn(ply);
}

// =====================================================================
//  Motor de los bots: Stockfish 17.1 Lite (Worker local)
// =====================================================================
const BOT_ENGINE_URL = 'lib/sf17/stockfish-17.1-lite-single-03e3232.js';
let botEngine = null, botReady = false, botFailed = false;
let botToken = 0;         // invalida búsquedas viejas (deshacer, reiniciar, menú)
let botSearch = null;     // búsqueda en curso dentro del worker
let botPending = null;    // búsqueda esperando a que termine una vieja

function initBotEngine(){
  setTimeout(() => { if (!botReady){ botFailed = true; updateBotBar(); } }, ENGINE_TIMEOUT_MS);
  try{ botEngine = new Worker(BOT_ENGINE_URL); }
  catch(e){ botFailed = true; return; }
  botEngine.onerror = () => { if (!botReady){ botFailed = true; updateBotBar(); } };
  botEngine.onmessage = e => onBotLine(String(e.data));
  botEngine.postMessage('uci');
}

function onBotLine(line){
  if (line === 'uciok'){ botEngine.postMessage('isready'); return; }
  if (line === 'readyok' && !botReady){ botReady = true; botFailed = false; updateBotBar(); return; }
  const s = botSearch; if (!s) return;
  if (line.startsWith('info') && line.includes(' score ') && line.includes(' pv ')){
    const t = line.split(' ');
    const mpv = t.includes('multipv') ? +t[t.indexOf('multipv') + 1] : 1;
    const si = t.indexOf('score');
    let v = +t[si + 2];
    if (t[si + 1] === 'mate') v = (v > 0 ? 1 : -1) * (10000 - Math.abs(v));
    s.lines[mpv] = {cp:v, move:t[t.indexOf('pv') + 1]};   // perspectiva del bot
  } else if (line.startsWith('bestmove')){
    botSearch = null;
    if (s.token === botToken) finishBotSearch(s, line.split(' ')[1]);
    if (botPending){ const p = botPending; botPending = null; startBotSearch(p); }
  }
}

function startBotSearch(req){
  if (botSearch){ botPending = req; botEngine.postMessage('stop'); return; }
  const c = req.cfg;
  const send = x => botEngine.postMessage(x);
  if (c.elo){
    send('setoption name UCI_LimitStrength value true');
    send('setoption name UCI_Elo value ' + c.elo);
    send('setoption name Skill Level value 20');
    send('setoption name MultiPV value 1');
  } else {
    send('setoption name UCI_LimitStrength value false');
    send('setoption name Skill Level value ' + (req.errTurn ? 20 : c.skill));
    send('setoption name MultiPV value ' + (req.errTurn ? 40 : 1));
  }
  send('position fen ' + req.fen);
  send('go depth ' + c.depth);
  botSearch = {token:req.token, errTurn:req.errTurn, cfg:c, fen:req.fen, start:req.start, delay:req.delay, lines:{}};
}

// Jugada "mala a propósito": al azar entre las 10 peores de las razonables
function errorMove(s){
  const lines = Object.values(s.lines).filter(l => l.move).sort((a, b) => b.cp - a.cp);
  if (lines.length < 2) return null;
  const ok = lines.filter(l => l.cp >= lines[0].cp - s.cfg.thr);
  const pool = ok.slice(-10);
  return pool.length ? pick(pool).move : null;
}

function finishBotSearch(s, best){
  let uci = best;
  if (s.errTurn){ const e = errorMove(s); if (e) uci = e; }
  const wait = Math.max(0, s.delay - (performance.now() - s.start));
  setTimeout(() => playBotMove(s.token, s.fen, uci), wait);
}

function basicMove(){  // si Stockfish no carga: jugada simple (prefiere capturas)
  const ms = game.moves({verbose:true});
  const caps = ms.filter(m => m.captured).sort((a, b) => VAL[b.captured] - VAL[a.captured]);
  const m = caps.length && Math.random() < 0.7 ? caps[0] : pick(ms);
  return m.from + m.to + (m.promotion || '');
}

// Cuánto "piensa" cada bot: 1 a 2.5 s; los de menor nivel tardan más y a veces dudan
function thinkTime(){
  const t = 2500 - (bot.rating - 250) / 2050 * 1500;          // 250 → 2.5 s · 2300 → 1.0 s
  const jitter = bot.rating <= 400 ? 0.85 + Math.random() * 0.15 : 0.85 + Math.random() * 0.3;
  return Math.max(1000, Math.min(2500, t * jitter));
}

// a) Yo muevo → b) tablero bloqueado y mi tarjeta → c) espera de lectura o botón
function beginBotTurn(myPly){
  const token = ++botToken;
  myPlyRef = myPly;
  phase = 'reading';
  readTotal = showAnalysis ? READ_MS[speed] : 0;
  readEnd = performance.now() + readTotal;
  skipRead = false;
  updateTurnBar();
  const tick = () => {
    if (token !== botToken) return;
    if (drawerOpen && phase === 'reading') readEnd += 100;     // con el menú abierto el reloj de lectura se pausa
    if (phase === 'reading' && (skipRead || performance.now() >= readEnd)) phase = 'waitAnalysis';
    // Nunca se analiza mi jugada y mueve el bot al mismo tiempo: primero termina mi análisis
    if (phase === 'waitAnalysis' && (!myPlyRef || myPlyRef.cls || engineFailed || !showAnalysis)){ startThinking(token); return; }
    updateTurnBar();
    setTimeout(tick, 100);
  };
  tick();
}

// d) "X está pensando…" → e) mueve
function startThinking(token){
  if (token !== botToken || mode !== 'bot' || game.game_over() || game.turn() === playerColor) return;
  phase = 'thinking';
  hesitating = false;
  const fen = game.fen();
  const start = performance.now();
  const delay = thinkTime();
  if (bot.rating <= 400 && Math.random() < 0.5){              // a veces duda
    setTimeout(() => { if (token === botToken && phase === 'thinking'){ hesitating = true; say(null, pick(['Mmm…', 'Eh… espera…', 'No sé, no sé…'])); updateTurnBar(); } }, delay * 0.45);
  }
  updateTurnBar();
  const go = () => {
    if (token !== botToken) return;
    if (botReady){
      const cfg = botConfig(bot.rating);
      startBotSearch({token, fen, cfg, errTurn: cfg.err > 0 && Math.random() < cfg.err, start, delay});
    } else if (botFailed){
      setTimeout(() => playBotMove(token, fen, basicMove()), Math.max(0, delay - (performance.now() - start)));
    } else setTimeout(go, 250);
  };
  go();
}

function botLine(ply){
  if (game.in_checkmate()) return pick(SAY.win);
  if (game.in_check()) return pick(MOVE_SAY.check);
  if (ply.captured) return pick(MOVE_SAY.capture);
  return pick(bot.rating <= 400 && Math.random() < 0.5 ? MOVE_SAY.shy : MOVE_SAY.normal);
}

// e) mueve y se resaltan origen y destino 1 s → f) se desbloquea el tablero
function playBotMove(token, fen, uci){
  if (token !== botToken || game.fen() !== fen || !uci || uci === '(none)') return;
  phase = 'showing';
  const ply = applyMove(uci.slice(0, 2), uci.slice(2, 4), uci[4], 'bot');
  if (!ply){ phase = 'player'; updateTurnBar(); return; }
  ply.botSay = botLine(ply);
  if (!game.game_over()) say(null, ply.botSay);
  renderFeed();
  [ply.from, ply.to].forEach(sq => squares[sq] && squares[sq].classList.add('botmove'));
  updateTurnBar();
  setTimeout(() => {
    [ply.from, ply.to].forEach(sq => squares[sq] && squares[sq].classList.remove('botmove'));
    if (token !== botToken) return;
    phase = 'player';
    updateTurnBar(); updateStatus();
  }, 1000);
}

function cancelBot(){
  botToken++;
  phase = 'player';
  botPending = null;
  hesitating = false;
  if (botSearch && botEngine) botEngine.postMessage('stop');
  Object.values(squares).forEach(d => d.classList.remove('botmove'));
}

// Barra de turno: siempre dice quién mueve
function updateTurnBar(){
  hook('updateCoach');
  const bar = $('turnBar');
  bar.hidden = mode !== 'bot';
  $('status').hidden = mode === 'bot' && !game.game_over();
  if (mode !== 'bot') return;
  const ava = $('tbAva'), text = $('tbText'), sub = $('tbSub'), prog = $('tbProg'), skip = $('skipBtn');
  const botAva = () => { ava.textContent = bot.name[0]; ava.style.background = bot.color; };
  const meAva = () => { ava.textContent = playerName ? playerName[0].toUpperCase() : 'Tú'; ava.style.background = '#5d8a33'; };
  prog.style.visibility = 'hidden'; skip.hidden = true; sub.textContent = '';
  if (game.game_over()){
    bar.className = 'theirs'; botAva();
    text.textContent = 'Partida terminada'; sub.textContent = resultText();
    return;
  }
  if (game.turn() === playerColor && phase === 'player'){
    bar.className = 'mine'; meAva();
    text.textContent = 'Tu turno';
    sub.textContent = game.in_check() ? '¡Estás en jaque!' : `Juegas con ${sideName(playerColor).toLowerCase()}`;
    return;
  }
  bar.className = 'theirs'; botAva();
  if (phase === 'reading'){
    const left = Math.max(0, readEnd - performance.now());
    text.textContent = `Turno de ${bot.name}…`;
    sub.textContent = `Lee tu jugada · ${bot.name} piensa en ${Math.ceil(left / 1000)} s`;
    prog.style.visibility = 'visible';
    prog.firstElementChild.style.width = (100 - left / readTotal * 100) + '%';
    skip.hidden = false;
  } else if (phase === 'waitAnalysis'){
    text.textContent = `Turno de ${bot.name}…`;
    sub.textContent = 'Esperando a que termine el análisis de tu jugada…';
  } else if (phase === 'thinking'){
    text.textContent = hesitating ? `${bot.name} está dudando…` : `${bot.name} está pensando…`;
    sub.textContent = bot.rating <= 400 ? 'Se está tomando su tiempo' : bot.rating >= 2000 ? 'Ya casi lo tiene' : '';
  } else if (phase === 'showing'){
    const last = plies[plies.length - 1];
    text.textContent = `${bot.name} jugó ${last ? toEs(last.san) : ''}`;
  } else {
    text.textContent = `Turno de ${bot.name}…`;
  }
}
$('skipBtn').onclick = () => { skipRead = true; };

// ---------- Voz del bot ----------
function say(kind, text){
  if (mode !== 'bot') return;
  const el = $('bbSay');
  el.textContent = text || pick(SAY[kind] || MOVE_SAY.normal);
  el.classList.remove('pop'); void el.offsetWidth; el.classList.add('pop');
}
function updateBotBar(){
  if (mode !== 'bot') return;
  $('bbAva').textContent = bot.name[0];
  $('bbAva').style.background = bot.color;
  $('bbName').textContent = bot.name;
  $('bbFlag').textContent = bot.flag;
  $('bbRating').textContent = '(' + bot.rating + ')' + (botFailed && !botReady ? ' · modo básico' : '');
}

// =====================================================================
//  Stockfish de análisis (Web Worker local)
// =====================================================================
let engine = null, engineReady = false, engineFailed = false, queue = [], job = null;

function engineMsg(t){ $('engine').textContent = t; }

function engineUnavailable(){
  if (engineReady) return;
  engineFailed = true;
  engineMsg('⚠️ Análisis no disponible · puedes jugar normal');
  renderFeed(); renderHistory();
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
    if (engineFailed){ engineFailed = false; renderFeed(); renderHistory(); }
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
    const pv = t.slice(t.indexOf('pv') + 1);
    job.lines[mpv] = {cp: stmWhite ? v : -v, move: pv[0], pv, depth};
    if (mpv === 1 && !job.uci && job.fen === game.fen()) drawEvalBar(job.lines[1].cp);
    if (mpv === 1) engineMsg(`🔍 Analizando… profundidad ${depth}/${DEPTH}` + (queue.length ? ` · ${queue.length} en cola` : ''));
  } else if (line.startsWith('bestmove')){
    const done = job; job = null;
    if (!done.cancelled && done.lines[1] && done.uci){
      moveEvals[done.fen + '|' + done.uci] = done.lines[1].cp;
      moveReplies[done.fen + '|' + done.uci] = done.lines[1].pv[1] || null;
    } else if (!done.cancelled && done.lines[1]){
      evals[done.fen] = {
        cp: done.lines[1].cp,
        best: done.lines[1].move || line.split(' ')[1],
        second: done.lines[2] ? done.lines[2].cp : null,
        nLegal: new Chess(done.fen).moves().length,
        pv: done.lines[1].pv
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
  if (g.game_over()){
    let cp = 0;
    if (g.in_checkmate()) cp = g.turn() === 'w' ? -10000 : 10000;
    evals[fen] = {cp, best:null, second:null, nLegal:0, pv:[]};
    afterEval(); return;
  }
  queue.push(k); nextJob();
}

function nextJob(){
  if (!engineReady || job) return;
  if (!queue.length){ engineMsg('✅ Análisis al día · Stockfish profundidad ' + DEPTH); return; }
  // la posición actual va primero, para que la barra no se quede atrasada
  const cur = queue.indexOf(jobKey(game.fen()));
  const key = cur > 0 ? queue.splice(cur, 1)[0] : queue.shift();
  const [type, fen, uci] = key.split('|');
  if (type === 'M'){
    const e = evals[fen];
    if (e && e.best && e.best.slice(0, 4) === uci.slice(0, 4)){   // jugó la mejor
      moveEvals[fen + '|' + uci] = e.cp;
      moveReplies[fen + '|' + uci] = e.pv ? e.pv[1] || null : null;
      afterEval(); nextJob(); return;
    }
  }
  job = {key, fen, uci: type === 'M' ? uci : null, lines:{}, cancelled:false};
  engine.postMessage('position fen ' + fen);
  engine.postMessage('go depth ' + DEPTH + (job.uci ? ' searchmoves ' + job.uci : ''));
}

function pruneJobs(){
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
  p.isBest = isBest;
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

// =====================================================================
//  Pros y contras: solo hechos comprobados con chess.js + Stockfish
// =====================================================================
const KN = [[-2,-1],[-2,1],[-1,-2],[-1,2],[1,-2],[1,2],[2,-1],[2,1]];
const KG = [[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]];
const DIAG = [[-1,-1],[-1,1],[1,-1],[1,1]], ORTH = [[-1,0],[1,0],[0,-1],[0,1]];
const sqAt = (f, r) => (f >= 0 && f < 8 && r >= 1 && r <= 8) ? FILES[f] + r : null;

// Piezas de 'color' que atacan la casilla sq: [{sq, t}]
function attackersOf(map, sq, color){
  const f = FILES.indexOf(sq[0]), r = +sq[1], res = [];
  const mine = p => p && colorOf(p) === color;
  const pr = color === 'w' ? r - 1 : r + 1;
  for (const df of [-1, 1]){ const s = sqAt(f + df, pr); if (s && mine(map[s]) && map[s].toLowerCase() === 'p') res.push({sq:s, t:'p'}); }
  for (const [df, dr] of KN){ const s = sqAt(f + df, r + dr); if (s && mine(map[s]) && map[s].toLowerCase() === 'n') res.push({sq:s, t:'n'}); }
  for (const [df, dr] of KG){ const s = sqAt(f + df, r + dr); if (s && mine(map[s]) && map[s].toLowerCase() === 'k') res.push({sq:s, t:'k'}); }
  for (const [dirs, kinds] of [[DIAG, 'bq'], [ORTH, 'rq']]){
    for (const [df, dr] of dirs){
      let ff = f + df, rr = r + dr, s;
      while ((s = sqAt(ff, rr))){
        const p = map[s];
        if (p){ if (mine(p) && kinds.includes(p.toLowerCase())) res.push({sq:s, t:p.toLowerCase()}); break; }
        ff += df; rr += dr;
      }
    }
  }
  return res;
}
// Piezas de 'color' que el rival puede ganar: sin defensa, o atacadas por algo más barato
function hanging(map, color){
  const out = [];
  for (const sq in map){
    const ch = map[sq], t = ch.toLowerCase();
    if (colorOf(ch) !== color || t === 'k') continue;
    const atk = attackersOf(map, sq, other(color));
    if (!atk.length) continue;
    const def = attackersOf(map, sq, color);
    const minAtk = Math.min(...atk.map(a => VAL[a.t] || 100));
    if (!def.length || minAtk < VAL[t]) out.push({sq, t, undefended: !def.length});
  }
  return out;
}
function flipTurn(fen){ const a = fen.split(' '); a[1] = other(a[1]); a[3] = '-'; return a.join(' '); }
function mateMoves(fen){ const g = new Chess(); if (!g.load(fen)) return []; return g.moves({verbose:true}).filter(m => m.san.includes('#')); }
// ¿La pieza en 'from' (rival de 'color') clava una pieza de 'color' contra otra más valiosa?
function pinsSomething(map, from, color){
  const t = map[from].toLowerCase();
  const dirs = t === 'b' ? DIAG : t === 'r' ? ORTH : t === 'q' ? DIAG.concat(ORTH) : [];
  const f0 = FILES.indexOf(from[0]), r0 = +from[1];
  for (const [df, dr] of dirs){
    let ff = f0 + df, rr = r0 + dr, s, first = null;
    while ((s = sqAt(ff, rr))){
      const p = map[s];
      if (p){
        if (colorOf(p) !== color) break;
        if (!first) first = p.toLowerCase();
        else { const sec = p.toLowerCase(); if (sec === 'k' || VAL[sec] > VAL[first]) return {pinned:first, behind:sec}; break; }
      }
      ff += df; rr += dr;
    }
  }
  return null;
}

function explain(p){
  const key = p.fenBefore + '|' + p.uci;
  const A = evals[p.fenBefore], played = moveEvals[key];
  const s = p.color === 'w' ? 1 : -1;
  const me = p.color, them = other(p.color);
  const who = p.by === 'bot' ? 'tú' : (mode === 'bot' && p.by === 'player') ? bot.name : 'tu rival';
  const reply = uciMove(p.fenAfter, moveReplies[key]);
  const mapB = fenToMap(p.fenBefore), mapA = fenToMap(p.fenAfter);
  const fullmove = +p.fenBefore.split(' ')[5];
  const pros = [], cons = [];

  // ---------- Pros ----------
  if (p.san.includes('#')) pros.push('¡jaque mate!');
  if (p.captured){
    const recaptured = reply && reply.m.to === p.to;
    if (!recaptured && p.loss < 0.5) pros.push(`capturaste ${UN[p.captured]} gratis`);
    else if (VAL[p.captured] > VAL[p.piece] && p.loss < 0.5) pros.push(`ganaste material: cambias tu ${NAME[p.piece]} por su ${NAME[p.captured]}`);
  }
  if (p.flags.includes('k') || p.flags.includes('q')) pros.push('enrocaste: tu rey quedó seguro');
  if (p.piece === 'p' && ['d4','e4','d5','e5'].includes(p.to)) pros.push('controlas el centro con tu peón');
  const home = {w:{n:['b1','g1'], b:['c1','f1']}, b:{n:['b8','g8'], b:['c8','f8']}};
  if ((p.piece === 'n' || p.piece === 'b') && fullmove <= 12 && home[me][p.piece].includes(p.from)){
    pros.push(p.piece === 'n' && ['c3','f3','c6','f6'].includes(p.to) ? 'desarrollas un caballo hacia el centro' : `desarrollaste tu ${NAME[p.piece]}`);
  }
  if (p.san.includes('+') && !p.san.includes('#')) pros.push('das jaque');
  if (!p.san.includes('#')){
    const hits = Object.keys(mapA)
      .filter(sq => colorOf(mapA[sq]) === them && mapA[sq].toLowerCase() !== 'k' && attackersOf(mapA, sq, me).some(a => a.sq === p.to))
      .map(sq => ({sq, t:mapA[sq].toLowerCase(), def:attackersOf(mapA, sq, them).length}))
      .filter(x => VAL[x.t] > VAL[p.piece] || x.def === 0)
      .sort((a, b) => VAL[b.t] - VAL[a.t]);
    if (hits.length) pros.push(`atacas su ${NAME[hits[0].t]} de ${hits[0].sq}` + (hits[0].def ? '' : ', que no tiene defensa'));
  }
  if (!p.san.includes('+')){
    const threat = mateMoves(flipTurn(p.fenAfter));
    if (threat.length && !mateMoves(p.fenBefore).length) pros.push(`creas una amenaza de mate (${toEs(threat[0].san)})`);
  }
  if (p.isBest) pros.push('es la mejor jugada de Stockfish');

  // ---------- Contras ----------
  const mateAgainst = Math.abs(played) >= 9000 && Math.abs(played) < 10000 && (played > 0) !== (me === 'w');
  if (mateAgainst){
    const n = 10000 - Math.abs(played);
    cons.push(n === 1 ? `permites mate en la siguiente${reply ? ` (${toEs(reply.m.san)})` : ''}` : `permites mate en ${n}`);
  }
  const hangBefore = new Set(hanging(mapB, me).map(h => h.sq));
  const hangAfter = hanging(mapA, me).filter(h => !hangBefore.has(h.sq) || h.sq === p.to);
  const hit = reply && hangAfter.find(h => h.sq === reply.m.to);
  if (hit && p.loss >= 0.5 && !mateAgainst){
    cons.push(hit.undefended
      ? `dejas tu ${NAME[hit.t]} de ${hit.sq} sin defender y ${who} te ${LO(hit.t)} puede capturar gratis`
      : `tu ${NAME[hit.t]} de ${hit.sq} queda atacad${LO(hit.t) === 'la' ? 'a' : 'o'} por una pieza más barata y ${who} te ${LO(hit.t)} puede ganar`);
  } else if (reply && reply.m.captured && p.loss >= 0.8 && !mateAgainst){
    cons.push(`pierdes material: ${who} puede responder ${toEs(reply.m.san)} y ganar ${UN[reply.m.captured]}`);
  }
  if (p.piece === 'p' && p.loss >= 0.3){
    const k = Object.keys(mapA).find(sq => mapA[sq] === (me === 'w' ? 'K' : 'k'));
    const homeRank = me === 'w' ? '1' : '8';
    const kf = FILES.indexOf(k[0]), pf = FILES.indexOf(p.from[0]);
    if (k[1] === homeRank && (kf <= 2 || kf >= 6) && Math.abs(kf - pf) <= 1) cons.push('abriste la protección de tu rey');
  }
  if (fullmove <= 10 && !['p', 'k'].includes(p.piece) && !p.captured){
    const idx = plies.indexOf(p);
    const prev = plies.slice(0, idx).reverse().find(q => q.color === me);
    if (prev && prev.to === p.from && !attackersOf(mapB, p.from, them).length) cons.push('moviste la misma pieza dos veces en la apertura');
  }
  if (reply && !mateAgainst && p.loss >= 0.5){
    const mapR = fenToMap(reply.fen), rs = toEs(reply.m.san);
    const forked = Object.keys(mapR).filter(sq => colorOf(mapR[sq]) === me && (VAL[mapR[sq].toLowerCase()] >= 3 || mapR[sq].toLowerCase() === 'k')
      && attackersOf(mapR, sq, them).some(a => a.sq === reply.m.to));
    if (forked.length >= 2) cons.push(`permites una horquilla con ${rs}`);
    else if ('brq'.includes(reply.m.piece)){
      const pin = pinsSomething(mapR, reply.m.to, me);
      if (pin) cons.push(`permites una clavada con ${rs}: tu ${NAME[pin.pinned]} queda clavad${LO(pin.pinned) === 'la' ? 'a' : 'o'} contra tu ${NAME[pin.behind]}`);
    }
    if (reply.m.san.includes('+') && !reply.m.san.includes('#') && forked.length < 2) cons.push(`permites jaque con ${rs}`);
  }
  if (p.loss >= 1 && p.best) cons.push(`había una jugada mucho mejor: ${p.best}, porque ${bestReason(p, hit)}`);

  return p.by === 'bot' ? {pros: pros.map(thirdPerson), cons: cons.map(thirdPerson)} : {pros, cons};
}

// Pasa una frase de "tú" a "el bot" (para analizar también al bot)
function thirdPerson(t){
  const rules = [
    [/\bte (lo|la) puede (capturar|ganar)\b/g, 'se $1 puedes $2'], [/\btú puede responder\b/g, 'tú puedes responder'],
    [/\bdejas\b/g, 'deja'], [/\btu\b/g, 'su'], [/\bcapturaste\b/g, 'capturó'], [/\bganaste\b/g, 'ganó'],
    [/\bcambias\b/g, 'cambia'], [/\benrocaste\b/g, 'enrocó'], [/\bcontrolas\b/g, 'controla'],
    [/\bdesarrollaste\b/g, 'desarrolló'], [/\bdesarrollas\b/g, 'desarrolla'], [/\bdas\b/g, 'da'],
    [/\batacas\b/g, 'ataca'], [/\bcreas\b/g, 'crea'], [/\bpermites\b/g, 'permite'], [/\bpierdes\b/g, 'pierde'],
    [/\babriste\b/g, 'abrió'], [/\bmoviste\b/g, 'movió'], [/\bpara ti\b/g, 'para ' + bot.name], [/\bsu jugada\b/g, 'su jugada']
  ];
  return rules.reduce((x, [re, to]) => x.replace(re, to), t);
}

function bestReason(p, hit){
  const A = evals[p.fenBefore], played = moveEvals[p.fenBefore + '|' + p.uci];
  const s = p.color === 'w' ? 1 : -1;
  const r = uciMove(p.fenBefore, A.best);
  if (!r) return 'era más fuerte';
  if (r.m.san.includes('#')) return 'da jaque mate';
  if (Math.abs(A.cp) >= 9000 && s * A.cp > 0) return `lleva a mate en ${10000 - Math.abs(A.cp)}`;
  if (hit && r.m.from === hit.sq) return `pone a salvo tu ${NAME[hit.t]}`;
  if (r.m.captured) return `gana ${UN[r.m.captured]}`;
  if (r.m.flags.includes('k') || r.m.flags.includes('q')) return 'enroca y deja tu rey a salvo';
  if (r.m.san.includes('+')) return 'da jaque y te deja la iniciativa';
  return `deja la partida en ${fmtEval(s * A.cp)} para ti, y con tu jugada quedó en ${fmtEval(s * played)}`;
}

function afterEval(){
  let changed = false;
  for (const p of plies){
    if (!p.cls && evals[p.fenBefore] && moveEvals[p.fenBefore + '|' + p.uci] != null){
      p.cls = classify(p);
      p.why = explain(p);
      changed = true;
    }
  }
  const e = evals[game.fen()];
  if (e) drawEvalBar(e.cp);
  if (changed){ renderFeed(); renderHistory(); render(); }
  maybeSummary();
}

// =====================================================================
//  Interfaz
// =====================================================================
function markEvalStale(){
  if (evals[game.fen()]) return;
  $('evalBar').classList.add('stale');
  $('evalTxt').textContent = '…';
}
function drawEvalBar(cp){
  $('evalBar').classList.remove('stale');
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
const sideName = c => c === 'w' ? 'Blancas' : 'Negras';
function resultText(){
  if (game.in_checkmate()){
    const winner = other(game.turn());
    if (mode === 'bot') return winner === playerColor ? `¡Ganaste contra ${bot.name}!` : `${bot.name} te ganó`;
    return `Jaque mate · Ganan las ${sideName(winner)}`;
  }
  return 'Empate por ' + drawReason();
}

function updateStatus(){
  const el = $('status');
  el.className = '';
  if (game.in_checkmate()){ el.textContent = mode === 'bot' ? '¡Jaque mate! ' + resultText() : `¡Jaque mate! Ganan las ${sideName(other(game.turn()))}`; el.className = 'end'; }
  else if (game.game_over()){ el.textContent = 'Empate: ' + drawReason(); el.className = 'end'; }
  else if (mode === 'bot'){
    const mine = game.turn() === playerColor;
    el.textContent = (game.in_check() ? '¡Jaque! ' : '') + (mine ? 'Tu turno' : `Turno de ${bot.name}…`);
    if (game.in_check()) el.className = 'check';
  }
  else if (game.in_check()){ el.textContent = `¡Jaque! Turno: ${sideName(game.turn())}`; el.className = 'check'; }
  else el.textContent = `Turno: ${sideName(game.turn())}`;
}

const esc = t => String(t).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c]);
const moveNo = p => { const n = +p.fenBefore.split(' ')[5]; return p.color === 'w' ? `${n}.` : `${n}...`; };
const whoPlayed = p => mode !== 'bot' ? sideName(p.color) : p.by === 'player' ? 'Tú' : bot.name;

// Una tarjeta por jugada, la más nueva arriba. Las dos últimas abiertas; las viejas se abren tocándolas.
function renderFeed(){
  const feed = $('feed');
  if (!plies.length){
    feed.innerHTML = `<div class="card muted">${mode === 'bot' && playerColor === 'b' ? 'El bot abre la partida…' : 'Haz tu primera jugada: arrastra una pieza o tócala y luego toca la casilla.'}</div>`;
    return;
  }
  const n = plies.length;
  feed.innerHTML = plies.map((p, i) => ({p, i})).reverse().map(({p, i}) => {
    const recent = i >= n - 2;
    const open = (recent && !closedCards.has(i)) || openCards.has(i);
    return card(p, i, open);
  }).join('');
}

function card(p, i, open){
  const mine = mode === 'bot' ? p.by === 'player' : true;
  const isBot = mode === 'bot' && p.by === 'bot';
  const san = toEs(p.san);
  const c = p.cls ? CLS[p.cls] : null;
  const ava = isBot ? `<span class="ava sm" style="background:${bot.color}">${esc(bot.name[0])}</span>`
            : mode === 'bot' ? `<span class="ava sm" style="background:#5d8a33">${playerName ? esc(playerName[0].toUpperCase()) : 'Tú'}</span>`
            : `<span class="ava sm" style="background:${p.color === 'w' ? '#e8e6e3;color:#222' : '#111'}">${p.color === 'w' ? '♔' : '♚'}</span>`;
  const who = isBot ? `JUGADA DE ${esc(bot.name.toUpperCase())} ${bot.rating}` : mode === 'bot' ? (playerName ? `TU JUGADA, ${esc(playerName.toUpperCase())}` : 'TU JUGADA') : `JUGADA DE ${sideName(p.color).toUpperCase()}`;
  const tag = c ? `<span class="tag" style="background:${c.color}">${c.icon} ${c.label}</span>` : '';
  let body = '';
  if (isBot){
    body += `<div class="quote">“${esc(p.botSay || '…')}”</div>`;
    if (analyzeBot) body += analysis(p, false);
  } else body += analysis(p, true);
  return `<details class="mcard ${mine && !isBot ? 'mine' : 'bot'}" data-i="${i}"${open ? ' open' : ''}>
    <summary>${ava}<div class="hd"><div class="who">${who} - ${sideName(p.color)} - ${moveNo(p)} ${esc(san)}</div><div class="mv">${esc(san)} ${tag}</div></div><span class="chev">›</span></summary>
    <div class="bd">${body}</div></details>`;
}

function analysis(p, mine){
  if (!p.cls) return `<div class="muted">${engineFailed ? 'Análisis no disponible.' : 'Stockfish está revisando esta jugada…'}</div>`;
  const c = CLS[p.cls], s = p.color === 'w' ? 1 : -1;
  const forWhom = mode === 'bot' ? (mine ? 'para ti' : 'para ' + bot.name) : 'para ' + sideName(p.color);
  const w = p.why || {pros:[], cons:[]};
  const line = `${c.label} ${c.icon} - ` + [p.best ? `${p.best} era mejor.` : '', w.pros.length ? `Pro: ${w.pros[0]}.` : '', w.cons.length ? `Contra: ${w.cons[0]}.` : ''].filter(Boolean).join(' ');
  return `<span class="lbl" style="background:${c.color}">${c.icon} ${c.label}</span>
    <div class="ev">Evaluación ${forWhom}: ${fmtEval(s * evals[p.fenBefore].cp)} → ${fmtEval(s * p.evalAfter)}</div>
    <div class="line">${esc(line)}</div>
    ${w.pros.length ? `<div class="sub">PROS</div><ul class="pros">${w.pros.map(x => `<li>${esc(cap1(x))}</li>`).join('')}</ul>` : ''}
    ${w.cons.length ? `<div class="sub">CONTRAS</div><ul class="cons">${w.cons.map(x => `<li>${esc(cap1(x))}</li>`).join('')}</ul>` : ''}
    <div class="best">${p.best ? `Mejor era: ${esc(p.best)}` : '★ Hiciste la mejor jugada de Stockfish'.replace('Hiciste', mine ? 'Hiciste' : 'Hizo')}</div>`;
}

// Solo cuenta lo que TÚ abres o cierras (no el redibujado)
$('feed').addEventListener('click', e => {
  const sum = e.target.closest('summary'); if (!sum) return;
  const d = sum.parentElement, i = +d.dataset.i;
  setTimeout(() => {
    if (d.open){ openCards.add(i); closedCards.delete(i); } else { openCards.delete(i); closedCards.add(i); }
  }, 0);
});

// Historial: una fila por jugada, separado por quién la hizo. Tocar una fila abre su tarjeta.
function renderHistory(){
  const h = $('history');
  if (!plies.length){ h.innerHTML = '<span class="muted">Todavía no hay jugadas.</span>'; return; }
  h.innerHTML = plies.map((p, i) => {
    const c = p.cls ? CLS[p.cls] : null;
    const mine = mode === 'bot' ? p.by === 'player' : p.color === 'w';
    return `<div class="hrow ${mine ? 'mine' : 'bot'}" data-i="${i}"><span class="no">${moveNo(p)}</span><span class="pl">${esc(whoPlayed(p))}:</span><b>${esc(toEs(p.san))}</b>` +
      (c ? `<span class="tag" style="background:${c.color}">${c.icon} ${c.label}</span>` : engineFailed ? '' : '<span class="muted">…</span>') + '</div>';
  }).join('');
  h.scrollTop = h.scrollHeight;
}
$('history').addEventListener('click', e => {
  const row = e.target.closest('.hrow'); if (!row) return;
  const i = +row.dataset.i;
  openCards.add(i); closedCards.delete(i);
  renderFeed();
  const d = $('feed').querySelector(`details[data-i="${i}"]`);
  if (d){ d.scrollIntoView({behavior:'smooth', block:'center'}); d.classList.add('flash'); }
});

function sayGameOver(){
  if (gameOverSaid || mode !== 'bot' || !game.game_over()) return;
  gameOverSaid = true;
  if (game.in_checkmate()) say(other(game.turn()) === playerColor ? 'lose' : 'win');
  else say('draw');
}

function maybeSummary(){
  if (mode === 'puzzle') return;
  sayGameOver();
  if (!game.game_over() || !plies.length) return;
  hook('saveGame');                                   // se guarda al terminar y se actualiza cuando llega el análisis
  if (!engineFailed && plies.some(p => !p.cls)) return;
  $('sumBtn').hidden = false;
  if (!summaryShown){ summaryShown = true; setTimeout(showSummary, 900); }
}

// Conteo de etiquetas y precisión (fórmula tipo Lichess) por color
function gameStats(){
  const cnt = {w:{}, b:{}}, acc = {w:[], b:[]};
  for (const p of plies){
    if (!p.cls) continue;
    cnt[p.color][p.cls] = (cnt[p.color][p.cls] || 0) + 1;
    const s = p.color === 'w' ? 1 : -1;
    const wb = winPct(s * evals[p.fenBefore].cp), wa = winPct(s * moveEvals[p.fenBefore + '|' + p.uci]);
    const a = wa >= wb ? 100 : 103.1668 * Math.exp(-0.04354 * (wb - wa)) - 3.1669;
    acc[p.color].push(Math.max(0, Math.min(100, a)));
  }
  const mean = a => a.length ? a.reduce((x, y) => x + y, 0) / a.length : null;
  return {cnt, acc:{w:mean(acc.w), b:mean(acc.b)}};
}

function showSummary(){
  const {cnt, acc} = gameStats();
  const avg = a => a != null ? a.toFixed(1) + '%' : '–';
  const label = c => mode === 'bot' ? (c === playerColor ? 'Tú' : bot.name) + ` (${sideName(c)})` : 'Precisión ' + sideName(c).toLowerCase();
  $('accWName').textContent = label('w');
  $('accBName').textContent = label('b');
  $('accW').textContent = avg(acc.w);
  $('accB').textContent = avg(acc.b);
  $('sumTitle').textContent = mode === 'bot' ? resultText() : 'Resumen de la partida';
  $('sumRes').textContent = mode === 'bot' ? (game.in_checkmate() ? 'Por jaque mate' : 'Empate por ' + drawReason()) : resultText();
  $('sumTable').innerHTML = '<tr><td></td><td>⚪</td><td>⚫</td></tr>' +
    ORDER.map(k => `<tr><td><span class="tag" style="background:${CLS[k].color}">${CLS[k].icon}</span> ${CLS[k].label}</td><td>${cnt.w[k] || 0}</td><td>${cnt.b[k] || 0}</td></tr>`).join('');
  $('rematchBtn').hidden = mode !== 'bot';
  $('rematchBtn').textContent = `🔁 Revancha contra ${bot.name}`;
  $('modal').style.display = 'flex';
}

function updateAll(){
  render(); updateStatus(); updateTurnBar(); renderFeed(); renderHistory();
  const e = evals[game.fen()]; if (e) drawEvalBar(e.cp); else markEvalStale();
  maybeSummary();
}

// =====================================================================
//  Pantalla de selección
// =====================================================================
function renderBotList(){
  $('botList').innerHTML = CATS.map(cat => `<div class="cat">${cat}</div><div class="botRow">` +
    BOTS.filter(b => b.cat === cat).map(b => `<button class="botBtn${b === pickBot ? ' on' : ''}" data-id="${b.id}">
      <span class="ava" style="background:${b.color}">${b.name[0]}</span>
      <span class="nm">${b.name} ${b.flag}</span><span class="rt">${b.rating}</span></button>`).join('') + '</div>').join('');
}
function renderBotDetail(){
  const pb = pickBot === COACH ? lastBot : pickBot;
  $('bdAva').textContent = pb.name[0];
  $('bdAva').style.background = pb.color;
  $('bdName').textContent = pb.name;
  $('bdFlag').textContent = pb.flag;
  $('bdRating').textContent = `${pb.cat} · ${pb.rating}`;
  const b = $('bdSay'); b.textContent = pb.hi; b.classList.remove('pop'); void b.offsetWidth; b.classList.add('pop');
}
$('botList').addEventListener('click', e => {
  const btn = e.target.closest('.botBtn'); if (!btn) return;
  pickBot = lastBot = BOTS.find(b => b.id === btn.dataset.id);
  store('juego-ajedrez-bot', {bot:pickBot.id, color:colorChoice});
  renderBotList(); renderBotDetail();
});
$('colorPick').addEventListener('click', e => {
  const btn = e.target.closest('button'); if (!btn) return;
  colorChoice = btn.dataset.c;
  [...$('colorPick').children].forEach(b => b.classList.toggle('on', b === btn));
  store('juego-ajedrez-bot', {bot:lastBot.id, color:colorChoice});
});
// pickBot = el que eliges en Inicio; bot = contra quien juegas ahora (cambiar de pestaña no toca tu partida)
let pickBot = bot, lastBot = bot;
let homeTab = 'bot';          // 'bot' | 'coach' | 'free'
function setTab(t){
  homeTab = t;
  pickBot = t === 'coach' ? COACH : lastBot;
  $('tabBots').classList.toggle('on', t === 'bot');
  $('tabCoach').classList.toggle('on', t === 'coach');
  $('tabFree').classList.toggle('on', t === 'free');
  $('botsPane').hidden = t !== 'bot';
  $('coachPane').hidden = t !== 'coach';
  $('freePane').hidden = t !== 'free';
  $('sideOpts').hidden = t === 'free';
  renderBotList(); renderBotDetail();
}
$('tabBots').onclick = () => setTab('bot');
$('tabCoach').onclick = () => setTab('coach');
$('tabFree').onclick = () => setTab('free');

function newGame(fresh){
  cancelBot();
  if (mode === 'puzzle') mode = homeTab === 'free' ? 'free' : 'bot';
  if (fresh === true){ if (mode === 'bot') bot = pickBot; gameVariant = variant; }
  document.body.classList.remove('puz');
  $('task').hidden = true; puzzleLock = false;
  startFen = hook('variantStartFen', gameVariant) || START_FEN;
  game.load(startFen); plies = [];
  gameId = Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
  hook('clearHint'); summaryShown = false; gameOverSaid = false; selected = null; targets = [];
  openCards.clear(); closedCards.clear();
  $('sumBtn').hidden = true;
  $('modal').style.display = 'none';
  playerColor = mode === 'bot' ? (colorChoice === 'r' ? (Math.random() < 0.5 ? 'w' : 'b') : colorChoice) : 'w';
  buildBoard(mode === 'bot' && playerColor === 'b');
  $('botBar').hidden = mode !== 'bot';
  updateBotBar();
  pruneJobs(); enqueue(game.fen());
  drawEvalBar(evals[game.fen()] ? evals[game.fen()].cp : 0);
  updateAll();
  if (mode === 'bot'){
    say('start', bot.start);
    if (playerColor === 'b'){ const t = ++botToken; phase = 'waitAnalysis'; updateTurnBar(); setTimeout(() => startThinking(t), 1200); }
  }
}

$('playBtn').onclick = () => {
  mode = homeTab === 'free' ? 'free' : 'bot';
  hook('showView', 'play');
  newGame(true);
  window.scrollTo(0, 0);
};

// ---------- Botones de partida ----------
$('undoBtn').onclick = () => {
  if (!plies.length) return;
  if (mode === 'bot'){
    cancelBot();
    // regresa hasta antes de mi última jugada
    let undone = false;
    while (plies.length){
      const last = plies[plies.length - 1];
      game.undo(); plies.pop();
      if (last.by === 'player'){ undone = true; break; }
    }
    if (!undone && game.turn() !== playerColor){ /* el bot abrió la partida: que vuelva a mover */ }
  } else {
    game.undo(); plies.pop();
  }
  summaryShown = false; gameOverSaid = false; selected = null; targets = [];
  hook('unsaveGame'); hook('clearHint');
  [...openCards].forEach(i => { if (i >= plies.length) openCards.delete(i); });
  [...closedCards].forEach(i => { if (i >= plies.length) closedCards.delete(i); });
  $('sumBtn').hidden = true;
  $('modal').style.display = 'none';
  pruneJobs(); enqueue(game.fen());
  updateAll();
  if (mode === 'bot' && game.turn() !== playerColor){ const t = ++botToken; startThinking(t); }
};
$('resetBtn').onclick = () => newGame();
$('rematchBtn').onclick = () => newGame();
$('sumBtn').onclick = showSummary;
$('closeSum').onclick = () => { $('modal').style.display = 'none'; };

// ---------- Arranque ----------
$('speedPick').addEventListener('click', e => {
  const b = e.target.closest('button'); if (!b) return;
  speed = b.dataset.s;
  [...$('speedPick').children].forEach(x => x.classList.toggle('on', x === b));
  saveOpts();
});
$('analyzeBot').addEventListener('change', e => {
  analyzeBot = e.target.checked;
  saveOpts();
  renderFeed();
});
function saveOpts(){
  store('juego-ajedrez-opciones', {speed, analyzeBot, sound, showAnalysis, boardColor});
  hook('applyOpts');
}

(function restore(){
  const o = load('juego-ajedrez-opciones');
  if (o){
    if (READ_MS[o.speed]) speed = o.speed;
    analyzeBot = !!o.analyzeBot;
    if (o.sound === false) sound = false;
    if (o.showAnalysis === false) showAnalysis = false;
    if (['verde', 'cafe', 'azul'].includes(o.boardColor)) boardColor = o.boardColor;
  }
  const prof = load('juego-ajedrez-perfil');
  if (prof && typeof prof.name === 'string') playerName = prof.name.slice(0, 20);
  [...$('speedPick').children].forEach(x => x.classList.toggle('on', x.dataset.s === speed));
  $('analyzeBot').checked = analyzeBot;
  const saved = load('juego-ajedrez-bot');
  if (saved){
    bot = pickBot = lastBot = BOTS.find(b => b.id === saved.bot) || bot;
    if (['w', 'b', 'r'].includes(saved.color)) colorChoice = saved.color;
    [...$('colorPick').children].forEach(b => b.classList.toggle('on', b.dataset.c === colorChoice));
  }
})();
renderBotList(); renderBotDetail();
drawEvalBar(0);
updateAll();
// Motores al final: si tardan o fallan, el juego sigue
setTimeout(() => { initEngine(); enqueue(game.fen()); initBotEngine(); }, 0);

// Para pruebas desde la consola
window.__ajedrez = {
  game, get plies(){ return plies; }, evals, moveEvals, moveReplies, isSacrifice, tryMove, explain, botConfig,
  get bot(){ return bot; }, get mode(){ return mode; }, get playerColor(){ return playerColor; }, get botReady(){ return botReady; }, get phase(){ return phase; }, thirdPerson,
  get variant(){ return variant; }, get startFen(){ return startFen; }, get gameId(){ return gameId; }, gameStats
};
