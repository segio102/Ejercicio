'use strict';
// =====================================================================
//  Mi Ajedrez · menú lateral y vistas (una sola página, sin recargar).
//  Usa el estado de app.js (game, plies, bot, mode…) sin reiniciarlo:
//  abrir o cerrar el menú no toca la partida.
// =====================================================================
const REC_KEY = 'juego-ajedrez-partidas', PUZ_KEY = 'juego-ajedrez-puzzles', VAR_KEY = 'juego-ajedrez-variante';
const VIEWS = {home:'menu', play:'play', stats:'stats', history:'history-view', game:'game-view', variants:'variants',
               settings:'settings', profile:'profile', puzzles:'puzzles', learn:'learn', daily:'daily'};
const TITLES = {menu:'Jugar', play:'Partida', stats:'Estadísticas', 'history-view':'Historial', 'game-view':'Partida guardada',
                variants:'Variantes', settings:'Ajustes', profile:'Mi perfil', puzzles:'Puzzles', learn:'Aprender', daily:'Diario'};
let currentView = 'menu';

// ---------- Navegación ----------
function showView(name){
  const id = VIEWS[name] || name;
  document.querySelectorAll('.app > .view').forEach(s => { s.hidden = s.id !== id; });
  currentView = id;
  $('viewTitle').textContent = TITLES[id] || '';
  const r = RENDER[id]; if (r) r();
  document.querySelectorAll('.dIco[data-go]').forEach(b => {
    const g = b.dataset.go;
    b.classList.toggle('on', (g === 'home' && ['menu', 'play', 'stats', 'history-view', 'game-view', 'variants', 'settings', 'profile'].includes(id)) || VIEWS[g] === id);
  });
  window.scrollTo(0, 0);
}

function go(t, el){
  closeDrawer();
  if (t === 'home' || t === 'bots'){ setTab('bot'); showView('home'); }
  else if (t === 'coach'){ setTab('coach'); showView('home'); }
  else if (t === 'search'){ showView('history'); setTimeout(() => $('histSearch').focus(), 50); }
  else if (t === 'game'){ openRecord(el.dataset.id); }
  else showView(t);
}
document.addEventListener('click', e => {
  const b = e.target.closest('[data-go]');
  if (!b || b.disabled) return;
  go(b.dataset.go, b);
});

// ---------- Menú lateral ----------
function openDrawer(){
  drawerOpen = true;
  renderDrawer();
  $('drawer').classList.add('on'); $('scrim').classList.add('on');
  $('drawer').setAttribute('aria-hidden', 'false');
}
function closeDrawer(){
  drawerOpen = false;
  $('drawer').classList.remove('on'); $('scrim').classList.remove('on');
  $('drawer').setAttribute('aria-hidden', 'true');
}
$('hamb').onclick = openDrawer;
$('menuBtn').onclick = openDrawer;
$('dClose').onclick = closeDrawer;
$('scrim').onclick = closeDrawer;
document.addEventListener('keydown', e => { if (e.key === 'Escape' && drawerOpen) closeDrawer(); });

function renderDrawer(){
  const active = (gameId || mode === 'puzzle') && currentView !== 'play';
  $('dContinue').hidden = !active;
  if (active){
    $('dContSub').textContent = mode === 'puzzle' ? (task ? task.list[task.idx].title : 'Puzzle')
      : (mode === 'bot' ? `vs ${bot.name}` : '2 jugadores') + ` · ${plies.length} jugadas` + (game.game_over() ? ' · terminada' : '');
  }
  const recs = loadRecs();
  const last = recs[0];
  $('dLast').innerHTML = last
    ? `<div data-go="game" data-id="${esc(last.id)}"><b>${esc(recTitle(last))}</b><br><span class="${resClass(last)}">${esc(resText(last))}</span> · ${esc(fmtDate(last.date))}${last.accuracy != null ? ' · ' + last.accuracy.toFixed(0) + '%' : ''}</div>`
    : '<span class="muted">Todavía no terminas ninguna partida.</span>';
}

// =====================================================================
//  Partidas guardadas (localStorage)
// =====================================================================
function loadRecs(){ const r = load(REC_KEY); return Array.isArray(r) ? r : []; }
function saveRecs(r){ store(REC_KEY, r.slice(0, 200)); }

function saveGame(){
  if (!gameId || mode === 'puzzle' || !plies.length || !game.game_over()) return;
  const {cnt, acc} = gameStats();
  let result;
  if (game.in_checkmate()){
    const winner = other(game.turn());
    result = mode === 'bot' ? (winner === playerColor ? 'win' : 'loss') : winner;
  } else result = 'draw';
  const recs = loadRecs().filter(r => r.id !== gameId);
  const old = loadRecs().find(r => r.id === gameId);
  recs.unshift({
    id: gameId, date: old ? old.date : Date.now(), mode, coach: isCoach(), variant: gameVariant,
    botId: mode === 'bot' ? bot.id : null, botName: mode === 'bot' ? bot.name : '2 jugadores',
    botColor: mode === 'bot' ? bot.color : '#555', rating: mode === 'bot' ? bot.rating : null,
    playerColor: mode === 'bot' ? playerColor : 'w', result,
    reason: game.in_checkmate() ? 'jaque mate' : drawReason(),
    accuracy: mode === 'bot' ? acc[playerColor] : null, accW: acc.w, accB: acc.b,
    counts: mode === 'bot' ? cnt[playerColor] : null, cntW: cnt.w, cntB: cnt.b,
    analyzed: plies.every(p => p.cls),
    plies: plies.map(p => ({san: p.san, color: p.color, by: p.by, cls: p.cls || null, n: +p.fenBefore.split(' ')[5]}))
  });
  recs.sort((a, b) => b.date - a.date);
  saveRecs(recs);
}
// Si deshaces después del final, la partida deja de estar terminada
function unsaveGame(){
  if (!gameId || game.game_over()) return;
  const recs = loadRecs();
  if (recs.some(r => r.id === gameId)) saveRecs(recs.filter(r => r.id !== gameId));
}

