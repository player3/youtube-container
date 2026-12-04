// YouTube TV probes extended MIME parameters (including an impossible frame rate).
// Chromium ignores those parameters. Ask Android decoders instead of falsely
// advertising support for every rate, which causes TV YouTube to hide HFR formats.
(function() {
  'use strict';
  var parameterQuery = /;\s*(?:width|height|framerate|bitrate)\s*=/i;
  var videoType = /^video\/(?:mp4|webm)\s*;/i;

  function install(source) {
    if (!source || typeof source.isTypeSupported !== 'function') return;
    var original = source.isTypeSupported;
    var cache = Object.create(null);
    source.isTypeSupported = function(type) {
      var supported = original.call(this, type);
      if (!supported || typeof type !== 'string' || !videoType.test(type) || !parameterQuery.test(type)) return supported;
      var bridge = window.YTContainerBridge;
      if (!bridge || typeof bridge.checkVideoCapability !== 'function') return supported;
      if (Object.prototype.hasOwnProperty.call(cache, type)) return cache[type];
      try {
        var result = bridge.checkVideoCapability(type);
        if (result === 0 || result === 1) {
          cache[type] = result === 1;
          return cache[type];
        }
      } catch (e) {}
      return supported;
    };
  }

  install(window.MediaSource);
  if (window.ManagedMediaSource !== window.MediaSource) install(window.ManagedMediaSource);
})();
