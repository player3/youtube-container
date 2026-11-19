// SponsorBlock Client-Side Segment Skipper (Powered by Native Privacy API Bridge)
(function() {
  'use strict';

  var activeVideoId = '';
  var activeSegments = [];
  var skippedUuids = {};
  var attachedVideoEl = null;

  function cfg() {
    return window.__YT_CONTAINER_CONFIG__ || {};
  }

  function extractVideoIdFromUrl() {
    try {
      var href = window.location.href || '';
      var match = href.match(/[?&#]v=([a-zA-Z0-9_-]{11})/);
      if (match && match[1]) return match[1];
    } catch (e) {}
    return '';
  }

  function onVideoChanged(newVideoId) {
    if (!newVideoId || newVideoId === activeVideoId) return;
    activeVideoId = newVideoId;
    activeSegments = [];
    skippedUuids = {};

    var c = cfg();
    if (c.sponsorBlockEnabled) {
      requestSegmentsFor(newVideoId);
    }
  }

  function requestSegmentsFor(videoId) {
    if (!videoId) return;
    try {
      if (window.YTContainerBridge && typeof window.YTContainerBridge.requestSponsorSegments === 'function') {
        window.YTContainerBridge.requestSponsorSegments(videoId);
      }
    } catch (e) {}
  }

  function isCategoryEnabled(category) {
    var c = cfg();
    if (!c.sponsorBlockEnabled) return false;
    var list = c.sponsorCategories;
    if (!Array.isArray(list)) return true;
    return list.indexOf(category) !== -1;
  }

  function checkAndSkipSegments(video) {
    var c = cfg();
    if (!c.sponsorBlockEnabled || !video || !activeSegments.length) return;
    if (video.paused && video.currentTime === 0) return;

    var t = video.currentTime;
    for (var i = 0; i < activeSegments.length; i++) {
      var seg = activeSegments[i];
      if (!seg || !isCategoryEnabled(seg.category)) continue;
      if (skippedUuids[seg.uuid]) continue;

      if (t >= seg.start && t < seg.end - 0.35) {
        skippedUuids[seg.uuid] = true;
        var saved = Math.max(0, Math.round(seg.end - t));
        try {
          video.currentTime = seg.end;
          if (window.YTContainerBridge && window.YTContainerBridge.onSponsorSegmentSkipped) {
            window.YTContainerBridge.onSponsorSegmentSkipped(seg.category, saved);
          }
        } catch (e) {}
        break;
      }
    }
  }

  function attachVideoListener() {
    var video = document.querySelector('video');
    if (video && video !== attachedVideoEl) {
      attachedVideoEl = video;
      video.addEventListener('timeupdate', function() {
        checkAndSkipSegments(video);
      });
    }
    var urlVid = extractVideoIdFromUrl();
    if (urlVid && urlVid !== activeVideoId) {
      onVideoChanged(urlVid);
    }
  }

  window.__ytContainerOnVideoDetails = function(info) {
    if (info && info.videoId) {
      onVideoChanged(info.videoId);
    }
  };

  window.__ytContainerOnSponsorSegments = function(videoId, segmentsJson) {
    if (videoId !== activeVideoId) return;
    try {
      var parsed = typeof segmentsJson === 'string' ? JSON.parse(segmentsJson) : segmentsJson;
      if (Array.isArray(parsed)) {
        activeSegments = parsed;
      }
    } catch (e) {}
  };

  window.__ytContainerRefreshSponsorBlock = function() {
    var c = cfg();
    if (c.sponsorBlockEnabled && activeVideoId) {
      skippedUuids = {};
      requestSegmentsFor(activeVideoId);
    }
  };

  setInterval(attachVideoListener, 1000);
})();
