'use strict';
(() => {
const $=id=>document.getElementById(id), D=window.SKY_DATA, A=window.Astronomy, t=Math.PI/180;
const cv=$('chart'), ctx=cv.getContext('2d'), status=$('status'), sheet=$('sheet'), content=$('content');
const clamp=(n,lo,hi)=>Math.max(lo,Math.min(hi,n)), wrap=a=>(a%360+360)%360;
const dot=(a,b)=>a[0]*b[0]+a[1]*b[1]+a[2]*b[2];
const unit=(ra,dec)=>[Math.cos(ra*t)*Math.cos(dec*t),Math.sin(ra*t)*Math.cos(dec*t),Math.sin(dec*t)];
const hor=(az,alt)=>[Math.cos(az*t)*Math.cos(alt*t),-Math.sin(az*t)*Math.cos(alt*t),Math.sin(alt*t)];
const azAlt=v=>[wrap(Math.atan2(-v[1],v[0])/t),Math.asin(clamp(v[2],-1,1))/t];
const format=n=>Math.round(n)+'°', obj=[], byId=new Map();
function add(o){ obj.push(o); byId.set(o.id,o); o.query=(o.name+' '+o.id+' '+o.alias).toLowerCase().replace(/\s+/g,''); return o }
const stars=D.stars.map(([i,n,s,ra,dec,m,bv,pmA,pmD,px,pxKind,spectral])=>add({id:'HR '+i,name:n||s||'HR '+i,named:!!n,alias:s,kind:'Star',mag:m,eq:unit(ra,dec),bv:parseFloat(bv),ra,dec,px,pxKind,spectral,pm:[-pmA*Math.sin(ra*t)-pmD*Math.cos(ra*t)*Math.sin(dec*t),pmA*Math.cos(ra*t)-pmD*Math.sin(ra*t)*Math.sin(dec*t),pmD*Math.cos(dec*t)]}));
const types={GAL:'Galaxy',GC:'Globular cluster',OC:'Open cluster',EN:'Emission nebula',RN:'Reflection nebula',PN:'Planetary nebula',SNR:'Supernova remnant',DN:'Dark nebula',SC:'Star cloud',AST:'Asterism',DBL:'Double star'};
const deep=D.deep.map(([i,n,s,k,ra,dec,m,con])=>add({id:i,name:n||i,alias:s,kind:types[k]||k,mag:m,eq:unit(ra,dec),con}));
const figures=D.figures.map(([a,n,segments])=>{
 const links=segments.map(seg=>seg.map(hr=>byId.get('HR '+hr)).filter(Boolean)).filter(seg=>seg.length>=2);
 const points=[...new Set(links.flat())], v=points.reduce((p,o)=>p.map((x,i)=>x+o.eq[i]),[0,0,0]), len=Math.hypot(...v)||1;
 return add({id:'CON '+a,name:n,alias:a,kind:'Constellation',eq:v.map(x=>x/len),links,lore:D.lore[a],mag:null});
});
const moving=['Sun','Moon','Mercury','Venus','Mars','Jupiter','Saturn','Uranus','Neptune'].map(n=>add({id:'@'+n.toUpperCase(),name:n,alias:'',kind:n==='Sun'?'Our star':n==='Moon'?'Natural satellite':'Planet',mag:null,body:true}));
const clock=()=>window.SKY_DEMO ? new Date('2026-12-18T21:00:00Z'):new Date();
let lat=51.4779,lon=0,place='Greenwich example',az=155,alt=37,fov=72,lines=true,labels=true,night=false,limit=5.5;
let camera=false,camFov=60,art=true,band=true,grid=false,showHorizon=true,showDeep=true,att=null,last='',pending=false,hits=[],target=null,w=1,h=1,sceneDate,observer,active='',opener=null,detailReturn='search';
const bridge=cmd=>{ const b=window.webkit?.messageHandlers?.sky;if(b){b.postMessage(cmd);return true}return false };
function note(s){last=s;setStatus()}
function setStatus(){status.textContent=last||place+' · '+(att?'Pointing':'Drag to explore')}
const jMoons=['Io','Europa','Ganymede','Callisto'].map(n=>add({id:'@JUPITER/'+n,name:n,alias:'Jupiter',kind:'Jupiter moon',moon:true}));
function refresh(){
 sceneDate=clock(); observer=new A.Observer(lat,lon,0);
 const r=A.Rotation_EQJ_HOR(sceneDate,observer).rot;SkyLayers.update(r);
 const years=(sceneDate.getTime()/86400000-10957.5)/365.25, epos=A.HelioVector('Earth',sceneDate),earth=[epos.x,epos.y,epos.z];
 for(const o of obj){
   if(!o.eq)continue;
   let q=o.eq;if(o.pm){q=q.map((v,i)=>v+(o.pm[i]*years-Math.max(0,o.px)*earth[i])*t/3600);const norm=Math.hypot(...q);q=q.map(v=>v/norm)}
   const [x,y,z]=q;o.v=[x*r[0][0]+y*r[1][0]+z*r[2][0],x*r[0][1]+y*r[1][1]+z*r[2][1],x*r[0][2]+y*r[1][2]+z*r[2][2]];
 }
 for(const o of moving){
   const e=A.Equator(o.name,sceneDate,observer,true,true), p=A.Horizon(sceneDate,observer,e.ra,e.dec);
   o.v=hor(p.azimuth,p.altitude);
   const illum=A.Illumination(o.name,sceneDate);o.mag=illum.mag;o.phase=illum.phase_fraction;o.dist=e.dist;
   const radKm={Sun:695700,Moon:1737.4,Mercury:2439.7,Venus:6051.8,Mars:3389.5,Jupiter:71492,Saturn:60268,Uranus:25559,Neptune:24764};o.radius=radKm[o.name]/(o.dist*149597870.7);
 }
 const jup=byId.get('@JUPITER'), centre=A.Equator('Jupiter',sceneDate,observer,false,true).vec;
 const systems=A.JupiterMoons(new Date(sceneDate.getTime()-jup.dist*499004.784)),base=[centre.x,centre.y,centre.z];
 for(let o of jMoons){const off=systems[o.name.toLowerCase()],offset=[off.x,off.y,off.z],v=base.map((x,i)=>x+offset[i]),d=Math.hypot(...v),q=v.map(x=>x/d);
   o.v=[0,1,2].map(i=>q[0]*r[0][i]+q[1]*r[1][i]+q[2]*r[2][i]);
   o.dist=d;const behind=dot(offset,base)>0,sep=Math.acos(clamp(dot(o.v,jup.v),-1,1));o.hidden=behind&&sep<jup.radius
 }
 setStatus(); drawSoon();
}
const colour=o=>night?'#f08c79':o.body?'#ffe4a4':o.bv>1.15?'#ffd3aa':o.bv<0.15?'#c4deff':'#e6edf1';
function basis(){
 return att||{front:hor(az,alt),right:[-Math.sin(az*t),-Math.cos(az*t),0],up:[-Math.cos(az*t)*Math.sin(alt*t),Math.sin(az*t)*Math.sin(alt*t),Math.cos(alt*t)]};
}
let b,scale;
function project(v){
 const z=dot(v,b.front); if(z<0.025)return null;
 const x=w/2+scale*dot(v,b.right)/z,y=h/2-scale*dot(v,b.up)/z;
 return [x,y];
}
function inFrame(p,pad=8){return p&&p[0]>-pad&&p[0]<w+pad&&p[1]>-pad&&p[1]<h+pad}
function drawSoon(){if(!pending){pending=true;requestAnimationFrame(()=>{pending=false;draw()})}}
function draw(){
 const d=Math.min(2,window.devicePixelRatio||1);w=cv.clientWidth;h=cv.clientHeight;
 if(!w||!h)return;
 if(cv.width!==Math.round(w*d)||cv.height!==Math.round(h*d)){cv.width=Math.round(w*d);cv.height=Math.round(h*d)}
 ctx.setTransform(d,0,0,d,0,0);ctx.clearRect(0,0,w,h);
 if(!camera){let g=ctx.createLinearGradient(0,0,0,h);g.addColorStop(0,night?'#0a0101':'#040b1c');g.addColorStop(1,night?'#220706':'#122c40');ctx.fillStyle=g;ctx.fillRect(0,0,w,h)}
 b=basis();scale=.5*h/Math.tan((camera?camFov:fov)*t/2);hits=[];
 SkyLayers.paint(ctx,project,inFrame,w,h,{art,band,night,scale},drawSoon);
 if(grid){
   ctx.strokeStyle=night?'#54221e':'#223e54';ctx.lineWidth=.6;ctx.beginPath();
   const path=arr=>{let prev=null;for(const v of arr){let p=project(v);if(p&&prev&&(inFrame(p,50)||inFrame(prev,50))){ctx.moveTo(...prev);ctx.lineTo(...p)}prev=p}};
   for(let az=0;az<360;az+=30)path(Array.from({length:31},(_,i)=>hor(az,i*3)));
   for(let alt=15;alt<90;alt+=15)path(Array.from({length:121},(_,i)=>hor(i*3,alt)));
   ctx.stroke()
 }
 // Horizon anchored to the local horizontal plane, not the display bezel.
 if(showHorizon){ctx.strokeStyle=night?'#803d37':'#527185';ctx.lineWidth=1;ctx.beginPath();
 let prev=null;for(let a=0;a<=360;a+=2){let p=project(hor(a,0));if(prev&&p){ctx.moveTo(...prev);ctx.lineTo(...p)}prev=p}ctx.stroke();
 ctx.font='600 12px system-ui';ctx.fillStyle=night?'#e67c6e':'#96d7d1';
 ['N','E','S','W'].forEach((s,i)=>{let p=project(hor(i*90,0));if(inFrame(p))ctx.fillText(s,p[0]+4,p[1]-6)})}
 if(lines){ctx.strokeStyle=night?'#773d34':'#405b78';ctx.lineWidth=1;ctx.beginPath();for(const f of figures)for(const seg of f.links){let p=null;for(const o of seg){let q=project(o.v);if(p&&q&&(inFrame(p,100)||inFrame(q,100))){ctx.moveTo(...p);ctx.lineTo(...q)}p=q}}ctx.stroke()}
 const textQueue=[];
 for(const o of stars){
   if(o.mag>limit||o.v[2]<0)continue;
   const p=project(o.v);if(!inFrame(p))continue;
   let r=clamp(2.2-.27*o.mag,.55,3);ctx.fillStyle=colour(o);ctx.beginPath();ctx.arc(...p,r,0,2*Math.PI);ctx.fill();
   hits.push([p,o]);if(o.named&&o.mag<2&&labels)textQueue.push([p,o.name,o.mag])
 }
 for(const o of [...(showDeep?deep:[]),...moving,...((camera?camFov:fov)<=10?jMoons.filter(o=>!o.hidden):[])]){
   if(o.v[2]<0||(!o.body&&!o.moon&&(o.mag===null||o.mag>limit)))continue;
   let p=project(o.v);if(!inFrame(p))continue;ctx.beginPath();
   ctx.strokeStyle=ctx.fillStyle=o.body?colour(o):(night?'#ee8877':'#87d4c6');
   if(o.body||o.moon){
     let radius=o.body?Math.max(2.5,scale*o.radius):1.6;ctx.arc(...p,radius,0,Math.PI*2);
     if(o.name==='Moon'&&radius>2.5){
       const sol=moving[0].v;ctx.fillStyle=night?'#31110d':'#202c40';ctx.fill();ctx.save();ctx.translate(...p);
       const sx=dot(sol,b.right)-(p[0]-w/2)/scale*dot(sol,b.front),sy=-dot(sol,b.up)-(p[1]-h/2)/scale*dot(sol,b.front);
       ctx.rotate(Math.atan2(sy,sx));ctx.beginPath();ctx.arc(0,0,radius,-Math.PI/2,Math.PI/2);
       for(let i=0;i<=40;i++){let y=1-i/20;ctx.lineTo((1-2*o.phase)*Math.sqrt(Math.max(0,1-y*y))*radius,y*radius)}ctx.closePath();ctx.fillStyle=colour(o);ctx.fill();ctx.restore()
     }else ctx.fill()
   }else{ctx.ellipse(...p,5,3,-.6,0,Math.PI*2);ctx.stroke()}
   hits.push([p,o]);if(labels)textQueue.push([p,o.name,o.body?-8:5]);
 }
 ctx.font='12px -apple-system,system-ui';let boxes=[];
 for(const [p,name] of textQueue.sort((a,b)=>a[2]-b[2])){
   let x=p[0]+7,y=p[1]-4,ww=ctx.measureText(name).width;
   if(boxes.some(q=>x<q[0]+q[2]&&x+ww>q[0]&&Math.abs(y-q[1])<14))continue;
   ctx.fillStyle=night?'#ffa18f':'#e0eaf1';ctx.fillText(name,x,y);boxes.push([x,y,ww])
 }
 $('tools').hidden=false; // First frame is interactive; do not expose dead tool buttons during a cold launch.
 let [bearing,elevation]=azAlt(b.front);
 $('readout').textContent=format(bearing)+' az · '+format(elevation)+' alt · '+format(camera?camFov:fov)+' field'+(camera?' · camera':'');
 if(target){let p=project(target.v),sep=Math.acos(clamp(dot(target.v,b.front),-1,1))/t;
   let angle=Math.atan2(dot(target.v,b.right),dot(target.v,b.up))/t;
   let arrow=['↑','↗','→','↘','↓','↙','←','↖'][Math.round(wrap(angle)/45)%8];
   $('target').textContent=target.name+' · '+(sep<2?'centred':arrow+' '+format(sep))+(target.v[2]<0?' · below horizon':'')+' ×';
   if(inFrame(p)){ctx.beginPath();ctx.arc(...p,13,0,2*Math.PI);ctx.strokeStyle=night?'#ffa18f':'#a9f4da';ctx.lineWidth=2;ctx.stroke()}
 }
}
function make(tag,txt,cls){let e=document.createElement(tag);if(txt!==undefined)e.textContent=txt;if(cls)e.className=cls;return e}
function row(title,sub,act,parent=content){let e=make('button',title,'row');if(sub)e.append(make('small',sub));e.onclick=act;parent.append(e);return e}
function heading(s){content.append(make('h2',s))}
function para(s,cls){content.append(make('p',s,cls))}
function openSheet(key,title){if(!active)opener=document.activeElement;
 active=key;$('sky').inert=true;sheet.hidden=false;$('title').textContent=title;content.replaceChildren();sheet.scrollTop=0;$('close').focus()}
function close(){sheet.hidden=true;$('sky').inert=false;active='';if(opener?.isConnected)opener.focus();drawSoon()}
$('close').onclick=close;document.addEventListener('keydown',e=>{if(e.key==='Escape'&&active)close()});
function subtitle(o){return [o.kind,o.name!==o.id&&!o.body?o.id:'',o.mag!=null?'mag '+o.mag.toFixed(1):''].filter(Boolean).join(' · ')}
function showSearch(){
 openSheet('search','Search');let q=make('input');q.type='search';q.placeholder='Name or catalog number';q.setAttribute('aria-label','Find sky objects');let list=make('div');
 content.append(q,list);
 const paint=()=>{list.replaceChildren();const key=q.value.toLowerCase().replace(/\s+/g,'');
 let found=key?obj.filter(o=>o.query.includes(key)).sort((a,b)=>rank(a,key)-rank(b,key)):[byId.get('HR 2491'),byId.get('M31'),...moving.slice(0,5),byId.get('HR 424')];
 if(!found.length)list.append(make('p','No matches in the offline catalogue.'));
 for(let o of found.slice(0,35))row(o.name,subtitle(o),()=>detail(o,'search'),list)
 };q.oninput=paint;paint();q.focus()
}
function rank(o,k){let n=o.name.toLowerCase().replace(/\s+/g,'');return n===k||o.id.toLowerCase().replace(/\s+/g,'')===k?0:n.startsWith(k)?1:2}
function detail(o,back){
 detailReturn=back;openSheet('detail',o.name);para(subtitle(o),'meta');let aa=azAlt(o.v);
 para(format(aa[1])+' altitude · '+format(aa[0])+' azimuth · '+(aa[1]<0?'Below horizon':'Above horizon'));
 row('Find in sky','Highlight this object on the chart',()=>{target=o;$('target').hidden=false;if(!att){[az,alt]=azAlt(o.v)}close()});
 if(o.px>.01)para('Catalogue distance: about '+Math.round(3.26156/o.px)+' light-years'+(o.pxKind==='D'?' (binary-orbit estimate).':' (parallax estimate).'),'meta');
 if(o.spectral)para('Spectral type: '+o.spectral,'meta');
 if(o.dist)para(o.name==='Moon'?'Distance: '+Math.round(o.dist*149597870.7).toLocaleString()+' km':'Distance: '+o.dist.toFixed(3)+' AU','meta');
 if(!o.moon){
   let name=o.body?o.name:'Star1';
   if(!o.body){const q=o.eq;A.DefineStar('Star1',wrap(Math.atan2(q[1],q[0])/t)/15,Math.asin(clamp(q[2],-1,1))/t,1e7)}
   const event=dir=>{let ev=A.SearchRiseSet(name,observer,dir,sceneDate,1);return ev?ev.date.toLocaleTimeString(undefined,{hour:'2-digit',minute:'2-digit'}):'none in next 24 h'};
   para('Next rise: '+event(1)+' · next set: '+event(-1)+' (phone time).','meta')
 }
 const fact=D.facts[o.id]; if(fact){para(fact[1]);if(fact[2])para(fact[2])}
 if(o.lore){heading(o.lore[0]);para(o.lore[3])}
 const im=D.images[o.id];if(im){const e=make('img');e.src='object_images/'+encodeURIComponent(im[0]);e.alt=o.name;e.className='photo';content.append(e);para(im[3]+' · '+im[4],'meta')}
 const moons=Object.entries(D.images).filter(([key])=>key.startsWith(o.id+'/'));
 if(moons.length){heading('Moon gallery');for(let [key,img] of moons){let details=make('details'),nm=key.split('/')[1];details.append(make('summary',nm));let pic=make('img');pic.className='photo';pic.loading='lazy';pic.src='object_images/'+encodeURIComponent(img[0]);pic.alt=nm;details.append(pic,make('p',img[3]+' · '+img[4],'meta'));content.append(details)}}
 if(o.links){heading('Brightest figure stars');let bright=[...new Set(o.links.flat())].sort((a,b)=>a.mag-b.mag).slice(0,5);for(let star of bright)row(star.name,subtitle(star),()=>detail(star,back))}
 if(back==='tonight')row('Back to Tonight','',showTonight);else row('Back to Search','',showSearch)
}
function showTonight(){
 openSheet('tonight','Tonight');para(place+' · '+sceneDate.toLocaleDateString(undefined,{month:'short',day:'numeric',year:'numeric'}),'meta');
 const midnight=new Date(sceneDate); // 'next' events are measured from now for every longitude.
 const dusk=A.SearchAltitude('Sun',observer,-1,midnight,1,-18),dawn=A.SearchAltitude('Sun',observer,1,midnight,1,-18);
 const pretty=x=>x?x.date.toLocaleString(undefined,{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'}):'none in the next 24 h';
 heading('Dark sky');para('Next astronomical dusk: '+pretty(dusk)+'. Next dawn: '+pretty(dawn)+'. Times use your phone’s time zone.');
 const phase=A.MoonPhase(sceneDate);para('Moon: '+Math.round((1-Math.cos(phase*t))*50)+'% illuminated.');
 heading('Above the horizon now');
 const visible=[...moving.filter(o=>o.name!=='Sun'),...stars.filter(o=>o.named&&o.mag<1.6),...deep.filter(o=>o.mag!=null&&o.mag<4)].filter(o=>o.v[2]>0);
 visible.sort((a,b)=>(a.mag??7)-(b.mag??7));for(let o of visible.slice(0,12))row(o.name,format(azAlt(o.v)[1])+' altitude · '+o.kind,()=>detail(o,'tonight'));
 const date=sceneDate.toISOString().slice(5,10), activeShowers=D.showers.filter(s=>s[2]<=s[4]?s[2]<=date&&date<=s[4]:date>=s[2]||date<=s[4]);
 if(activeShowers.length){heading('Active meteor showers');for(const s of activeShowers)para(s[1]+' · usual peak '+s[3])}
}
function toggle(label,val,fn){let l=make('label'),i=make('input');i.type='checkbox';i.checked=val;i.onchange=()=>fn(i.checked);l.append(i,document.createTextNode(label));content.append(l)}
function hardware(cmd){if(!bridge(cmd)){note('This control needs the iPhone app. Drag or enter coordinates instead.');if(active==='display')showDisplay()}}
function showDisplay(){
 openSheet('display','Display');if(last)para(last,'meta');
 heading('Observer');para(place+' · '+lat.toFixed(3)+'°, '+lon.toFixed(3)+'°','meta');
 row('Use my location','Optional; your coordinates stay on this iPhone',()=>hardware('location'));
 let coords=make('div',undefined,'coords');content.append(coords);let la=coord('Latitude',lat,-90,90,coords),lo=coord('Longitude',lon,-180,180,coords);
 row('Apply coordinates','Use manual location without GPS',()=>{
   if(!la.value.trim()||!lo.value.trim()||!la.checkValidity()||!lo.checkValidity()||!Number.isFinite(+la.value)||!Number.isFinite(+lo.value)){la.reportValidity();lo.reportValidity();return}
   lat=+la.value;lon=+lo.value;place='Manual location';last='';if(att){bridge('pointOff');att=null}refresh();showDisplay()
 });
 heading('Pointing and camera');row(att?'Stop pointing':'Point with iPhone','Requires a true-north fix; drag works without sensors',()=>hardware(att?'pointOff':'pointOn'));
 row(camera?'Turn camera off':'Use rear camera','Optional backdrop. Enable pointing to align it with the sky.',()=>hardware(camera?'cameraOff':'cameraOn'));
 heading('Sky chart');
 toggle('Constellation lines',lines,v=>{lines=v;drawSoon()});
 toggle('Constellation illustrations',art,v=>{art=v;drawSoon()});
 toggle('Milky Way band',band,v=>{band=v;drawSoon()});
 toggle('Horizon',showHorizon,v=>{showHorizon=v;drawSoon()});
 toggle('Altitude grid',grid,v=>{grid=v;drawSoon()});
 toggle('Deep-sky objects',showDeep,v=>{showDeep=v;drawSoon()});
 toggle('Object labels' ,labels,v=>{labels=v;drawSoon()});
 toggle('Red night mode',night,v=>{night=v;document.body.classList.toggle('night',night);drawSoon()});
 const l=make('label','Faintest star: '+limit.toFixed(1)+' mag'),slider=make('input');slider.type='range';slider.min='1';slider.max='8';slider.step='.1';slider.value=limit;slider.setAttribute('aria-label','Faintest star magnitude');
 slider.oninput=()=>{limit=+slider.value;l.firstChild.textContent='Faintest star: '+limit.toFixed(1)+' mag';drawSoon()};l.append(slider);content.append(l);
 const model=make('div');content.append(model);
 SkyLayers.brightness(lat,lon).then(s=>{
   if(!model.isConnected)return;
   if(!s){model.append(make('p','Sky brightness unavailable for this location or OS.','meta'));return}
   row('Match my sky','Modelled Bortle '+s.bortle+' · '+s.sqm.toFixed(2)+' mag/arcsec²',()=>{limit=Math.round(clamp(s.mag,1,8)*10)/10;drawSoon();showDisplay()},model)
 });
 heading('Offline catalogue');para(stars.length.toLocaleString()+' stars · '+deep.length+' deep-sky objects · '+figures.length+' constellation figures. Position calculations: Astronomy Engine by Don Cross (MIT).','meta');
 para('Illustrations: Johan Meuris / Stellarium (Free Art License 1.3). Anchor data: Stellarium team (CC BY-SA 4.0). Light-pollution model: EOG/Payne Institute, Colorado School of Mines, and Kyba et al. (CC BY 4.0).','meta');
}
function coord(title,n,low,high,parent){const l=make('label',title),i=make('input');i.type='number';i.required=true;i.step='any';i.min=low;i.max=high;i.value=n;l.append(i);parent.append(l);return i}
$('search').onclick=showSearch;$('display').onclick=showDisplay;$('tonight').onclick=showTonight;
$('target').onclick=()=>{target=null;$('target').hidden=true;drawSoon()};
window.skyNative=msg=>{
 switch(msg.type){
 case 'location':lat=msg.lat;lon=msg.lon;place='Device location';last='';refresh();break;
 case 'attitude':if(!att)last='';att=msg;setStatus();drawSoon();return;
 case 'motionOff':if(att)[az,alt]=azAlt(att.front);att=null;last=msg.text||'';break;
 case 'cameraOn':camera=true;camFov=clamp(msg.fov,10,120);last='';break;
 case 'cameraOff':camera=false;last=msg.text||'';break;
 case 'notice':last=msg.text;break;
 }setStatus();drawSoon();if(active==='display')showDisplay()
};
let pointers=new Map(),dragged=false,start=null;
cv.addEventListener('pointerdown',e=>{pointers.set(e.pointerId,[e.clientX,e.clientY]);cv.setPointerCapture(e.pointerId);
 if(pointers.size===1){start=[e.clientX,e.clientY];dragged=false}else dragged=true});
cv.addEventListener('pointermove',e=>{
 const old=pointers.get(e.pointerId);if(!old)return;
 const now=[e.clientX,e.clientY];pointers.set(e.pointerId,now);
 if(pointers.size===2&&!camera){const other=[...pointers.entries()].find(([i])=>i!==e.pointerId)[1],len=p=>Math.hypot(p[0]-other[0],p[1]-other[1]);
   if(len(now)>3)fov=clamp(fov*len(old)/len(now),1,90)
 }else if(pointers.size===1&&!att){
   const gain=(camera?camFov:fov)/h;az=wrap(az-(now[0]-old[0])*gain/Math.max(.25,Math.cos(alt*t)));alt=clamp(alt+(now[1]-old[1])*gain,-89.9,89.9)
 }
 if(start&&Math.hypot(now[0]-start[0],now[1]-start[1])>5)dragged=true;drawSoon()
});
cv.addEventListener('pointerup',e=>{pointers.delete(e.pointerId);if(!dragged&&!pointers.size){
 let nearest=null,d=25;for(let [p,o] of hits){let n=Math.hypot(p[0]-e.clientX,p[1]-e.clientY);if(n<d){d=n;nearest=o}}if(nearest)detail(nearest,'search')
}});
cv.addEventListener('pointercancel',e=>{pointers.delete(e.pointerId);dragged=true});
window.addEventListener('resize',drawSoon);document.addEventListener('visibilitychange',()=>{if(!document.hidden)refresh()});
refresh();bridge('ready');setInterval(()=>{if(!document.hidden){refresh();if(active==='tonight')showTonight()}},30000);
})();
