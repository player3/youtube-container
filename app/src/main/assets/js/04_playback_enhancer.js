// Playback Enhancer: Background Playback, Quality Lock, and Live Config Sync
(function() {
  'use strict';

  var QUALITY_RANK = ['tiny', 'small', 'medium', 'large', 'hd720', 'hd1080', 'hd1440', 'hd2160', 'highres'];
  var lastQualityAppliedSrc = '';

  function cfg() {
    return window.__YT_CONTAINER_CONFIG__ || {};
  }

  // ===== 1. Background Playback Visibility Spoofing =====
  function installVisibilityHooks() {
    try {
      var hiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden');
      var visDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');

      Object.defineProperty(document, 'hidden', {
        configurable: true,
        get: function() {
          if (cfg().backgroundPlaybackEnabled) return false;
          return hiddenDesc && hiddenDesc.get ? hiddenDesc.get.call(document) : false;
        }
      });
      Object.defineProperty(document, 'webkitHidden', {
        configurable: true,
        get: function() {
          if (cfg().backgroundPlaybackEnabled) return false;
          return hiddenDesc && hiddenDesc.get ? hiddenDesc.get.call(document) : false;
        }
      });
      Object.defineProperty(document, 'visibilityState', {
        configurable: true,
        get: function() {
          if (cfg().backgroundPlaybackEnabled) return 'visible';
          return visDesc && visDesc.get ? visDesc.get.call(document) : 'visible';
        }
      });
      Object.defineProperty(document, 'webkitVisibilityState', {
        configurable: true,
        get: function() {
          if (cfg().backgroundPlaybackEnabled) return 'visible';
          return visDesc && visDesc.get ? visDesc.get.call(document) : 'visible';
        }
      });
    } catch (e) {}

    var blockedEvents = ['visibilitychange', 'webkitvisibilitychange', 'blur', 'pagehide'];
    for (var i = 0; i < blockedEvents.length; i++) {
      (function(evtName) {
        window.addEventListener(evtName, function(e) {
          if (cfg().backgroundPlaybackEnabled) {
            e.stopImmediatePropagation();
          }
        }, true);
        document.addEventListener(evtName, function(e) {
          if (cfg().backgroundPlaybackEnabled) {
            e.stopImmediatePropagation();
          }
        }, true);
      })(blockedEvents[i]);
    }
  }

  // ===== 2. Preferred Quality Lock =====
  function syncQualityLocalStorage(targetQuality) {
    if (!targetQuality || targetQuality === 'auto') return;
    try {
      var now = Date.now();
      var payload = JSON.stringify({
        data: JSON.stringify({ quality: targetQuality, previousQuality: targetQuality }),
        expiration: now + 30 * 24 * 60 * 60 * 1000,
        creation: now
      });
      window.localStorage.setItem('yt-player-quality', payload);
    } catch (e) {}
  }

  function findYouTubePlayer() {
    var candidates = [
      document.getElementById('movie_player'),
      document.querySelector('.html5-video-player'),
      document.querySelector('ytlr-video-player')
    ];
    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      if (el && (typeof el.setPlaybackQualityRange === 'function' || typeof el.setPlaybackQuality === 'function')) {
        return el;
      }
    }
    return null;
  }

  function applyPreferredQuality(force) {
    var target = cfg().preferredQuality;
    if (!target || target === 'auto') return;

    syncQualityLocalStorage(target);

    var video = document.querySelector('video');
    var src = video ? (video.currentSrc || video.src || '') : '';
    if (!force && src && src === lastQualityAppliedSrc) return;

    var player = findYouTubePlayer();
    if (!player) return;

    try {
      var chosen = target;
      if (typeof player.getAvailableQualityLevels === 'function') {
        var levels = player.getAvailableQualityLevels();
        if (Array.isArray(levels) && levels.length > 0) {
          var targetRank = QUALITY_RANK.indexOf(target);
          var bestLevel = null;
          var bestRank = -1;
          for (var i = 0; i < levels.length; i++) {
            var lv = levels[i];
            var r = QUALITY_RANK.indexOf(lv);
            if (r !== -1 && (targetRank === -1 || r <= targetRank) && r > bestRank) {
              bestRank = r;
              bestLevel = lv;
            }
          }
          if (bestLevel) {
            chosen = bestLevel;
          }
        }
      }

      if (typeof player.setPlaybackQualityRange === 'function') {
        player.setPlaybackQualityRange(chosen, chosen);
      }
      if (typeof player.setPlaybackQuality === 'function') {
        player.setPlaybackQuality(chosen);
      }
      if (src) {
        lastQualityAppliedSrc = src;
      }
    } catch (e) {}
  }

  // ===== 3. Native Media Controls Bridge =====
  window.__ytContainerTogglePlayPause = function() {
    var video = document.querySelector('video');
    if (!video) return false;
    if (video.paused) {
      video.play();
      return true;
    } else {
      video.pause();
      return false;
    }
  };

  window.__ytContainerPauseMedia = function() {
    var video = document.querySelector('video');
    if (video && !video.paused) {
      video.pause();
    }
  };

  window.__ytContainerIsPlaying = function() {
    var video = document.querySelector('video');
    return !!(video && !video.paused && !video.ended && video.readyState > 2);
  };

  // ===== 4. Live Config Update from Native Settings UI =====
  window.__ytContainerUpdateConfig = function(newConfigJson) {
    try {
      var next = typeof newConfigJson === 'string' ? JSON.parse(newConfigJson) : newConfigJson;
      window.__YT_CONTAINER_CONFIG__ = next;
      if (typeof window.__ytContainerApplyCosmeticCss === 'function') {
        window.__ytContainerApplyCosmeticCss();
      }
      if (typeof window.__ytContainerRefreshSponsorBlock === 'function') {
        window.__ytContainerRefreshSponsorBlock();
      }
      lastQualityAppliedSrc = '';
      applyPreferredQuality(true);
    } catch (e) {}
  };

  // Suppress "Are you still watching?" idle pause prompts on TV
  function dismissIdleConfirmDialog() {
    try {
      var confirmBtn = document.querySelector('yt-confirm-dialog-renderer #confirm-button, ytlr-confirm-dialog-renderer [aria-label*="Yes"], ytlr-confirm-dialog-renderer [aria-label*="继续"]');
      if (confirmBtn && confirmBtn.offsetParent !== null) {
        confirmBtn.click();
      }
    } catch (e) {}
  }

  installVisibilityHooks();
  syncQualityLocalStorage(cfg().preferredQuality);

  setInterval(function() {
    applyPreferredQuality(false);
    dismissIdleConfirmDialog();
    try {
      if (window.YTContainerBridge && window.YTContainerBridge.onPlaybackStateChanged) {
        window.YTContainerBridge.onPlaybackStateChanged(window.__ytContainerIsPlaying());
      }
    } catch (e) {}
  }, 2000);
})();
