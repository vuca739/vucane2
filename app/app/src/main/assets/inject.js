(function(){
  try { window.open = function(){ return null; }; } catch(e){}
  document.addEventListener('click', function(e){
    var a = e.target && e.target.closest ? e.target.closest('a[target=_blank]') : null;
    if (a) { e.preventDefault(); }
  }, true);

  // Tu dong bo qua quang cao video (pre-roll) cua player embed
  var adRe = /(Quảng cáo còn|Quang cao con|Advertisement|Ad\s*[:\d])/i;
  var skipRe = /^\s*(bỏ qua|bo qua|skip|skip ad|skip ads|bỏ qua quảng cáo|đóng thông báo|dong thong bao)\s*$/i;
  function visible(el){ var r = el.getBoundingClientRect(); return r.width > 0 && r.height > 0; }
  // Tu dong phat phim (toi da 20 giay dau sau khi mo trang), khong ep phat lai neu nguoi dung tam dung
  var apT0 = Date.now(), apDone = false, apClick = 0;
  var playSel = '.jw-icon-display,.vjs-big-play-button,.plyr__control--overlaid,.play-btn,.btn-play,.fp-play,.jw-display-icon-container,[aria-label="Play"],[aria-label="Phát"],[title="Play"]';
  function autoplay(inAd){
    if (apDone || inAd || Date.now() - apT0 > 20000) return;
    var vs = document.querySelectorAll('video'), playing = false;
    for (var k = 0; k < vs.length; k++) { if (!vs[k].paused && vs[k].currentTime > 0) playing = true; }
    if (playing) { apDone = true; return; }
    for (var k2 = 0; k2 < vs.length; k2++) {
      try { var pr = vs[k2].play(); if (pr && pr.catch) pr.catch(function(er){ window.__perr = String(er && er.name || er); }); } catch(e){ window.__perr = 'throw ' + e; }
    }
    if (vs.length && Date.now() - apClick > 2000) {
      var bs = document.querySelectorAll(playSel);
      for (var m = 0; m < bs.length; m++) { if (visible(bs[m])) { try { bs[m].click(); } catch(e){} apClick = Date.now(); break; } }
    }
  }

  // Nhan lenh phat tu app (qua postMessage, mang theo trang thai "nguoi dung thao tac") -> goi play()
  var playedSent = false;
  function gesturePlay(){
    try {
      var v = document.querySelector('video');
      if (v && !v.paused && isFinite(v.duration) && v.duration > 240) {
        if (!playedSent) { playedSent = true; window.webkit.messageHandlers.played.postMessage('played'); }
        return;
      }
      var j = window.jwplayer && window.jwplayer();
      var st = (j && j.getState) ? j.getState() : '';
      if (j && (st === 'paused' || st === 'idle')) { j.play(true); }
      if (v && v.paused) { var pr = v.play(); if (pr && pr.catch) pr.catch(function(e){ window.__perr = 'gp:' + (e && e.name); }); }
    } catch(e){}
  }
  window.addEventListener('message', function(e){ if (e.data === '__plplay') gesturePlay(); });

  // Bang "khong tai duoc quang cao": an ngay khi vua xuat hien (truoc khi ve len man hinh) de khong bi nhay
  function hideGuard(){
    var g = document.getElementById('stream-guard-message');
    if (!g) return false;
    var box = g, n = 0;
    while (box.parentElement && n < 8) {
      var cs = window.getComputedStyle(box.parentElement);
      box = box.parentElement; n++;
      var r = box.getBoundingClientRect();
      if ((cs.position === 'fixed' || cs.position === 'absolute') && r.width >= window.innerWidth * 0.8 && r.height >= window.innerHeight * 0.8) break;
    }
    if (box !== document.body && box !== document.documentElement) box.style.setProperty('display', 'none', 'important');
    return true;
  }
  try {
    var st0 = document.createElement('style');
    st0.textContent = '#stream-guard-message{display:none!important}*:has(>#stream-guard-message){display:none!important}';
    (document.head || document.documentElement).appendChild(st0);
    new MutationObserver(function(){ if (hideGuard()) apT0 = Date.now(); })
      .observe(document.documentElement, {childList: true, subtree: true});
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
      if (Date.now() - apT0 < 30000 && (st === 'idle' || st === 'paused') && Date.now() - jwT > 1500) {
        jwT = Date.now(); jw.play(true);
      }
    } catch(e){}
  }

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
    // Bang thong bao "Chua tai duoc quang cao" cua trang: an di (va bam "Dong thong bao") roi phat tiep
    var g = document.getElementById('stream-guard-message');
    if (g) {
      var box = g, n = 0;
      while (box.parentElement && n < 8) {
        var cs = window.getComputedStyle(box.parentElement);
        box = box.parentElement; n++;
        var r = box.getBoundingClientRect();
        if ((cs.position === 'fixed' || cs.position === 'absolute') && r.width >= window.innerWidth * 0.8 && r.height >= window.innerHeight * 0.8) break;
      }
      if (box !== document.body && box !== document.documentElement) box.style.setProperty('display', 'none', 'important');
      apT0 = Date.now();
    }
    autoplay(inAd);
    jwTick(inAd);
    endPoll();
    var els = body.querySelectorAll('button,a,div,span');
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (el.children.length > 2) continue;
      var t = (el.innerText || el.textContent || '');
      if (t.length < 40 && (skipRe.test(t) || /Bỏ qua/i.test(t) && !/sau\s*\d/i.test(t)) && visible(el)) { try { el.click(); } catch(e){} }
    }
    var vs = document.querySelectorAll('video');
    for (var j = 0; j < vs.length; j++) {
      var v = vs[j];
      try {
        if (inAd) {
          if (!v.__adT) v.__adT = Date.now();
          if (Date.now() - v.__adT < 3000) {
            // toi da 3 giay: tat tieng, tua nhanh, nhay toi cuoi quang cao
            v.__sped = true; v.muted = true; v.playbackRate = 16;
            if (isFinite(v.duration) && v.duration > 0 && v.duration < 400) v.currentTime = v.duration;
          } else if (v.__sped) {
            v.__sped = false; v.playbackRate = 1; v.muted = false;
          }
        } else {
          v.__adT = 0;
          if (v.__sped) { v.__sped = false; v.playbackRate = 1; v.muted = false; }
        }
      } catch(e){}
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