const VARIANTS = {
  normal: {name:'Normal', icon:'♟', desc:'El ajedrez de siempre, con enroque y todo.'},
  '960':  {name:'Ajedrez 960', icon:'🎲', desc:'Las piezas de atrás salen en un orden al azar (alfiles en colores distintos y el rey entre las torres). En esta versión no hay enroque.'},
  peones: {name:'Solo peones', icon:'♙', desc:'Cada lado empieza con su rey y 8 peones. Corona primero y da mate.'}
};
const recTitle = r => r.mode === 'bot' ? `vs ${r.botName}${r.rating ? ' (' + r.rating + ')' : ''}` : '2 jugadores';
function resText(r){
  if (r.result === 'win') return 'Ganaste';
  if (r.result === 'loss') return 'Perdiste';
  if (r.result === 'draw') return 'Tablas';
  return 'Ganan ' + sideName(r.result).toLowerCase();
}
const resClass = r => r.result === 'win' ? 'res-w' : r.result === 'loss' ? 'res-l' : 'res-d';
const fmtDate = t => new Date(t).toLocaleDateString('es-MX', {day:'numeric', month:'short', year:'numeric'}) + ' ' +
                     new Date(t).toLocaleTimeString('es-MX', {hour:'2-digit', minute:'2-digit'});

// =====================================================================
//  Estadísticas (solo partidas contra bots y entrenador)
// =====================================================================
function renderStats(){
  const R = loadRecs().filter(r => r.mode === 'bot');
  const el = $('statsBody');
  if (!R.length){
    el.innerHTML = `<div class="card">Todavía no hay partidas terminadas contra bots. Juega una y aquí verás tus números.</div>
      <button class="btn main big" data-go="bots">🤖 Jugar contra un bot</button>`;
    return;
  }
  const W = R.filter(r => r.result === 'win').length, L = R.filter(r => r.result === 'loss').length, D = R.length - W - L;
  const accs = R.filter(r => r.accuracy != null);
  const avg = accs.length ? accs.reduce((s, r) => s + r.accuracy, 0) / accs.length : null;
  const tot = {};
  R.forEach(r => Object.entries(r.counts || {}).forEach(([k, v]) => { tot[k] = (tot[k] || 0) + v; }));
  const pct = x => (x / R.length * 100).toFixed(1);
  const maxCls = Math.max(1, ...ORDER.map(k => tot[k] || 0));
  const last10 = accs.slice(0, 10).reverse();
  const byBot = {};
  R.forEach(r => { const b = byBot[r.botName] || (byBot[r.botName] = {n:0, w:0, color:r.botColor, rating:r.rating}); b.n++; if (r.result === 'win') b.w++; });
  el.innerHTML = `
    <div class="kpis">
      <div class="kpi"><b>${R.length}</b><span>Jugadas</span></div>
      <div class="kpi"><b class="res-w">${W}</b><span>Ganadas</span></div>
      <div class="kpi"><b class="res-l">${L}</b><span>Perdidas</span></div>
      <div class="kpi"><b>${D}</b><span>Tablas</span></div>
    </div>
    <div class="card">
      <div class="secT">Resultados</div>
      <div class="stack">
        <i style="width:${pct(W)}%;background:#81b64c">${W ? Math.round(pct(W)) + '%' : ''}</i>
        <i style="width:${pct(D)}%;background:#9a958c">${D ? Math.round(pct(D)) + '%' : ''}</i>
        <i style="width:${pct(L)}%;background:#ca3431;color:#fff">${L ? Math.round(pct(L)) + '%' : ''}</i>
      </div>
      <div class="legend"><span style="--c:#81b64c">Ganadas</span><span style="--c:#9a958c">Tablas</span><span style="--c:#ca3431">Perdidas</span></div>
    </div>
    <div class="card">
      <div class="secT">Precisión promedio</div>
      <div class="bigNum">${avg != null ? avg.toFixed(1) + '%' : '–'}</div>
      ${last10.length ? `<div class="muted small">Tus últimas ${last10.length} partidas</div>
      <div class="vbars">${last10.map(r => `<div><span>${r.accuracy.toFixed(0)}</span><i style="height:${Math.max(2, r.accuracy)}%"></i></div>`).join('')}</div>` : ''}
    </div>
    <div class="kpis three">
      <div class="kpi"><b style="color:${CLS.brillante.color}">${tot.brillante || 0}</b><span>!! Brillantes</span></div>
      <div class="kpi"><b style="color:${CLS.genial.color}">${tot.genial || 0}</b><span>! Geniales</span></div>
      <div class="kpi"><b style="color:${CLS.grave.color}">${tot.grave || 0}</b><span>?? Errores graves</span></div>
    </div>
    <div class="card">
      <div class="secT">Todas tus jugadas por etiqueta</div>
      <div class="hbars">${ORDER.map(k => `<div class="hbar"><span>${CLS[k].icon} ${CLS[k].label}</span><div class="tr"><i style="width:${(tot[k] || 0) / maxCls * 100}%;background:${CLS[k].color}"></i></div><b>${tot[k] || 0}</b></div>`).join('')}</div>
    </div>
    <div class="card">
      <div class="secT">Por rival (ganadas / jugadas)</div>
      <div class="hbars">${Object.entries(byBot).sort((a, b) => a[1].rating - b[1].rating).map(([n, b]) =>
        `<div class="hbar"><span>${esc(n)} ${b.rating}</span><div class="tr"><i style="width:${b.w / b.n * 100}%;background:${b.color}"></i></div><b>${b.w}/${b.n}</b></div>`).join('')}</div>
    </div>`;
}

