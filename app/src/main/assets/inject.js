(function(){
  try { window.open = function(){ return null; }; } catch(e){}
  // Chan popup/popunder: script quang cao hay tao the <a> roi goi .click() hoac phat click gia
  var ownClick = false;
  function ownClickEl(el){ ownClick = true; try { el.click(); } catch(e){} ownClick = false; }
  function crossHost(h){ try { return new URL(h, location.href).host !== location.host; } catch(e){ return false; } }
  try {
    var ac = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function(){
      if (!ownClick && this.href && /^https?:/i.test(this.href) && crossHost(this.href)) return;
      return ac.apply(this, arguments);
    };
  } catch(e){}
  document.addEventListener('click', function(e){
    if (e.isTrusted || ownClick) return;
    var a = e.target && e.target.closest ? e.target.closest('a') : null;
    if (a && a.href && /^https?:/i.test(a.href) && crossHost(a.href)) { e.preventDefault(); e.stopImmediatePropagation(); }
  }, true);
  // ===== TAT TIENG MAC DINH, CHI BAT LAI KHI PHIM THAT CHAY =====
  // Moi the video/audio deu bi tat tieng ngay tu luc tao/phat (truoc khi quang cao kip phat tieng).
  // Chi bat tieng khi xac dinh la phim that: thoi luong > 4 phut (hoac > 90 giay khi khong co chu quang cao).
  var adTextNow = false;
  function isMain(v){
    var d = v.duration;
    if (!isFinite(d)) return false;
    if (d > 240) return !adTextNow || v.currentTime > 120; // qua 2 phut thi coi la phim, tranh nhan nham chu "Ad"
    return d > 90 && !adTextNow;
  }
  function applyMute(v){
    try {
      if (!isMain(v)) {
        v.__main = false;
        if (!v.muted) v.muted = true;
      } else if (!v.__main) {
        v.__main = true;       // chi bat tieng 1 lan luc nhan ra phim that, sau do de nguoi dung tu chinh
        v.muted = false;
        if (v.volume === 0) v.volume = 1;
      }
    } catch(e){}
  }
  try {
    var op = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){ applyMute(this); return op.apply(this, arguments); };
  } catch(e){}
  ['play','playing','loadstart','loadedmetadata','durationchange','emptied','volumechange'].forEach(function(n){
    document.addEventListener(n, function(e){ if (e.target && e.target.tagName && /^(VIDEO|AUDIO)$/.test(e.target.tagName)) applyMute(e.target); }, true);
  });
  try {
    new MutationObserver(function(ms){
      for (var i = 0; i < ms.length; i++) {
        var ns = ms[i].addedNodes;
        for (var k = 0; k < ns.length; k++) {
          var n = ns[k];
          if (!n || n.nodeType !== 1) continue;
          if (/^(VIDEO|AUDIO)$/.test(n.tagName)) applyMute(n);
          else if (n.querySelectorAll) { var l = n.querySelectorAll('video,audio'); for (var q = 0; q < l.length; q++) applyMute(l[q]); }
        }
      }
    }).observe(document, {childList: true, subtree: true});
  } catch(e){}
  // Khong cho trang tu dieu huong khung tren cung (redirect quang cao)
  try { window.addEventListener('beforeunload', function(e){}, true); } catch(e){}
  document.addEventListener('click', function(e){
    var a = e.target && e.target.closest ? e.target.closest('a[target=_blank]') : null;
    if (a) { e.preventDefault(); }
  }, true);

  // Tu dong bo qua quang cao video (pre-roll) cua player embed
  var adRe = /(Quảng cáo còn|Quang cao con|Advertisement|Ad\s*[:\d])/i;
  var skipRe = /^\s*(bỏ qua|bo qua|skip|skip ad|skip ads|bỏ qua quảng cáo|đóng thông báo|dong thong bao)\s*$/i;
  function visible(el){ var r = el.getBoundingClientRect(); return r.width > 0 && r.height > 0; }
  // Tu dong phat phim (toi da 20 giay dau sau khi mo trang), khong ep phat lai neu nguoi dung tam dung
  var apT0 = Date.now(), apBoot = Date.now(), apDone = false, apClick = 0;
  // Khi phim that da chay hoac nguoi dung da cham/bam vao player: NGUNG moi lenh tu dong phat,
  // de nguoi dung pause duoc ma khong bi tu bat lai.
  var autoDone = false;
  ['pointerdown','touchstart','mousedown','keydown'].forEach(function(n){
    document.addEventListener(n, function(e){ if (e.isTrusted) autoDone = true; }, true);
  });
  document.addEventListener('playing', function(e){
    var v = e.target;
    if (v && v.tagName === 'VIDEO' && isMain(v)) autoDone = true;
  }, true);
  var playSel = '.jw-icon-display,.vjs-big-play-button,.plyr__control--overlaid,.play-btn,.btn-play,.fp-play,.jw-display-icon-container,[aria-label="Play"],[aria-label="Phát"],[title="Play"]';
  function autoplay(inAd){
    if (autoDone || apDone || inAd || Date.now() - apT0 > 20000) return;
    var vs = document.querySelectorAll('video'), playing = false;
    for (var k = 0; k < vs.length; k++) { if (!vs[k].paused && vs[k].currentTime > 0) playing = true; }
    if (playing) { apDone = true; return; }
    for (var k2 = 0; k2 < vs.length; k2++) {
      try { var pr = vs[k2].play(); if (pr && pr.catch) pr.catch(function(er){ window.__perr = String(er && er.name || er); }); } catch(e){ window.__perr = 'throw ' + e; }
    }
    if (vs.length && Date.now() - apClick > 2000) {
      var bs = document.querySelectorAll(playSel);
      for (var m = 0; m < bs.length; m++) { if (visible(bs[m])) { ownClickEl(bs[m]); apClick = Date.now(); break; } }
    }
  }

  // Nhan lenh phat tu app (qua postMessage, mang theo trang thai "nguoi dung thao tac") -> goi play()
  var playedSent = false;
  function gesturePlay(){
    try {
      var v = document.querySelector('video');
      if (v && !v.paused && isFinite(v.duration) && v.duration > 240 && v.currentTime > 1.2 && v.readyState >= 3) {
        if (!playedSent) { playedSent = true; window.webkit.messageHandlers.played.postMessage('played'); }
        return;
      }
      if (autoDone) return;
      var j = window.jwplayer && window.jwplayer();
      var st = (j && j.getState) ? j.getState() : '';
      if (j && (st === 'paused' || st === 'idle')) { j.play(true); }
      if (v && v.paused) { var pr = v.play(); if (pr && pr.catch) pr.catch(function(e){ window.__perr = 'gp:' + (e && e.name); }); }
    } catch(e){}
  }
  window.addEventListener('message', function(e){ if (e.data === '__plplay') gesturePlay(); });

  // ===== BANG THONG BAO "khong tai duoc quang cao / dong thong bao" =====
  // Muc tieu: an NGAY khi node vua duoc chen vao DOM (MutationObserver chay truoc luc ve),
  // dong thoi bam nut "dong thong bao" (bam duoc ca khi da display:none) de trang tiep tuc phat.
  var noticeRe = /(đóng\s*(bảng\s*)?thông báo|dong\s*(bang\s*)?thong bao|không tải được quảng cáo|chưa tải được quảng cáo|khong tai duoc quang cao|chua tai duoc quang cao|ad\s*-?block|tắt chặn quảng cáo|tat chan quang cao)/i;
  var closeBtnRe = /^\s*(đóng\s*(bảng\s*)?(thông báo)?|dong\s*(bang\s*)?(thong bao)?|close|đã hiểu|da hieu|bỏ qua|bo qua|skip)\s*$/i;
  function hasPlayer(el){ try { return !!el.querySelector('video,.jwplayer,.jw-wrapper,.jw-media'); } catch(e){ return false; } }
  function noticeBox(el){
    var box = el, n = 0;
    while (box.parentElement && n < 8) {
      var p = box.parentElement;
      if (p === document.body || p === document.documentElement || hasPlayer(p)) break;
      if ((p.textContent || '').length > 600) break;
      box = p; n++;
    }
    return box;
  }
  // Go anh nen/poster (hinh vong elip + tam giac gian meo, nen xam) phu len video luc moi mo.
  // Khong dung toi icon (.jw-icon: nut do Play/Pause), thanh dieu khien, chu "Dang tai".
  var posterSkip = '.jw-icon,.jw-controlbar,.jw-title,.jw-settings-menu,.jw-captions,.jw-nextup-container,.jw-slider-time,.jw-tooltip,.jw-rightclick,.jw-text';
  function killPoster(){
    try {
      var vs = document.querySelectorAll('video');
      for (var i = 0; i < vs.length; i++) {
        if (vs[i].hasAttribute('poster') || vs[i].poster) { vs[i].removeAttribute('poster'); try { vs[i].poster = ''; } catch(e1){} }
      }
      var all = document.querySelectorAll('.jwplayer *, .jw-wrapper *');
      for (var k = 0; k < all.length; k++) {
        var el = all[k], tg = el.tagName;
        if (tg === 'VIDEO' || tg === 'SCRIPT' || tg === 'STYLE' || tg === 'path' || tg === 'svg' || tg === 'g') continue;
        if (el.closest && el.closest(posterSkip)) continue;
        if (tg === 'IMG' || tg === 'PICTURE') { el.style.setProperty('opacity', '0', 'important'); continue; }
        var bi = window.getComputedStyle(el).backgroundImage;
        if (bi && bi !== 'none') el.style.setProperty('background-image', 'none', 'important');
      }
    } catch(e){}
  }
  // Con lop nen/anh nao (khac nut icon, thanh dieu khien) dang phu len video khong?
  var okTicks = 0;
  function grayVisible(){
    try {
      var pts = [[0.5, 0.5], [0.3, 0.4], [0.7, 0.6], [0.5, 0.3]];
      for (var a = 0; a < pts.length; a++) {
        var stk = document.elementsFromPoint(window.innerWidth * pts[a][0], window.innerHeight * pts[a][1]);
        for (var q = 0; q < stk.length; q++) {
          var e = stk[q], tg = e.tagName;
          if (tg === 'VIDEO' || tg === 'HTML' || tg === 'BODY') continue;
          if (e.closest && e.closest('.jw-icon,.jw-controlbar,.jw-slider-time')) continue;
          var cs = window.getComputedStyle(e);
          if (cs.backgroundImage && cs.backgroundImage !== 'none') return true;
          var m = /rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/.exec(cs.backgroundColor || '');
          if (m && (m[4] === undefined || parseFloat(m[4]) > 0.05) && (+m[1] + +m[2] + +m[3]) > 60) return true;
        }
      }
    } catch(e){}
    return false;
  }
  // Nhat ky dien bien 12 giay dau (chi ghi khi thay doi) -> xem trong nut Hosts de biet khung xam xuat hien luc nao
  var tlLast = '';
  setInterval(function(){
    if (Date.now() - apBoot > 12000) return;
    try {
      var j = window.jwplayer && window.jwplayer(), st = (j && j.getState) ? j.getState() : '-';
      var v = document.querySelector('video');
      var stk = document.elementsFromPoint(window.innerWidth / 2, window.innerHeight / 2), ss = [];
      for (var q = 0; q < stk.length && q < 6; q++) {
        var e = stk[q], cn = (e.className && e.className.baseVal !== undefined) ? e.className.baseVal : e.className;
        var bi = window.getComputedStyle(e).backgroundImage;
        ss.push(e.tagName + '.' + String(cn).slice(0, 24) + ((bi && bi !== 'none') ? '[BG]' : ''));
      }
      var sig = st + '|' + (v ? ((v.paused ? 'P' : 'p') + Math.floor(v.currentTime) + '/' + v.readyState) : 'nov') + '|' + ss.join(',');
      if (sig !== tlLast) { tlLast = sig; postMsg('hosts', '[tl ' + (Date.now() - apBoot) + '] ' + sig); }
    } catch(e){}
  }, 200);

  function kickPlay(){
    if (autoDone) return;
    try { var j = window.jwplayer && window.jwplayer(); if (j && j.getState) { var s = j.getState(); if (s === 'paused' || s === 'idle') j.play(true); } } catch(e){}
    try { var vs = document.querySelectorAll('video'); for (var i = 0; i < vs.length; i++) { if (vs[i].paused) { var pr = vs[i].play(); if (pr && pr.catch) pr.catch(function(){}); } } } catch(e){}
  }
  function dismissNotice(el){
    var box = noticeBox(el);
    if (box === document.body || box === document.documentElement) return false;
    box.style.setProperty('display', 'none', 'important');
    box.style.setProperty('visibility', 'hidden', 'important');
    box.style.setProperty('pointer-events', 'none', 'important');
    box.__dis = (box.__dis || 0) + 1;
    if (box.__dis <= 8) {
      var cands = box.querySelectorAll('button,a,div,span,[role=button],[class*=close],[id*=close],[aria-label*=lose]');
      for (var i = 0; i < cands.length; i++) {
        var b = cands[i];
        if (b.children.length > 2) continue;
        var t = (b.textContent || '').trim();
        if ((t.length < 40 && closeBtnRe.test(t)) || (!t && /close/i.test((b.className || '') + (b.id || '')))) ownClickEl(b);
      }
      if (box.__dis === 1) ownClickEl(box);
      setTimeout(kickPlay, 30); setTimeout(kickPlay, 400);
    }
    apT0 = Date.now();
    return true;
  }
  function scanNode(n){
    if (!n || n.nodeType !== 1) return;
    if (n.id === 'stream-guard-message') { dismissNotice(n); return; }
    var g = n.querySelector ? n.querySelector('#stream-guard-message') : null;
    if (g) { dismissNotice(g); return; }
    var tc = n.textContent || '';
    if (tc.length < 400 && noticeRe.test(tc) && !hasPlayer(n) && n.tagName !== 'SCRIPT' && n.tagName !== 'STYLE') dismissNotice(n);
  }
  var guardCss = false;
  function ensureGuardCss(){
    if (guardCss) return;
    try {
      var par = document.head || document.documentElement;
      if (!par) return;
      var st0 = document.createElement('style');
      st0.textContent = '#stream-guard-message{display:none!important}*:has(>#stream-guard-message){display:none!important}' +
        // Chi bo lop nen xam/mo phu len video; GIU nguyen icon Play/Pause, chu "Dang tai", thanh dieu khien
        '.jw-controls,.jw-controls-backdrop,.jw-preview,.jw-display,.jw-display-icon-container{background:transparent!important;background-image:none!important}' +
        '.jw-preview{display:none!important}' +
        '.jwplayer,.jw-wrapper,.jw-media{background-color:#000!important}';
      par.appendChild(st0);
      guardCss = true;
    } catch(e){}
  }
  ensureGuardCss();
  try {
    // Quan sat truc tiep `document` (luc document-start documentElement co the chua ton tai)
    new MutationObserver(function(ms){
      ensureGuardCss();
      for (var i = 0; i < ms.length; i++) {
        var ns = ms[i].addedNodes;
        for (var k = 0; k < ns.length; k++) scanNode(ns[k]);
      }
    }).observe(document, {childList: true, subtree: true});
  } catch(e){}

  // JW Player: dieu khien bang API cua no (phat, bo qua quang cao, bao het tap)
  var jwT = 0, jwReg = false;
  function postMsg(name, v){ try { window.webkit.messageHandlers[name].postMessage(v); } catch(e){} }
  var endSent = false;
  function sendEnded(){ if (!endSent) { endSent = true; postMsg('ended', 'ended'); } }
  function jwTick(inAd){
    try {
      if (!window.jwplayer) return;
      var jw = window.jwplayer();
      if (!jw || !jw.getState) return;
      if (!jwReg && jw.on) { jwReg = true; jw.on('complete', function(){ sendEnded(); }); try { jw.on('playAttemptFailed', function(e){ window.__perr = 'jwfail:' + (e && (e.reason || e.error && e.error.message) || ''); }); jw.on('error', function(e){ window.__perr = 'jwerr:' + (e && e.message || ''); }); } catch(e2){} }
      var st = jw.getState();
      if (inAd && jw.skipAd) { try { jw.skipAd(); } catch(e){} }
      if (!autoDone && Date.now() - apT0 < 30000 && (st === 'idle' || st === 'paused') && Date.now() - jwT > 1500) {
        jwT = Date.now(); jw.play(true);
      }
    } catch(e){}
  }

  // Bao vi tri dang xem (giay|tong giay) ve app de luu vao lich su: moi 5 giay + khi pause/ket thuc
  function reportProgress(v){
    try {
      if (v && v.tagName === 'VIDEO' && isFinite(v.duration) && v.duration > 240 && v.currentTime > 0)
        postMsg('progress', Math.floor(v.currentTime) + '|' + Math.floor(v.duration));
    } catch(e){}
  }
  setInterval(function(){
    var vs = document.querySelectorAll('video');
    for (var i = 0; i < vs.length; i++) { if (!vs[i].paused) { reportProgress(vs[i]); break; } }
  }, 5000);
  ['pause','ended'].forEach(function(n){
    document.addEventListener(n, function(e){ reportProgress(e.target); }, true);
  });

  // Het tap: video dai (>4 phut) ket thuc -> bao app mo tap ke tiep
  document.addEventListener('ended', function(e){
    var v = e.target;
    if (v && v.tagName === 'VIDEO' && isFinite(v.duration) && v.duration > 240) sendEnded();
  }, true);
  function endPoll(){
    var vs = document.querySelectorAll('video');
    for (var q = 0; q < vs.length; q++) {
      var v = vs[q];
      if (isFinite(v.duration) && v.duration > 240 && v.currentTime > 0 && v.duration - v.currentTime < 1.2) sendEnded();
    }
  }

  // Chan doan: gui thong tin trang/khung ve app (xem trong nut Hosts)
  function dbg(tag){
    try {
      var info = {f: location.href.slice(0, 90), w: window.innerWidth, h: window.innerHeight,
                  jw: typeof window.jwplayer, v: document.querySelectorAll('video').length,
                  fr: document.querySelectorAll('iframe').length};
      try { var j = window.jwplayer(); info.st = j.getState ? j.getState() : 'noapi'; info.perr = window.__perr || ''; } catch(e){ info.st = 'err'; }
      var el = document.elementFromPoint(window.innerWidth / 2, window.innerHeight / 2);
      if (el) { var cn = (el.className && el.className.baseVal !== undefined) ? el.className.baseVal : el.className;
                info.el = el.tagName + '#' + el.id + '.' + cn + ' ' + (el.outerHTML || '').slice(0, 140); }
      try {
        var stk = document.elementsFromPoint(window.innerWidth / 2, window.innerHeight / 2), ss = [];
        for (var q = 0; q < stk.length && q < 9; q++) {
          var e2 = stk[q], c2 = (e2.className && e2.className.baseVal !== undefined) ? e2.className.baseVal : e2.className;
          var cs2 = window.getComputedStyle(e2);
          ss.push(e2.tagName + '#' + e2.id + '.' + String(c2).slice(0, 40) + ' bg=' + (cs2.backgroundImage || '').slice(0, 30) + '/' + cs2.backgroundColor + ' ' + Math.round(e2.getBoundingClientRect().width) + 'x' + Math.round(e2.getBoundingClientRect().height));
        }
        info.stack = ss;
      } catch(e3){}
      var v0 = document.querySelector('video');
      if (v0) info.vid = {p: v0.paused, t: v0.currentTime, d: v0.duration, rs: v0.readyState,
                          src: (v0.currentSrc || '').slice(0, 70), err: v0.error ? v0.error.code : 0};
      postMsg('hosts', '[dbg ' + tag + '] ' + JSON.stringify(info));
    } catch(e){ postMsg('hosts', '[dbg err] ' + e); }
  }
  setTimeout(function(){ dbg('4s'); }, 4000);
  setTimeout(function(){ dbg('12s'); }, 12000);

  function tick(){
    var body = document.body; if (!body) return;
    var txt = body.innerText || '';
    var inAd = adRe.test(txt);
    adTextNow = inAd;
    // Bang thong bao "Chua tai duoc quang cao" cua trang: an di + bam "Dong thong bao" roi phat tiep
    var g = document.getElementById('stream-guard-message');
    if (g) dismissNotice(g);
    if (Date.now() - apBoot < 90000) killPoster();
    // Bao app bo lop che den: CHI khi phim that da chay that su (qua ~1.2 giay, co du lieu), de khung xam kip bien mat
    if (!playedSent) {
      var mv = document.querySelector('video');
      var okNow = mv && !mv.paused && isFinite(mv.duration) && mv.duration > 240 && mv.currentTime > 1.2 && mv.readyState >= 3 && !grayVisible();
      okTicks = okNow ? okTicks + 1 : 0;
      if (okTicks >= 3) {   // on dinh ~1 giay lien tuc, khong con lop nen/anh nao phu len video
        playedSent = true;
        postMsg('played', 'played');
      }
    }
    autoplay(inAd);
    jwTick(inAd);
    endPoll();
    var els = body.querySelectorAll('button,a,div,span');
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (el.children.length > 2) continue;
      var t = (el.innerText || el.textContent || '');
      if (t.length < 40 && (skipRe.test(t) || /Bỏ qua/i.test(t) && !/sau\s*\d/i.test(t)) && visible(el)) { ownClickEl(el); }
    }
    var vs = document.querySelectorAll('video,audio');
    for (var j = 0; j < vs.length; j++) {
      var v = vs[j];
      try {
        if (inAd) {
          if (!v.__adT) v.__adT = Date.now();
          if (Date.now() - v.__adT < 3000) {
            // toi da 3 giay: tua nhanh, nhay toi cuoi quang cao (tieng da bi tat o applyMute)
            v.__sped = true; v.playbackRate = 16;
            if (isFinite(v.duration) && v.duration > 0 && v.duration < 400) v.currentTime = v.duration;
          } else if (v.__sped) {
            v.__sped = false; v.playbackRate = 1;
          }
        } else {
          v.__adT = 0;
          if (v.__sped) { v.__sped = false; v.playbackRate = 1; }
        }
      } catch(e){}
      // Quang cao: tat tieng. Het quang cao va la phim that: bat tieng lai
      applyMute(v);
    }
  }
  setInterval(tick, 300);

  // Nhat ky host dang tai (de biet domain quang cao ma them vao danh sach chan)
  try {
    var seen = {};
    function report(u){
      try { var h = new URL(u, location.href).hostname; if (h && !seen[h]) { seen[h] = 1;
        window.webkit.messageHandlers.hosts.postMessage(h); } } catch(e){}
    }
    if (window.PerformanceObserver) {
      new PerformanceObserver(function(l){ l.getEntries().forEach(function(e){ report(e.name); }); })
        .observe({entryTypes: ['resource']});
    }
    var of = window.fetch; if (of) window.fetch = function(a){ try{ report(a.url || a); }catch(e){} return of.apply(this, arguments); };
    var ox = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(m, u){ try{ report(u); }catch(e){} return ox.apply(this, arguments); };
  } catch(e){}
})();
