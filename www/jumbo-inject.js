/*
 * 점보포토 앱 주입 스크립트 (단일 원본: www/jumbo-inject.js)
 * - 서버(m.jumbo.co.kr)를 수정하지 않고 앱 WebView 안에서만 동작을 보정한다.
 * - Android: JumboBridgePlugin이 페이지 시작/완료 시 evaluateJavascript로 실행
 * - iOS: JumboBridgePlugin이 WKUserScript(documentStart + documentEnd)로 실행
 * - 두 번 이상 실행돼도 안전하도록 idempotent하게 작성한다.
 */
(function (w, d) {
  'use strict';

  var UA = navigator.userAgent || '';
  var PLATFORM = /Android/i.test(UA) ? 'android' : (/iPhone|iPad|iPod/i.test(UA) ? 'ios' : 'unknown');
  var JUMBO_HOST = /^(?:[\w-]+\.)*jumbo\.co\.kr$/i;

  // iOS: App Store 심사 4.8(Sign in with Apple) 회피를 위해 소셜 로그인 버튼을 숨긴다.
  // Android: 숨기지 않는다.
  var HIDE_SOCIAL_LOGIN = PLATFORM === 'ios';

  function toHttps(url) {
    if (typeof url !== 'string') { return url; }
    var m = /^http:\/\/([^\/:?#]+)/i.exec(url);
    if (m && JUMBO_HOST.test(m[1])) { return 'https://' + url.slice(7); }
    return url;
  }

  function upgradeAttr(el, attr) {
    var v = el.getAttribute(attr);
    if (!v) { return; }
    var h = toHttps(v);
    if (h !== v) { el.setAttribute(attr, h); }
  }

  /* ---------- 1회 설치: 전역 shim ---------- */
  if (!w.__jumboApp) {
    w.__jumboApp = { platform: PLATFORM, version: '1.0.0' };
    if (w.console && console.log) { console.log('[JumboApp] inject ' + PLATFORM + ' ' + d.readyState + ' ' + w.location.href); }

    // 2015년 Android 앱 브릿지(window.android.*) 호출이 남아 있어 no-op shim을 둔다.
    var legacy = w.android || {};
    ['setCartCount', 'setPageTitle', 'onReceiveCartCount', 'onReceivePageTitle'].forEach(function (name) {
      if (typeof legacy[name] !== 'function') { legacy[name] = function () {}; }
    });
    try { w.android = legacy; } catch (e) { /* 읽기 전용이면 무시 */ }

    // window.open 팝업(결제·SNS 로그인) → 같은 WebView 안에서 이동
    var nativeOpen = w.open;
    w.open = function (url) {
      if (typeof url === 'string' && url && url !== 'about:blank') {
        w.location.href = toHttps(url);
        return w;
      }
      return nativeOpen ? nativeOpen.apply(w, arguments) : null;
    };

    // 폼 전송: http:// action을 https로 승격 (POST 본문은 네이티브에서 승격할 수 없어 여기서 처리)
    d.addEventListener('submit', function (e) {
      var f = e.target;
      if (f && f.getAttribute) { upgradeAttr(f, 'action'); }
    }, true);
    if (w.HTMLFormElement && HTMLFormElement.prototype.submit) {
      var protoSubmit = HTMLFormElement.prototype.submit;
      HTMLFormElement.prototype.submit = function () {
        upgradeAttr(this, 'action');
        return protoSubmit.apply(this, arguments);
      };
    }

    // 앱 전용 스타일
    var css = [
      'html.jumbo-app { -webkit-text-size-adjust: 100%; }',
      'html.jumbo-app .jumbo-app-hidden { display: none !important; }'
    ].join('\n');
    var injectStyle = function () {
      if (d.getElementById('jumbo-app-style') || !d.head) { return false; }
      var s = d.createElement('style');
      s.id = 'jumbo-app-style';
      s.appendChild(d.createTextNode(css));
      d.head.appendChild(s);
      return true;
    };
    if (!injectStyle()) { d.addEventListener('DOMContentLoaded', injectStyle); }
  }

  /* ---------- 매 실행: DOM 보정 ---------- */
  function hideSocialLogin(root) {
    if (!HIDE_SOCIAL_LOGIN) { return; }
    var candidates = (root.querySelectorAll ? root.querySelectorAll('a, button, img, input[type="image"]') : []);
    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      var sig = [
        el.getAttribute('href'), el.getAttribute('onclick'), el.getAttribute('src'),
        el.getAttribute('class'), el.getAttribute('id'), el.getAttribute('alt'), el.getAttribute('title')
      ].join(' ');
      var text = (el.textContent || '').replace(/\s+/g, ' ');
      var isProvider = /naver|kakao|google|facebook|apple/i.test(sig) || /네이버|카카오|구글|페이스북/.test(text);
      var isLogin = /login|sns|oauth|authorize|signin|nid\.naver|kauth\.kakao|accounts\.google|sns_Login_Chk/i.test(sig) || /로그인/.test(text);
      var isPay = /pay|페이|결제/i.test(sig + ' ' + text);
      if (isProvider && isLogin && !isPay) {
        var target = (el.closest && el.closest('li, a, button')) || el;
        target.classList.add('jumbo-app-hidden');
      }
    }
  }

  function patchDom(root) {
    root = root || d;
    if (d.documentElement && d.documentElement.classList) {
      d.documentElement.classList.add('jumbo-app', 'jumbo-app-' + PLATFORM);
    }
    if (!root.querySelectorAll) { return; }
    var links = root.querySelectorAll('a[href^="http://"]');
    for (var i = 0; i < links.length; i++) { upgradeAttr(links[i], 'href'); }
    var forms = root.querySelectorAll('form[action^="http://"]');
    for (var j = 0; j < forms.length; j++) { upgradeAttr(forms[j], 'action'); }
    var media = root.querySelectorAll('img[src^="http://"], iframe[src^="http://"], source[src^="http://"]');
    for (var k = 0; k < media.length; k++) { upgradeAttr(media[k], 'src'); }
    hideSocialLogin(root);
  }

  patchDom(d);

  if (!w.__jumboAppObserver && w.MutationObserver) {
    var start = function () {
      if (!d.body || w.__jumboAppObserver) { return; }
      var pending = false;
      var obs = new MutationObserver(function () {
        if (pending) { return; }
        pending = true;
        setTimeout(function () { pending = false; patchDom(d); }, 50);
      });
      obs.observe(d.body, { childList: true, subtree: true });
      w.__jumboAppObserver = obs;
    };
    if (d.body) { start(); } else { d.addEventListener('DOMContentLoaded', start); }
  }
}(window, document));
