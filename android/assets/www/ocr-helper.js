(function(){
  let workerPromise = null;

  function cleanChineseOcr(raw) {
    return String(raw || '')
      .replace(/([\u4e00-\u9fff\u3000-\u303f\uff00-\uffef])\s+(?=[\u4e00-\u9fff\u3000-\u303f\uff00-\uffef])/g, '$1')
      .split('\n').map(l => l.trim()).filter(Boolean).join('\n');
  }

  function b64ToBlobUrl(b64, mime) {
    const bin = atob(b64);
    const len = bin.length;
    const arr = new Uint8Array(len);
    for (let i = 0; i < len; i++) arr[i] = bin.charCodeAt(i);
    return URL.createObjectURL(new Blob([arr], { type: mime }));
  }

  async function getWorker(onStatus) {
    if (!window.Tesseract) throw new Error('OCR engine not loaded');
    if (workerPromise) return workerPromise;
    workerPromise = (async () => {
      const base = new URL('./ocr/', window.location.href).href;
      let workerPath = base + 'worker.min.js';
      let corePath = base + 'tesseract-core-lstm.wasm.js';
      let langPath = base.slice(0, -1);
      let useBlob = false;

      // In Android WebView file://, convert bundled assets to blob URLs if AndroidBridge.readAssetBase64 is available
      if (window.location.protocol === 'file:' && window.AndroidBridge && window.AndroidBridge.readAssetBase64) {
        try {
          const wB64 = window.AndroidBridge.readAssetBase64('ocr/worker.min.js');
          const cB64 = window.AndroidBridge.readAssetBase64('ocr/tesseract-core-lstm.wasm.js');
          if (wB64 && cB64) {
            workerPath = b64ToBlobUrl(wB64, 'application/javascript');
            corePath = b64ToBlobUrl(cB64, 'application/javascript');
            useBlob = true;
          }
        } catch (e) {}
      }

      return await window.Tesseract.createWorker('chi_sim', 1, {
        workerPath,
        corePath,
        langPath,
        gzip: true,
        workerBlobURL: useBlob,
        logger: m => {
          if (onStatus && m && m.status) {
            const pct = typeof m.progress === 'number' ? ' ' + Math.round(m.progress * 100) + '%' : '';
            onStatus(m.status + pct);
          }
        }
      });
    })().catch(err => { workerPromise = null; throw err; });
    return workerPromise;
  }

  window.runDragonOcr = async function(imageSource, onStatus) {
    const worker = await getWorker(onStatus);
    const { data: { text } } = await worker.recognize(imageSource);
    return cleanChineseOcr(text);
  };
})();
