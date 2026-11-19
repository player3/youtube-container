// Layer 3: Cosmetic CSS Hiding + Player DOM Fallback Ad Skipper
(function() {
  'use strict';

  var STYLE_ID = 'yt-container-adblock-css';
  var SKIP_BUTTON_SELECTORS = [
    '.ytp-skip-ad-button',
    '.ytp-ad-skip-button',
    '.ytp-ad-skip-button-modern',
    'ytlr-skip-ad-button',
    '[class*="skip-ad-button"]',
    '[class*="ad-skip-button"]'
  ];

  var adActive = false;
  var savedMuted = false;
  var savedPlaybackRate = 1.0;
  var lastReportedAdTs = 0;

  function cfg() {
    return window.__YT_CONTAINER_CONFIG__ || {};
  }

  function applyCosmeticCss() {
    var c = cfg();
    var existing = document.getElementById(STYLE_ID);
    if (!c.adBlockEnabled || !c.domAdSkipEnabled) {
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      return;
    }

    var selectors = [
      'ytlr-ad-overlay-renderer',
      'ytlr-ad-player-overlay',
      'ytlr-promoted-sparkles-web-renderer',
      'ytd-ad-slot-renderer',
      'ytd-display-ad-renderer',
      'ytd-promoted-sparkles-web-renderer',
      'ytd-in-feed-ad-layout-renderer',
      'ytd-banner-promo-renderer',
      '.ytp-ad-overlay-container',
      '.ytp-ad-text-overlay',
      '.ytp-ad-image-overlay'
    ];

    if (Array.isArray(c.cosmeticSelectors)) {
      for (var i = 0; i < c.cosmeticSelectors.length; i++) {
        var s = String(c.cosmeticSelectors[i] || '').trim();
        if (s && selectors.indexOf(s) === -1) {
          selectors.push(s);
        }
      }
    }

    var css = selectors.join(',\n') + ' {\n  display: none !important;\n  visibility: hidden !important;\n  opacity: 0 !important;\n  pointer-events: none !important;\n}\n';

    if (!existing) {
      existing = document.createElement('style');
      existing.id = STYLE_ID;
      var root = document.head || document.documentElement;
      if (root) root.appendChild(existing);
    }
    if (existing.textContent !== css) {
      existing.textContent = css;
    }
  }

  function isAdPlaying() {
    var player = document.querySelector('#movie_player, .html5-video-player, ytlr-video-player');
    if (player && (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting'))) {
      return true;
    }
    if (document.querySelector('ytlr-ad-player-overlay:not([hidden]), .ytp-ad-player-overlay, .ytp-ad-simple-ad-badge')) {
      return true;
    }
    return false;
  }

  function tryClickSkipButton() {
    for (var i = 0; i < SKIP_BUTTON_SELECTORS.length; i++) {
      var btn = document.querySelector(SKIP_BUTTON_SELECTORS[i]);
      if (btn && btn.offsetParent !== null) {
        try {
          btn.click();
          btn.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', keyCode: 13, bubbles: true }));
          return true;
        } catch (e) {}
      }
    }
    return false;
  }

  function handleAdFallbackCheck() {
    var c = cfg();
    if (!c.adBlockEnabled || !c.domAdSkipEnabled) {
      if (adActive) restoreVideoState();
      return;
    }

    var video = document.querySelector('video');
    var showingAd = isAdPlaying();

    if (showingAd) {
      if (!adActive && video) {
        savedMuted = !!video.muted;
        savedPlaybackRate = video.playbackRate || 1.0;
        adActive = true;
      }

      if (video) {
        try {
          video.muted = true;
          if (isFinite(video.duration) && video.duration > 0.5 && video.currentTime < video.duration - 0.15) {
            video.currentTime = Math.max(0, video.duration - 0.1);
          } else {
            video.playbackRate = 16.0;
          }
        } catch (e) {}
      }

      tryClickSkipButton();

      var now = Date.now();
      if (now - lastReportedAdTs > 2500) {
        lastReportedAdTs = now;
        try {
          if (window.YTContainerBridge && window.YTContainerBridge.onDomAdSkipped) {
            window.YTContainerBridge.onDomAdSkipped();
          }
        } catch (e) {}
      }
    } else if (adActive) {
      restoreVideoState();
    }
  }

  function restoreVideoState() {
    adActive = false;
    var video = document.querySelector('video');
    if (video) {
      try {
        video.muted = savedMuted;
        video.playbackRate = savedPlaybackRate || 1.0;
      } catch (e) {}
    }
  }

  function initDomGuard() {
    applyCosmeticCss();
    if (typeof MutationObserver === 'function' && document.documentElement) {
      var observer = new MutationObserver(function() {
        handleAdFallbackCheck();
      });
      observer.observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['class']
      });
    }
    setInterval(handleAdFallbackCheck, 500);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initDomGuard, { once: true });
  } else {
    initDomGuard();
  }

  window.__ytContainerApplyCosmeticCss = applyCosmeticCss;
})();