// =====================================================================
//  Historial
// =====================================================================
function renderHistoryList(){
  const q = $('histSearch').value.trim().toLowerCase();
  const recs = loadRecs();
  const shown = recs.filter(r => !q || [recTitle(r), resText(r), VARIANTS[r.variant] ? VARIANTS[r.variant].name : '', fmtDate(r.date), r.coach ? 'entrenador' : '']
    .join(' ').toLowerCase().includes(q));
  $('histClear').hidden = !recs.length;
  if (!recs.length){ $('histList').innerHTML = '<div class="card muted">Todavía no hay partidas guardadas. Se guardan solas al terminar.</div>'; return; }
  if (!shown.length){ $('histList').innerHTML = '<div class="card muted">Nada coincide con tu búsqueda.</div>'; return; }
  $('histList').innerHTML = shown.map(r => `
    <button class="grow ${r.result === 'win' ? 'win' : r.result === 'loss' ? 'loss' : 'draw'}" data-go="game" data-id="${esc(r.id)}">
      <span class="ava sm" style="background:${esc(r.botColor || '#555')}">${esc((r.botName || '?')[0])}</span>
      <span class="gi"><span class="gt">${esc(recTitle(r))}</span><br>
        <span class="gs">${esc(fmtDate(r.date))} · ${esc(VARIANTS[r.variant] ? VARIANTS[r.variant].name : 'Normal')} · ${r.plies.length} jugadas</span></span>
      <span class="ga"><span class="${resClass(r)}">${esc(resText(r))}</span><br><span class="gs">${r.accuracy != null ? r.accuracy.toFixed(1) + '%' : r.mode === 'bot' ? '–' : ''}</span></span>
    </button>`).join('');
}
$('histSearch').addEventListener('input', renderHistoryList);

let clearArmed = null;
$('histClear').onclick = () => {
  const b = $('histClear');
  if (!clearArmed){
    b.textContent = '¿Seguro? Toca otra vez para borrar todo';
    clearArmed = setTimeout(() => { clearArmed = null; b.textContent = '🗑️ Borrar historial'; }, 3500);
    return;
  }
  clearTimeout(clearArmed); clearArmed = null;
  saveRecs([]);
  b.textContent = '🗑️ Borrar historial';
  renderHistoryList();
};

function openRecord(id){
  const r = loadRecs().find(x => x.id === id);
  if (!r){ showView('history'); return; }
  showView('game');
  const who = p => r.mode === 'bot' ? (p.by === 'player' ? 'Tú' : r.botName) : sideName(p.color);
  const tag = c => c ? `<span class="tag" style="background:${CLS[c].color}">${CLS[c].icon} ${CLS[c].label}</span>` : '<span class="muted">sin análisis</span>';
  const accLine = r.mode === 'bot'
    ? `Tu precisión: <b>${r.accuracy != null ? r.accuracy.toFixed(1) + '%' : '–'}</b>`
    : `Precisión blancas <b>${r.accW != null ? r.accW.toFixed(1) + '%' : '–'}</b> · negras <b>${r.accB != null ? r.accB.toFixed(1) + '%' : '–'}</b>`;
  $('gameDetail').innerHTML = `
    <div class="card">
      <div class="gt" style="font-size:19px;font-weight:900">${esc(recTitle(r))}${r.coach ? ' · entrenador' : ''}</div>
      <div class="${resClass(r)}" style="font-weight:800;font-size:17px">${esc(resText(r))} <span class="muted">por ${esc(r.reason)}</span></div>
      <div class="muted small">${esc(fmtDate(r.date))} · ${esc(VARIANTS[r.variant] ? VARIANTS[r.variant].name : 'Normal')}${r.mode === 'bot' ? ' · jugaste con ' + sideName(r.playerColor).toLowerCase() : ''}</div>
      <div style="margin-top:6px">${accLine}</div>
    </div>
    <div class="card"><div class="secT">Jugadas</div><div class="gmoves">${r.plies.map(p =>
      `<div class="hrow ${(r.mode === 'bot' ? p.by === 'player' : p.color === 'w') ? 'mine' : 'bot'}"><span class="no">${p.n}.${p.color === 'b' ? '..' : ''}</span><span class="pl">${esc(who(p))}:</span><b>${esc(toEs(p.san))}</b>${tag(p.cls)}</div>`).join('')}</div></div>`;
}

