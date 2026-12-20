(() => {
  const $ = id => document.getElementById(id);
  const dialog = $('shotDialog'), canvas = $('shotCanvas'), ctx = canvas.getContext('2d');
  const work = document.createElement('canvas'), ink = work.getContext('2d');
  const clean = document.createElement('canvas'), cleanCtx = clean.getContext('2d');
  const tools = Array.from(dialog.querySelectorAll('[data-tool]'));
  const hints = {crop:'Drag around what you want to keep, then tap Apply crop.',cover:'Drag a box over the subtitles to hide them completely.',blur:'Drag a box over text to blur it. Use Cover if letters are still visible.',draw:'Draw over the words with an opaque brush.'};
  window._shotHistory = window._shotHistory || [];
  window._shotLastSrc = window._shotLastSrc || '';
  let history = [], tool = 'cover', drag = null, crop = null, generation = 0;
  function fitCanvas() {
    const stage = canvas.parentElement;
    const maxW = Math.max(240, (stage && stage.clientWidth) || 360);
    const maxH = Math.max(220, Math.round(window.innerHeight * 0.56));
    const sc = Math.min(maxW / Math.max(1, work.width), maxH / Math.max(1, work.height));
    canvas.style.width = Math.max(1, Math.round(work.width * sc)) + 'px';
    canvas.style.height = Math.max(1, Math.round(work.height * sc)) + 'px';
  }
  function render() {
    canvas.width = work.width; canvas.height = work.height;
    fitCanvas();
    ctx.drawImage(work,0,0);
    const r = drag && tool !== 'draw' ? rect(drag.start,drag.end) : crop;
    if (r && r.w && r.h) {
      ctx.fillStyle = '#d4af6a3b'; ctx.fillRect(r.x,r.y,r.w,r.h);
      ctx.strokeStyle = '#f4daa3'; ctx.lineWidth = Math.max(2,work.width/300);
      ctx.setLineDash([ctx.lineWidth*3,ctx.lineWidth*2]); ctx.strokeRect(r.x,r.y,r.w,r.h);
    }
    $('shotCrop').hidden = tool !== 'crop';
    $('shotCrop').disabled = !crop;
    $('shotUse').disabled = !!crop;
    $('shotUndo').disabled = !history.length && !crop;
  }
  function select(t) {
    if (drag) return;
    tool=t; crop=null;
    tools.forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.tool===t)));
    $('shotHint').textContent=hints[t]; render();
  }
  function backup() {
    return {
      work: ink.getImageData(0,0,work.width,work.height),
      clean: cleanCtx.getImageData(0,0,clean.width,clean.height)
    };
  }
  function remember(snapshot) {
    history.push(snapshot); if (history.length>10) history.shift();
  }
  function restore(s) {
    work.width=s.work.width; work.height=s.work.height; ink.putImageData(s.work,0,0);
    clean.width=s.clean.width; clean.height=s.clean.height; cleanCtx.putImageData(s.clean,0,0);
  }
  function point(e) {
    const b=canvas.getBoundingClientRect();
    return {x:Math.min(work.width,Math.max(0,Math.round((e.clientX-b.left)*work.width/b.width))),y:Math.min(work.height,Math.max(0,Math.round((e.clientY-b.top)*work.height/b.height)))};
  }
  function rect(a,b) {return {x:Math.min(a.x,b.x),y:Math.min(a.y,b.y),w:Math.abs(a.x-b.x),h:Math.abs(a.y-b.y)};}
  function stroke(a,b) {
    const size=Math.max(4,Number($('shotWidth').value)*work.width/Math.max(1,canvas.getBoundingClientRect().width));
    ink.strokeStyle=ink.fillStyle='#101510'; ink.lineWidth=size; ink.lineCap='round';
    ink.beginPath();
    if(a.x===b.x && a.y===b.y){ink.arc(b.x,b.y,size/2,0,Math.PI*2);ink.fill();}
    else {ink.moveTo(a.x,a.y);ink.lineTo(b.x,b.y);ink.stroke();}
  }
  function mask(r) {
    if(tool==='cover'){ink.fillStyle='#101510';ink.fillRect(r.x,r.y,r.w,r.h);return;}
    const sm=document.createElement('canvas');
    const factor=Math.max(10,Math.round(work.width/32));
    sm.width=Math.max(1,Math.round(r.w/factor));sm.height=Math.max(1,Math.round(r.h/factor));
    const sx=sm.getContext('2d');sx.imageSmoothingQuality='high';sx.drawImage(work,r.x,r.y,r.w,r.h,0,0,sm.width,sm.height);
    ink.save();ink.imageSmoothingEnabled=true;ink.drawImage(sm,0,0,sm.width,sm.height,r.x,r.y,r.w,r.h);ink.restore();
  }
  function applyNoteToSentences(quiet) {
    const note = $('shotNote');
    if (!note) return 0;
    const lines = note.value.split(String.fromCharCode(10)).map(s => s.trim()).filter(Boolean);
    if (!lines.length) { if (!quiet) toast('Sticky note is empty'); return 0; }
    let added = 0;
    for (const line of lines) {
      const emptySlot = sentenceSlots.find(s => !s.text.trim());
      if (emptySlot) {
        emptySlot.text = line;
        emptySlot.clozedIdx = [];
        emptySlot.pinyin = autoPinyin(line);
        emptySlot.pinyinEdited = false;
        added++;
      } else if (sentenceSlots.length < 4) {
        sentenceSlots.push({ text: line, clozedIdx: [], pinyin: autoPinyin(line), pinyinEdited: false, splitClozes: false, mergeAdjacent: true });
        added++;
      } else {
        break;
      }
    }
    renderSentences();
    note.value = '';
    if (added && !quiet) toast('Added ' + added + ' line(s) to Scene Sentences');
    return added;
  }
  canvas.addEventListener('pointerdown',e=>{
    if(drag||e.button!==0)return;
    e.preventDefault();const p=point(e);crop=null;
    drag={id:e.pointerId,start:p,end:p,prior:tool==='draw'?backup():null};
    try{canvas.setPointerCapture(e.pointerId);}catch(_){}
    if(tool==='draw')stroke(p,p);render();
  });
  canvas.addEventListener('pointermove',e=>{
    if(!drag||drag.id!==e.pointerId)return;
    const p=point(e);if(tool==='draw')stroke(drag.end,p);drag.end=p;render();
  });
  canvas.addEventListener('pointerup',e=>{
    if(!drag||drag.id!==e.pointerId)return;
    const p=point(e),r=rect(drag.start,p);
    if(tool==='draw'){stroke(drag.end,p);remember(drag.prior);}
    else if(r.w>=4&&r.h>=4){if(tool==='crop')crop=r;else{remember(backup());mask(r);}}
    drag=null;render();
  });
  function abortStroke(e){if(!drag||drag.id!==e.pointerId)return;if(drag.prior)restore(drag.prior);drag=null;render();}
  canvas.addEventListener('pointercancel',abortStroke);
  canvas.addEventListener('lostpointercapture',abortStroke);
  tools.forEach(b=>b.onclick=()=>select(b.dataset.tool));
  $('shotCrop').onclick=()=>{if(!crop||drag)return;const r=crop;remember(backup());restore({work:ink.getImageData(r.x,r.y,r.w,r.h),clean:cleanCtx.getImageData(r.x,r.y,r.w,r.h)});crop=null;select('cover');};
  $('shotUndo').onclick=()=>{if(drag)return;if(crop)crop=null;else if(history.length)restore(history.pop());render();};
  function maskBottom(mode){if(drag||crop)return;remember(backup());const h=Math.max(24,Math.round(work.height*0.22));const y=work.height-h;if(mode==='cover'){ink.fillStyle='#101713';ink.fillRect(0,y,work.width,h);}else{blurBox({x:0,y:y,w:work.width,h:h});}render();}
  if($('shotBtmStrip'))$('shotBtmStrip').onclick=()=>{if(tool==='cover'||tool==='blur')maskBottom(tool);};
  if ($('shotNoteClear')) $('shotNoteClear').onclick=()=>{ $('shotNote').value=''; };
  if ($('shotNoteOcr')) $('shotNoteOcr').onclick=async()=>{if(drag||crop)return;const b=$('shotNoteOcr'),o=b.textContent;b.disabled=true;b.textContent='OCR...';try{const t=await window.runDragonOcr(work,st=>{b.textContent=st;});if(!t){toast('No Chinese text found');}else{const cur=$('shotNote').value.trim();$('shotNote').value=cur?(cur+String.fromCharCode(10)+t):t;toast('OCR done!');}}catch(e){toast('OCR error: '+(e&&e.message?e.message:e));}finally{b.disabled=false;b.textContent=o;}};
  if ($('shotNoteSend')) $('shotNoteSend').onclick=()=>applyNoteToSentences(false);
  const close=()=>{generation++;drag=null;crop=null;history=[];dialog.hidden=true;document.body.classList.remove('shot-open');$('editShot').focus();};
  $('shotUse').onclick=()=>{if(drag||crop)return;const frontD=work.toDataURL('image/jpeg',.88),backD=clean.toDataURL('image/jpeg',.88);if(typeof window._editingCardImgIdx==='number'&&window._editingCardImgIdx>=0){const cards=loadCards(),c=cards[window._editingCardImgIdx];if(c){c.image=frontD;c.backImage=backD;c.exported=false;saveCards(cards);refreshUI();toast('Card image updated!');}window._editingCardImgIdx=-1;currentImageData='';currentBackImageData='';updateImagePreview();close();return;}if($('shotNote')&&$('shotNote').value.trim()&&sentenceSlots.every(s=>!s.text.trim()))applyNoteToSentences(true);currentImageData=frontD;currentBackImageData=backD;window._shotHistory=history.slice();window._shotLastSrc=currentImageData;updateImagePreview();close();};
  $('shotCancel').onclick=()=>{if(typeof window._editingCardImgIdx==='number'&&window._editingCardImgIdx>=0){window._editingCardImgIdx=-1;currentImageData='';currentBackImageData='';updateImagePreview();}close();};
  window.addEventListener('resize',()=>{if(!dialog.hidden)render();});
  window._closeShotIfOpen=()=>{if(!dialog.hidden){close();return true;}return false;};document.addEventListener('keydown',e=>{if(e.key==='Escape'&&!dialog.hidden)close();});
  $('editShot').onclick=()=>{
    if(!currentImageData)return;
    const src=currentImageData, backSrc=currentBackImageData||currentImageData, n=++generation, img=new Image();
    img.onload=()=>{if(n!==generation||src!==currentImageData)return;history=(window._shotLastSrc&&src===window._shotLastSrc&&Array.isArray(window._shotHistory))?window._shotHistory.slice():[];drag=null;work.width=img.naturalWidth;work.height=img.naturalHeight;ink.drawImage(img,0,0);clean.width=img.naturalWidth;clean.height=img.naturalHeight;cleanCtx.drawImage(img,0,0);if(backSrc!==src){const bi=new Image();bi.onload=()=>{if(n!==generation)return;if(bi.naturalWidth===work.width&&bi.naturalHeight===work.height){cleanCtx.clearRect(0,0,clean.width,clean.height);cleanCtx.drawImage(bi,0,0);}};bi.src=backSrc;}dialog.hidden=false;document.body.classList.add('shot-open');select('cover');$('shotCancel').focus();};
    img.onerror=()=>toast('Could not open screenshot');img.src=src;
  };
})();
