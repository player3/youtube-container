// Layer 2: InnerTube JSON & Network Response Pruner
(function() {
  'use strict';

  var cfg = function() {
    return window.__YT_CONTAINER_CONFIG__ || {};
  };

  var AD_KEYS = {
    adPlacements: true,
    playerAds: true,
    adSlots: true,
    adBreakHeartbeatParams: true,
    adBreakParams: true,
    adSafetyReason: true,
    adBreakServiceRenderer: true,
    adInfoRenderer: true
  };

  var AD_RENDERER_KEYS = {
    adSlotRenderer: true,
    promotedSparklesWebRenderer: true,
    promotedSparklesTextSearchRenderer: true,
    displayAdRenderer: true,
    bannerPromoRenderer: true,
    statementBannerRenderer: true,
    inFeedAdLayoutRenderer: true,
    compactPromotedVideoRenderer: true,
    promotedVideoRenderer: true,
    actionCompanionAdRenderer: true,
    brandVideoShelfRenderer: true,
    feedNudgeRenderer: true,
    searchPyvRenderer: true,
    mealbarPromoRenderer: true
  };

  var AD_QUICK_MARKER_RE = /(adPlacements|playerAds|adSlots|adSlotRenderer|promotedSparkles|displayAdRenderer|inFeedAdLayoutRenderer|compactPromotedVideoRenderer|promotedVideoRenderer|bannerPromoRenderer|adBreakHeartbeatParams)/;

  function bridgeCall(method) {
    try {
      var bridge = window.YTContainerBridge;
      if (bridge && typeof bridge[method] === 'function') {
        var args = Array.prototype.slice.call(arguments, 1);
        return bridge[method].apply(bridge, args);
      }
    } catch (e) {}
    return undefined;
  }

  function extractAndNotifyVideoDetails(obj) {
    try {
      if (!obj || typeof obj !== 'object') return;
      var details = obj.videoDetails;
      if (details && details.videoId) {
        var info = {
          videoId: String(details.videoId || ''),
          title: String(details.title || ''),
          author: String(details.author || ''),
          lengthSeconds: Number(details.lengthSeconds || 0)
        };
        if (typeof window.__ytContainerOnVideoDetails === 'function') {
          window.__ytContainerOnVideoDetails(info);
        }
        bridgeCall('onVideoMetadata', info.videoId, info.title, info.author);
      }
    } catch (e) {}
  }

  function hasAdRendererKey(item) {
    if (!item || typeof item !== 'object') return false;
    var keys = Object.keys(item);
    for (var i = 0; i < keys.length; i++) {
      if (AD_RENDERER_KEYS[keys[i]]) return true;
    }
    if (item.richItemRenderer && item.richItemRenderer.content) {
      return hasAdRendererKey(item.richItemRenderer.content);
    }
    if (item.itemSectionRenderer && Array.isArray(item.itemSectionRenderer.contents)) {
      var c = item.itemSectionRenderer.contents;
      if (c.length === 1 && hasAdRendererKey(c[0])) return true;
    }
    return false;
  }

  function pruneNode(node, depth, counter) {
    if (!node || typeof node !== 'object' || depth > 28) return;

    if (Array.isArray(node)) {
      for (var i = node.length - 1; i >= 0; i--) {
        var elem = node[i];
        if (hasAdRendererKey(elem)) {
          node.splice(i, 1);
          counter.count++;
        } else {
          pruneNode(elem, depth + 1, counter);
        }
      }
      return;
    }

    var keys = Object.keys(node);
    for (var k = 0; k < keys.length; k++) {
      var key = keys[k];
      if (AD_KEYS[key] || AD_RENDERER_KEYS[key]) {
        if (Array.isArray(node[key])) {
          if (node[key].length > 0) {
            counter.count += node[key].length;
            node[key] = [];
          }
        } else if (node[key] !== undefined && node[key] !== null) {
          delete node[key];
          counter.count++;
        }
      } else {
        var val = node[key];
        if (val && typeof val === 'object') {
          pruneNode(val, depth + 1, counter);
        }
      }
    }
  }

  function pruneInnertubePayload(obj, sourceLabel) {
    if (!obj || typeof obj !== 'object') return obj;
    extractAndNotifyVideoDetails(obj);
    var c = cfg();
    if (!c.adBlockEnabled || !c.innertubePruneEnabled) return obj;

    var counter = { count: 0 };
    try {
      pruneNode(obj, 0, counter);
      if (counter.count > 0) {
        bridgeCall('onInnertubeAdStripped', sourceLabel || 'innertube', counter.count);
      }
    } catch (e) {}
    return obj;
  }

  function isInnertubeUrl(url) {
    if (!url || typeof url !== 'string') return false;
    return url.indexOf('/youtubei/v1/player') !== -1 ||
      url.indexOf('/youtubei/v1/next') !== -1 ||
      url.indexOf('/youtubei/v1/browse') !== -1 ||
      url.indexOf('/youtubei/v1/search') !== -1 ||
      url.indexOf('/youtubei/v1/reel') !== -1 ||
      url.indexOf('/youtubei/v1/get_watch') !== -1;
  }

  function isMidrollUrl(url) {
    return typeof url === 'string' && url.indexOf('get_midroll_info') !== -1;
  }

  // 1. Hook JSON.parse (fast path check before recursion)
  var origJsonParse = JSON.parse;
  JSON.parse = function(text, reviver) {
    var result = origJsonParse.apply(this, arguments);
    try {
      if (typeof text === 'string' && text.length > 64) {
        if (text.indexOf('"videoDetails"') !== -1) {
          extractAndNotifyVideoDetails(result);
        }
        var c = cfg();
        if (c.adBlockEnabled && c.innertubePruneEnabled && AD_QUICK_MARKER_RE.test(text)) {
          pruneInnertubePayload(result, 'json_parse');
        }
      }
    } catch (e) {}
    return result;
  };

  // 2. Hook window.fetch
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function(input, init) {
      var url = '';
      try {
        url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
      } catch (e) {}

      var c = cfg();
      if (c.adBlockEnabled && c.innertubePruneEnabled && isMidrollUrl(url)) {
        bridgeCall('onInnertubeAdStripped', 'midroll_fetch', 1);
        return Promise.resolve(new Response('{}', {
          status: 200,
          headers: { 'Content-Type': 'application/json' }
        }));
      }

      var fetchPromise = origFetch.apply(this, arguments);
      if (!isInnertubeUrl(url)) {
        return fetchPromise;
      }

      return fetchPromise.then(function(response) {
        try {
          var contentType = response.headers ? (response.headers.get('content-type') || '') : '';
          if (contentType.indexOf('json') === -1 && contentType.indexOf('text') === -1) {
            return response;
          }
          var cloned = response.clone();
          return cloned.text().then(function(bodyText) {
            if (!bodyText || bodyText.charAt(0) !== '{') {
              return response;
            }
            var parsed = origJsonParse.call(JSON, bodyText);
            pruneInnertubePayload(parsed, 'fetch');
            var headers = new Headers(response.headers);
            headers.delete('content-length');
            return new Response(JSON.stringify(parsed), {
              status: response.status,
              statusText: response.statusText,
              headers: headers
            });
          }).catch(function() {
            return response;
          });
        } catch (e) {
          return response;
        }
      });
    };
  }

  // 3. Hook XMLHttpRequest
  var origXhrOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function(method, url) {
    this.__ytContainerUrl = typeof url === 'string' ? url : String(url || '');
    return origXhrOpen.apply(this, arguments);
  };

  var origXhrSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function() {
    var xhr = this;
    var url = xhr.__ytContainerUrl || '';
    if (isInnertubeUrl(url) || isMidrollUrl(url)) {
      xhr.addEventListener('readystatechange', function() {
        if (xhr.readyState !== 4 || xhr.__ytContainerPatched) return;
        xhr.__ytContainerPatched = true;
        try {
          var c = cfg();
          if (c.adBlockEnabled && c.innertubePruneEnabled && isMidrollUrl(url)) {
            Object.defineProperty(xhr, 'responseText', { get: function() { return '{}'; } });
            Object.defineProperty(xhr, 'response', { get: function() { return '{}'; } });
            bridgeCall('onInnertubeAdStripped', 'midroll_xhr', 1);
            return;
          }
          if (xhr.responseType && xhr.responseType !== '' && xhr.responseType !== 'text') return;
          var raw = xhr.responseText;
          if (!raw || raw.charAt(0) !== '{') return;
          var parsed = origJsonParse.call(JSON, raw);
          pruneInnertubePayload(parsed, 'xhr');
          var cleaned = JSON.stringify(parsed);
          Object.defineProperty(xhr, 'responseText', { get: function() { return cleaned; } });
          Object.defineProperty(xhr, 'response', { get: function() { return cleaned; } });
        } catch (e) {}
      });
    }
    return origXhrSend.apply(this, arguments);
  };

  // 4. Guard SSR initial globals
  function guardGlobal(propName) {
    var currentVal = window[propName];
    if (currentVal && typeof currentVal === 'object') {
      pruneInnertubePayload(currentVal, propName);
    }
    try {
      Object.defineProperty(window, propName, {
        configurable: true,
        enumerable: true,
        get: function() { return currentVal; },
        set: function(v) {
          currentVal = (v && typeof v === 'object') ? pruneInnertubePayload(v, propName) : v;
        }
      });
    } catch (e) {}
  }

  guardGlobal('ytInitialPlayerResponse');
  guardGlobal('ytInitialData');

  window.__ytContainerPrunePayload = pruneInnertubePayload;
})();