// =====================================================================
//  Variantes
// =====================================================================
function fen960(){
  const r = Array(8).fill(null);
  const free = () => r.map((x, i) => x ? null : i).filter(x => x !== null);
  const put = (c, arr) => { r[arr[Math.floor(Math.random() * arr.length)]] = c; };
  put('b', [0, 2, 4, 6]); put('b', [1, 3, 5, 7]);
  put('q', free()); put('n', free()); put('n', free());
  const f = free(); r[f[0]] = 'r'; r[f[1]] = 'k'; r[f[2]] = 'r';     // rey entre las torres
  const back = r.join('');
  return `${back}/pppppppp/8/8/8/8/PPPPPPPP/${back.toUpperCase()} w - - 0 1`;
}
function variantStartFen(v){
  if (v === '960') return fen960();
  if (v === 'peones') return '4k3/pppppppp/8/8/8/8/PPPPPPPP/4K3 w - - 0 1';
  return START_FEN;
}
function renderVariants(){
  $('variantList').innerHTML = Object.entries(VARIANTS).map(([k, v]) =>
    `<button class="card varCard${k === variant ? ' on' : ''}" data-v="${k}"><span class="vi">${v.icon}</span><span><b>${v.name}</b><br><span class="small">${v.desc}</span></span></button>`).join('');
  const pb = pickBot === COACH ? COACH : lastBot;
  $('varBot').textContent = `Jugar contra ${pb.name}`;
  $('variantName').textContent = VARIANTS[variant].name;
}
$('variantList').addEventListener('click', e => {
  const b = e.target.closest('[data-v]'); if (!b) return;
  variant = b.dataset.v; store(VAR_KEY, variant);
  renderVariants();
});
$('varBot').onclick = () => { if (homeTab === 'free') setTab('bot'); $('playBtn').click(); };
$('varFree').onclick = () => { setTab('free'); $('playBtn').click(); };

// =====================================================================
//  Entrenador: pista antes de mover (nunca mueve por ti)
// =====================================================================
let hintTimer = null;
function updateCoach(){
  const box = $('coachBox');
  box.hidden = !isCoach();
  if (!isCoach()) return;
  $('hintBtn').disabled = !(game.turn() === playerColor && phase === 'player' && !game.game_over());
}
function clearHint(){
  clearTimeout(hintTimer);
  Object.values(squares).forEach(d => d.classList.remove('hint'));
  if ($('hintText')){ $('hintText').textContent = 'Pídeme una pista antes de mover.'; $('hintText').classList.add('muted'); }
}
function askHint(){
  if (!isCoach() || !canMoveNow()) return;
  const fen = game.fen(), e = evals[fen];
  if (!e || !e.best){
    if (engineFailed){ $('hintText').textContent = 'Sin Stockfish no puedo darte una pista confiable.'; return; }
    $('hintText').textContent = 'Déjame ver bien la posición…';
    enqueue(fen);
    clearTimeout(hintTimer);
    hintTimer = setTimeout(() => { if (game.fen() === fen) askHint(); }, 400);
    return;
  }
  const r = uciMove(fen, e.best); if (!r) return;
  const m = r.m;
  const p = {san:m.san, from:m.from, to:m.to, color:m.color, piece:m.piece, captured:m.captured, promotion:m.promotion,
             flags:m.flags, uci:e.best, by:'player', fenBefore:fen, fenAfter:r.fen, loss:0, isBest:true, best:null};
  const key = fen + '|' + e.best;
  if (moveEvals[key] == null){ moveEvals[key] = e.cp; moveReplies[key] = e.pv ? e.pv[1] || null : null; }
  const w = explain(p);
  const pros = w.pros.filter(x => !x.includes('mejor jugada de Stockfish'));
  const s = playerColor === 'w' ? 1 : -1;
  const why = pros.length ? pros.map(cap1).join('; ') : `Deja la partida en ${fmtEval(s * e.cp)} para ti`;
  const hi = playerName ? `${esc(playerName)}, juega` : 'Juega';
  $('hintText').classList.remove('muted');
  $('hintText').innerHTML = `${hi} <b>${esc(toEs(m.san))}</b>. ¿Por qué? ${esc(why)}.`;
  Object.values(squares).forEach(d => d.classList.remove('hint'));
  [m.from, m.to].forEach(q => squares[q] && squares[q].classList.add('hint'));
}
$('hintBtn').onclick = askHint;

// =====================================================================
//  Puzzles, lecciones y diario (mismo tablero; cada solución se comprueba con chess.js)
// =====================================================================
const isMate = p => p.san.includes('#');
const PUZZLES = [
  ['6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1', 'Mate del pasillo'],
  ['r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4', 'El mate del pastor'],
  ['rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2', 'Mate del loco (negras)'],
  ['6rk/6pp/8/6N1/8/8/8/6K1 w - - 0 1', 'Mate ahogado con caballo'],
  ['7k/8/6K1/8/8/8/8/Q7 w - - 0 1', 'Dama y rey'],
  ['r5k1/5ppp/8/8/8/8/5PPP/6K1 b - - 0 1', 'Pasillo (negras)'],
  ['6k1/5p1p/6pQ/8/8/2B5/8/6K1 w - - 0 1', 'Dama y alfil'],
  ['r1bq1rk1/pppp1ppp/2n5/4p1N1/2B1n2Q/8/PPPP1PPP/RNB1K2R w KQ - 0 1', 'Ataque en h7'],
  ['k7/8/1K6/8/8/8/8/7R w - - 0 1', 'Torre en la esquina'],
  ['6k1/5ppp/8/8/8/8/1q3PPP/6K1 b - - 0 1', 'La dama en la primera'],
  ['3k4/R7/3K4/8/8/8/8/8 w - - 0 1', 'Torre y rey'],
  ['4r1k1/5ppp/8/8/8/8/5PPP/6K1 b - - 0 1', 'Torre al fondo'],
  ['6k1/5p1p/5Bp1/8/8/8/8/3Q2K1 w - - 0 1', 'Dama y alfil en f6'],
  ['1k1r4/ppp5/8/8/8/8/5PPP/3R2K1 w - - 0 1', 'Cambia y mata'],
  ['4k3/8/4K3/8/8/8/8/7R w - - 0 1', 'Mate de torre'],
  ['r5k1/8/8/8/8/8/1r6/6K1 b - - 0 1', 'Las dos torres']
].map(([fen, title], i) => ({id:'p' + i, fen, title, text:`${fen.split(' ')[1] === 'w' ? 'Juegan blancas' : 'Juegan negras'}: da jaque mate en una jugada.`,
  goal:isMate, ok:'¡Jaque mate!'}));

