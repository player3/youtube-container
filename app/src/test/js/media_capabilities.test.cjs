const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const script = fs.readFileSync(path.join(__dirname, '../../main/assets/js/00_media_capabilities.js'), 'utf8');
function install(bridge, original = () => true) {
  const window = {MediaSource: {isTypeSupported: original}, YTContainerBridge: bridge};
  vm.runInNewContext(script, {window});
  return window.MediaSource.isTypeSupported;
}
test('TV high-frame-rate probe distinguishes a real rate from an impossible one', () => {
  const results = new Map([
    ['video/webm; codecs="vp9"; framerate=30', 1],
    ['video/webm; codecs="vp9"; framerate=9999', 0],
    ['video/webm; codecs="vp9"; width=3840; height=2160; framerate=60', 1]
  ]);
  const supported = install({checkVideoCapability: type => results.get(type) ?? -1});
  assert.equal(supported('video/webm; codecs="vp9"; framerate=30'), true);
  assert.equal(supported('video/webm; codecs="vp9"; framerate=9999'), false);
  assert.equal(supported('video/webm; codecs="vp9"; width=3840; height=2160; framerate=60'), true);
});
test('an unsupported native configuration stays rejected and is cached', () => {
  let calls = 0;
  const supported = install({checkVideoCapability: () => { calls++; return 0; }});
  const type = 'video/webm; codecs="vp9"; width=7680; height=4320; framerate=120';
  assert.equal(supported(type), false);
  assert.equal(supported(type), false);
  assert.equal(calls, 1);
});
test('never enables a codec rejected by Chromium or changes ordinary/audio queries', () => {
  let calls = 0;
  const supported = install({checkVideoCapability: () => { calls++; return 1; }}, t => !t.includes('unsupported'));
  assert.equal(supported('video/mp4; codecs="unsupported"; framerate=60'), false);
  assert.equal(supported('video/webm; codecs="vp9"'), true);
  assert.equal(supported('audio/webm; codecs="opus"; bitrate=128000'), true);
  assert.equal(calls, 0);
});
test('missing, failing, or out-of-scope bridge preserves the browser result', () => {
  const type = 'video/mp4; codecs="avc1.64002A"; framerate=60';
  assert.equal(install(undefined)(type), true);
  assert.equal(install({checkVideoCapability: () => -1})(type), true);
  assert.equal(install({checkVideoCapability: () => {throw new Error('bridge unavailable');}})(type), true);
});
