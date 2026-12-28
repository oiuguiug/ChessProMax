function refresh(){
  try{
    const s = JSON.parse(AndroidBridge.getState());
    document.getElementById('engine').textContent = 'المحرك: ' + (s.engine || '-') + ' | Eval: ' + s.eval;
    const pct = Math.max(5, Math.min(95, 50 + s.eval * 8));
    document.getElementById('fill').style.width = pct + '%';
    const ul = document.getElementById('lines');
    ul.innerHTML = '';
    (s.lines || []).forEach(function(l){ const li=document.createElement('li'); li.textContent=l; ul.appendChild(li); });
  }catch(e){}
}
setInterval(refresh, 1000);
refresh();