const LESSONS = [
  {id:'l0', fen:'4k3/8/8/8/8/8/8/4K2R w K - 0 1', title:'El enroque', learn:'El rey se mueve dos casillas hacia la torre y la torre salta al otro lado. Solo si ninguno se ha movido, no hay piezas en medio y el rey no está en jaque ni pasa por casillas atacadas.',
   text:'Enroca corto: arrastra el rey dos casillas a la derecha (a g1).', goal:p => p.flags.includes('k') || p.flags.includes('q'), ok:'¡Enrocaste! Tu rey queda a salvo en la esquina.'},
  {id:'l1', fen:'4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 2', title:'Captura al paso', learn:'Si un peón rival avanza dos casillas y queda junto al tuyo, en la jugada siguiente puedes capturarlo como si hubiera avanzado una.',
   text:'El peón negro acaba de jugar d7-d5. Captúralo al paso con tu peón de e5 (a d6).', goal:p => p.flags.includes('e'), ok:'¡Eso es captura al paso!'},
  {id:'l2', fen:'7k/P7/8/8/8/8/8/4K3 w - - 0 1', title:'Coronar', learn:'Un peón que llega a la última fila se convierte en otra pieza. Casi siempre conviene la dama (aquí se elige sola).',
   text:'Lleva tu peón a a8 y corónalo.', goal:p => p.flags.includes('p'), ok:'¡Coronaste una dama!'},
  {id:'l3', fen:'4k3/8/8/8/8/8/8/R3K3 w - - 0 1', title:'Dar jaque', learn:'Jaque es atacar al rey rival. Tu rival está obligado a salir del jaque en su siguiente jugada.',
   text:'Da jaque al rey negro con tu torre.', goal:p => p.san.includes('+') || p.san.includes('#'), ok:'¡Jaque! El rey negro tiene que moverse.'},
  {id:'l4', fen:'6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1', title:'Mate del pasillo', learn:'Cuando el rey está encerrado por sus propios peones, una torre o dama en la última fila puede dar mate.',
   text:'Da jaque mate con la torre.', goal:isMate, ok:'¡Jaque mate! Los peones encerraron a su propio rey.'}
];

// Puzzles reales de la base de Lichess (database.lichess.org, licencia CC0), validados con chess.js.
// Cada archivo es un nivel y solo se descarga cuando lo eliges.
const LEVELS = [
  {id:'basicos', name:'Básicos', sub:'16 mates en 1', list:PUZZLES},
  {id:'n1', name:'Nivel 1', sub:'Rating 600–1000', file:'puzzles/n1.json'},
  {id:'n2', name:'Nivel 2', sub:'Rating 1000–1400', file:'puzzles/n2.json'},
  {id:'n3', name:'Nivel 3', sub:'Rating 1400–1800', file:'puzzles/n3.json'}
];
const LVL_KEY = 'juego-ajedrez-nivel', PAGE = 60;
let puzLevel = LEVELS.find(l => l.id === localStorage.getItem(LVL_KEY)) || LEVELS[0], puzPage = 0;
function liTask(p){
  const side = p.fen.split(' ')[1] === 'w' ? 'blancas' : 'negras', mine = Math.ceil(p.solucion.length / 2);
  return {id:'li_' + p.id, fen:p.fen, sol:p.solucion, rating:p.rating, title:p.titulo, lichess:p.id, temas:p.temas,
    text:`Juegan ${side} · rating ${p.rating}. ` + (mine > 1 ? `Encuentra la secuencia: ${mine} jugadas tuyas.` : 'Encuentra la mejor jugada.'),
    ok:'¡Resuelto!'};
}
function levelList(lv){
  if (lv.list) return Promise.resolve(lv.list);
  if (!lv.loading) lv.loading = fetch(lv.file).then(r => { if (!r.ok) throw new Error(r.status); return r.json(); })
    .then(a => (lv.list = a.map(liTask)))
    .catch(e => { lv.loading = null; throw e; });
  return lv.loading;
}

let task = null, taskToken = 0, session = null, taskBack = 'puzzles';
function puzState(){ const s = load(PUZ_KEY) || {}; s.solved = s.solved || {}; s.daily = s.daily || {}; return s; }
const todayKey = () => { const d = new Date(); return `${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`; };
const dailyPuzzle = () => PUZZLES[Math.floor((Date.now() - new Date().getTimezoneOffset() * 60000) / 86400000) % PUZZLES.length];

