(function(){
  let workerPromise = null;
  function cleanChineseOcr(raw) {
    return String(raw || "")
      .replace(/([\u4e00-\u9fff\u3000-\u303f\uff00-\uffef])\s+(?=[\u4e00-\u9fff\u3000-\u303f\uff00-\uffef])/g, "$1")
      .split(String.fromCharCode(10)).map(function(l){ return l.trim(); }).filter(Boolean).join(String.fromCharCode(10));
  }
  async function getWorker(onStatus) {
    if (!window.Tesseract) throw new Error("OCR engine not loaded");
    if (workerPromise) return workerPromise;
    workerPromise = (async function() {
      const base = new URL("./ocr/", window.location.href).href;
      return await window.Tesseract.createWorker("chi_sim", 1, {
        workerPath: base + "worker.min.js",
        corePath: base + "tesseract-core-lstm.wasm.js",
        langPath: base.slice(0, -1),
        gzip: true,
        workerBlobURL: false,
        logger: function(m) {
          if (onStatus && m && m.status) {
            const pct = typeof m.progress === "number" ? " " + Math.round(m.progress * 100) + "%" : "";
            onStatus(m.status + pct);
          }
        }
      });
    })().catch(function(err) { workerPromise = null; throw err; });
    return workerPromise;
  }
  window.runDragonOcr = async function(imageSource, onStatus) {
    const worker = await getWorker(onStatus);
    const res = await worker.recognize(imageSource);
    return cleanChineseOcr(res && res.data ? res.data.text : "");
  };
})();