// Guarda la partida en curso mientras haces un puzzle, para continuarla después
function snapshot(){
  if (mode === 'puzzle' || !gameId) return session;
  cancelBot();
  return {mode, bot, playerColor, plies: plies.slice(), startFen, gameId, gameVariant, summaryShown, gameOverSaid, flipped};
}
function restoreSession(s){
  mode = s.mode; bot = s.bot; playerColor = s.playerColor; startFen = s.startFen; gameId = s.gameId; gameVariant = s.gameVariant;
  game.load(startFen);
  s.plies.forEach(p => game.move({from:p.from, to:p.to, promotion:p.promotion || 'q'}));
  plies = s.plies; summaryShown = s.summaryShown; gameOverSaid = s.gameOverSaid;
  endTaskUi();
  buildBoard(s.flipped);
  $('botBar').hidden = mode !== 'bot'; updateBotBar();
  selected = null; targets = [];
  pruneJobs(); enqueue(game.fen());
  updateAll();
  if (mode === 'bot' && !game.game_over() && game.turn() !== playerColor){ const t = ++botToken; startThinking(t); }
}
function endTaskUi(){
  document.body.classList.remove('puz');
  $('task').hidden = true;
  puzzleLock = false; task = null; taskToken++;
}

function startTask(list, idx, back){
  session = snapshot();
  cancelBot();
  mode = 'puzzle'; gameId = null;
  task = {list, idx}; taskBack = back;
  showView('play');
  loadTask();
}
function loadTask(){
  taskToken++;
  const t = task.list[task.idx];
  game.load(t.fen); plies = [];
  playerColor = game.turn(); puzzleLock = false; selected = null; targets = [];
  document.body.classList.add('puz');
  $('task').hidden = false; $('botBar').hidden = true;
  buildBoard(playerColor === 'b');
  $('taskTitle').textContent = t.title;
  $('taskNum').textContent = task.list.length > 1 ? `${task.idx + 1} de ${task.list.length}` : (taskBack === 'daily' ? 'Puzzle del día' : '');
  $('taskText').innerHTML = (t.learn ? `<p class="muted small">${esc(t.learn)}</p>` : '') + `<b>${esc(t.text)}</b>`;
  $('taskMsg').textContent = ''; $('taskMsg').className = '';
  $('taskNext').textContent = task.idx + 1 < task.list.length ? 'Siguiente ›' : 'Terminar';
  updateAll();
}
function markSolved(t){
  const st = puzState(); st.solved[t.id] = true;
  if (taskBack === 'daily') st.daily[todayKey()] = true;
  store(PUZ_KEY, st);
  $('taskMsg').textContent = '✅ ' + t.ok; $('taskMsg').className = 'ok';
}
function puzzleMove(ply){
  const t = task.list[task.idx], tok = taskToken;
  puzzleLock = true;
  document.querySelectorAll('.sq.hint').forEach(e => e.classList.remove('hint'));
  if (t.sol){
    // La solución de Lichess alterna: tu jugada, respuesta del rival, tu jugada...
    const step = plies.length - 1, want = t.sol[step];
    const same = ply.uci.slice(0, 4) === want.slice(0, 4);
    const otherMate = !same && step === t.sol.length - 1 && game.in_checkmate();  // otro mate también vale
    if (same || otherMate){
      if (same && ply.uci !== want){ game.undo(); plies.pop(); applyMove(want.slice(0, 2), want.slice(2, 4), want[4], 'player'); }
      if (step + 1 >= t.sol.length){ markSolved(t); render(); return; }
      $('taskMsg').textContent = '✅ ¡Bien! Ahora responde el rival…'; $('taskMsg').className = 'ok';
      setTimeout(() => {
        if (tok !== taskToken) return;
        const r = t.sol[step + 1];
        applyMove(r.slice(0, 2), r.slice(2, 4), r[4], 'rival');
        puzzleLock = false;
        $('taskMsg').textContent = 'Tu turno: sigue la secuencia.'; $('taskMsg').className = '';
        render();
      }, 650);
      render(); return;
    }
  }
  if (!t.sol && t.goal(ply)) markSolved(t);
  else {
    $('taskMsg').textContent = `❌ ${toEs(ply.san)} no es. Inténtalo otra vez.`; $('taskMsg').className = 'bad';
    setTimeout(() => {
      if (tok !== taskToken) return;
      game.undo(); plies.pop(); puzzleLock = false; updateAll();
    }, 900);
  }
  render();
}
$('taskHint').onclick = () => {
  if (!task) return;
  const t = task.list[task.idx];
  if (t.sol){
    if (puzzleLock || game.turn() !== playerColor) return;
    const from = t.sol[plies.length].slice(0, 2);
    squares[from].classList.add('hint');
    $('taskMsg').textContent = `💡 Mueve la pieza de ${from}.`; $('taskMsg').className = '';
    return;
  }
  const g = new Chess(t.fen);
  const sol = g.moves({verbose:true}).find(m => { const h = new Chess(t.fen); const r = h.move(m); return t.goal(r); });
  if (!sol) return;
  squares[sol.from].classList.add('hint');
  $('taskMsg').textContent = `💡 Mueve la pieza de ${sol.from}.`; $('taskMsg').className = '';
};
$('taskRetry').onclick = () => { if (task) loadTask(); };
$('taskNext').onclick = () => {
  if (!task) return;
  if (task.idx + 1 < task.list.length){ task.idx++; loadTask(); } else exitTask();
};
$('taskExit').onclick = exitTask;
function exitTask(){
  const back = taskBack;
  if (session){ const s = session; session = null; restoreSession(s); }
  else {
    endTaskUi();
    mode = homeTab === 'free' ? 'free' : 'bot';
    game.load(START_FEN); plies = []; playerColor = 'w'; buildBoard(false); updateAll();
  }
  showView(back);
}

function renderPuzzles(){
  const lv = puzLevel, tabs = `<div class="seg full3 lvlSeg">${LEVELS.map(l => `<button data-lv="${l.id}" class="${l === lv ? 'on' : ''}">${l.name}</button>`).join('')}</div>`;
  if (!lv.list){
    $('puzList').innerHTML = tabs + `<div class="card full3" id="lvlMsg">Cargando ${esc(lv.name)}…</div>`;
    levelList(lv).then(() => { if (puzLevel === lv && currentView === 'puzzles') renderPuzzles(); })
      .catch(() => { const m = $('lvlMsg'); if (m && puzLevel === lv) m.innerHTML = 'No se pudo cargar este nivel. <button class="btn" data-retry>Reintentar</button>'; });
    return;
  }
  const st = puzState(), list = lv.list, n = list.filter(p => st.solved[p.id]).length;
  const pages = Math.ceil(list.length / PAGE); puzPage = Math.min(puzPage, pages - 1);
  const next = list.findIndex(p => !st.solved[p.id]), a = puzPage * PAGE;
  $('puzList').innerHTML = tabs +
    `<div class="card full3">${esc(lv.sub)} · Resueltos: <b>${n} de ${list.length}</b>
      ${next >= 0 ? `<button class="btn main lvlGo" data-pz="${next}">▶ Siguiente sin resolver (#${next + 1})</button>` : '<p>¡Resolviste todo el nivel!</p>'}</div>` +
    list.slice(a, a + PAGE).map((p, k) => { const i = a + k, ok = st.solved[p.id];
      return `<button class="puzBtn${ok ? ' done' : ''}" data-pz="${i}">${ok ? '✅' : '🧩'} ${i + 1}<small>${esc(p.title)}${p.rating ? ' · ' + p.rating : ''}</small></button>`; }).join('') +
    (pages > 1 ? `<div class="full3 pager"><button class="btn" data-pg="-1" ${puzPage ? '' : 'disabled'}>‹</button><span>Página ${puzPage + 1} de ${pages}</span><button class="btn" data-pg="1" ${puzPage + 1 < pages ? '' : 'disabled'}>›</button></div>` : '');
}
$('puzList').addEventListener('click', e => {
  const lvb = e.target.closest('[data-lv]');
  if (lvb){ puzLevel = LEVELS.find(l => l.id === lvb.dataset.lv); puzPage = 0; localStorage.setItem(LVL_KEY, puzLevel.id); renderPuzzles(); return; }
  const pg = e.target.closest('[data-pg]');
  if (pg){ puzPage += +pg.dataset.pg; renderPuzzles(); $('puzList').scrollIntoView(); return; }
  if (e.target.closest('[data-retry]')){ renderPuzzles(); return; }
  const b = e.target.closest('[data-pz]'); if (b && puzLevel.list) startTask(puzLevel.list, +b.dataset.pz, 'puzzles');
});

function renderLearn(){
  const st = puzState();
  $('learnList').innerHTML = LESSONS.map((l, i) => `<div class="card lesson"><h3>${st.solved[l.id] ? '✅' : '📘'} ${i + 1}. ${esc(l.title)}</h3><p>${esc(l.learn)}</p>
    <button class="btn main" data-ls="${i}">Practicar</button></div>`).join('');
}
$('learnList').addEventListener('click', e => { const b = e.target.closest('[data-ls]'); if (b) startTask(LESSONS, +b.dataset.ls, 'learn'); });

function renderDaily(){
  const st = puzState(), p = dailyPuzzle(), done = !!st.daily[todayKey()];
  const days = Object.keys(st.daily).length;
  $('dailyBody').innerHTML = `<div class="card lesson">
      <h3>${done ? '✅' : '📅'} Puzzle del día · ${esc(new Date().toLocaleDateString('es-MX', {weekday:'long', day:'numeric', month:'long'}))}</h3>
      <p>${esc(p.title)} — ${esc(p.text)}</p>
      <p>${done ? '¡Ya lo resolviste hoy! Vuelve mañana por otro.' : 'Cambia cada día.'}</p>
      <button class="btn main" id="dailyGo">${done ? 'Resolver otra vez' : 'Resolver'}</button>
    </div>
    <div class="card">Días resueltos: <b>${days}</b></div>`;
  $('dailyGo').onclick = () => startTask([p], 0, 'daily');
}

// =====================================================================
//  Ajustes
// =====================================================================
function applyOpts(){
  document.body.dataset.board = boardColor;
  document.body.classList.toggle('noan', !showAnalysis);
  const seg = (id, val, attr) => [...$(id).children].forEach(b => b.classList.toggle('on', b.dataset[attr] === val));
  seg('setSpeed', speed, 's'); seg('speedPick', speed, 's');
  seg('setSound', sound ? '1' : '0', 'v');
  seg('setAnalysis', showAnalysis ? '1' : '0', 'v');
  [...$('setBoard').children].forEach(b => b.classList.toggle('on', b.dataset.b === boardColor));
  $('setAnalyzeBot').checked = analyzeBot; $('analyzeBot').checked = analyzeBot;
}
const segClick = (id, fn) => $(id).addEventListener('click', e => { const b = e.target.closest('button'); if (b){ fn(b); saveOpts(); } });
segClick('setSpeed', b => { speed = b.dataset.s; });
segClick('setSound', b => { sound = b.dataset.v === '1'; if (sound) sfx({}, game, true); });
segClick('setAnalysis', b => { showAnalysis = b.dataset.v === '1'; });
segClick('setBoard', b => { boardColor = b.dataset.b; });
$('setAnalyzeBot').addEventListener('change', e => { analyzeBot = e.target.checked; saveOpts(); renderFeed(); });
(function preview(){
  let h = '';
  for (let r = 0; r < 8; r++) for (let f = 0; f < 8; f++) h += `<i class="${(r + f) % 2 ? 'd' : ''}"></i>`;
  $('boardPreview').innerHTML = h;
})();

// Sonido: tonos cortos generados en el navegador (sin archivos)
let actx = null;
function sfx(ply, g, test){
  if (!sound) return;
  try{
    actx = actx || new (window.AudioContext || window.webkitAudioContext)();
    const kind = test ? 'move' : g.game_over() ? 'end' : g.in_check() ? 'check' : ply.captured ? 'cap' : 'move';
    const tones = {move:[[520, .06]], cap:[[330, .1]], check:[[660, .08], [880, .1]], end:[[523, .12], [659, .12], [784, .22]]}[kind];
    let t = actx.currentTime;
    tones.forEach(([f, d]) => {
      const o = actx.createOscillator(), gn = actx.createGain();
      o.type = 'triangle'; o.frequency.value = f;
      gn.gain.setValueAtTime(0.18, t); gn.gain.exponentialRampToValueAtTime(0.001, t + d);
      o.connect(gn).connect(actx.destination); o.start(t); o.stop(t + d + 0.02);
      t += d;
    });
  }catch(e){}
}

// =====================================================================
//  Perfil
// =====================================================================
function renderProfile(){
  $('profName').value = playerName;
  drawAvatar();
  const R = loadRecs().filter(r => r.mode === 'bot' && r.rating);
  if (!R.length){
    $('profRating').innerHTML = `<div class="secT">Rating estimado</div><div class="bigNum">–</div><p class="muted">Juega contra un bot y aquí aparece tu rating estimado según a quién le ganas.</p>`;
    return;
  }
  const W = R.filter(r => r.result === 'win').length, L = R.filter(r => r.result === 'loss').length;
  const avgOpp = R.reduce((s, r) => s + r.rating, 0) / R.length;
  const est = Math.round(Math.max(100, Math.min(3000, avgOpp + 400 * (W - L) / R.length)));
  const wins = R.filter(r => r.result === 'win').sort((a, b) => b.rating - a.rating);
  const next = BOTS.find(b => b.rating > (wins[0] ? wins[0].rating : 0));
  $('profRating').innerHTML = `<div class="secT">Rating estimado</div><div class="bigNum">${est}</div>
    <p class="small">Calculado con ${R.length} partida${R.length > 1 ? 's' : ''} contra bots: ${W} ganada${W === 1 ? '' : 's'}, ${L} perdida${L === 1 ? '' : 's'}, rival promedio ${Math.round(avgOpp)}.</p>
    <p class="small">${wins.length ? `Tu mejor victoria: <b>${esc(wins[0].botName)} (${wins[0].rating})</b>.` : 'Todavía no le ganas a ningún bot.'}
    ${next ? ` Siguiente reto: <b>${esc(next.name)} (${next.rating})</b>.` : ''}</p>`;
}
function drawAvatar(){
  $('profAva').textContent = playerName ? playerName[0].toUpperCase() : '?';
  $('profAva').style.background = playerName ? '#5d8a33' : '#3a3835';
}
let nameTimer = null;
$('profName').addEventListener('input', e => {
  playerName = e.target.value.trim().slice(0, 20);
  store('juego-ajedrez-perfil', {name: playerName});
  drawAvatar();
  $('profSaved').textContent = 'Guardado ✓';
  clearTimeout(nameTimer); nameTimer = setTimeout(() => { $('profSaved').textContent = ''; }, 1500);
  renderFeed(); updateTurnBar();
});

// =====================================================================
//  Arranque
// =====================================================================
const RENDER = {
  menu(){ renderBotList(); renderBotDetail(); $('variantName').textContent = VARIANTS[variant].name; },
  stats: renderStats, 'history-view': renderHistoryList, variants: renderVariants, settings: applyOpts,
  profile: renderProfile, puzzles: renderPuzzles, learn: renderLearn, daily: renderDaily
};
(function boot(){
  const v = load(VAR_KEY);
  if (VARIANTS[v]) variant = v;
  applyOpts();
  showView('home');
})();

Object.defineProperties(window.__ajedrez, Object.getOwnPropertyDescriptors({
  showView, openDrawer, closeDrawer, loadRecs, get currentView(){ return currentView; }, get drawerOpen(){ return drawerOpen; },
  PUZZLES, LESSONS, LEVELS, levelList, fen960, get task(){ return task; }, get session(){ return session; }
}));
