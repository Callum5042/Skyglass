'use strict';
// Image pins are J2000 directions. Interpolate a plane through the three catalogued anchor
// vectors, subdivide once, then project every triangle in the SAME horizon frame as its stars.
window.SkyLayers = (() => {
 const rad=Math.PI/180, unit=(a,d)=>[Math.cos(a*rad)*Math.cos(d*rad),Math.sin(a*rad)*Math.cos(d*rad),Math.sin(d*rad)];
 const xy=(v,m)=>[0,1,2].map(k=>v[0]*m[0][k]+v[1]*m[1][k]+v[2]*m[2][k]);
 function affine([a,b,c],[p,q,r]){
   let x=b[0]-a[0],y=b[1]-a[1],u=c[0]-a[0],v=c[1]-a[1],det=x*v-y*u;
   if(Math.abs(det)<1e-10)return null;
   let s=(v*(q[0]-p[0])-y*(r[0]-p[0]))/det,t=(v*(q[1]-p[1])-y*(r[1]-p[1]))/det;
   let h=(x*(r[0]-p[0])-u*(q[0]-p[0]))/det,k=(x*(r[1]-p[1])-u*(q[1]-p[1]))/det;
   return [s,t,h,k,p[0]-s*a[0]-h*a[1],p[1]-t*a[0]-k*a[1]]
 }
 const arts=window.SKY_DATA.art.map(([abbr,file,ww,hh,...pin])=>{
   let pts=pin.map(v=>v.split(',').map(Number)),world=pts.map(p=>unit(p[3],p[4])),uv=pts.map(p=>p.slice(0,2));
   let f=affine(uv,[[0,0],[1,0],[0,1]]);
   const side=4,mesh=[],tri=[];
   for(let y=0;y<=side;y++)for(let x=0;x<=side;x++){
     let u=x*ww/side,v=y*hh/side,i=f[0]*u+f[2]*v+f[4],j=f[1]*u+f[3]*v+f[5];
     mesh.push({uv:[u,v],eq:world[0].map((z,k)=>z*(1-i-j)+world[1][k]*i+world[2][k]*j)})
   }
   for(let y=0;y<side;y++)for(let x=0;x<side;x++){let a=y*(side+1)+x;tri.push([a,a+1,a+side+1],[a+1,a+side+2,a+side+1])}
   return {abbr,file,mesh,tri}
 });
 const galRot=Astronomy.Rotation_GAL_EQJ().rot;
 const gal=Array.from({length:91},(_,i)=>xy(unit(i*4,0),galRot));
 let galH=[];
 function update(mat){galH=gal.map(v=>xy(v,mat));for(let a of arts){for(let p of a.mesh)p.h=xy(p.eq,mat)}}
 function paint(ctx,proj,inside,width,height,options,redraw){
   ctx.save();
   if(options.band){
     ctx.lineCap='round';
     for(let [thick,alpha] of [[.15,.035],[.09,.045],[.035,.035]]){
       ctx.strokeStyle=options.night?'#db7060':'#b8d3ff';ctx.globalAlpha=alpha;
       ctx.lineWidth=Math.min(height*.8,Math.max(2,options.scale*thick));
       ctx.beginPath();let prev=null;for(const v of galH){const p=v[2]>0?proj(v):null;
         if(prev&&p&&(inside(p,120)||inside(prev,120))){ctx.moveTo(...prev);ctx.lineTo(...p)}prev=p}ctx.stroke()
     }
   }
   if(options.art&&!options.night){
     ctx.globalAlpha=.26;ctx.globalCompositeOperation='screen';
     for(let a of arts){
       let projected=a.mesh.map(p=>p.h[2]>=-.02?proj(p.h):null);
       if(!projected.some(q=>inside(q,50)))continue;
       if(!a.img){a.img=new Image();a.img.onload=redraw;a.img.src='constellation_art/'+encodeURIComponent(a.file)}
       if(!a.img.complete||!a.img.naturalWidth)continue;
       for(const idx of a.tri){let dest=idx.map(i=>projected[i]);if(dest.some(v=>!v)||!dest.some(v=>inside(v,60)))continue;
         let m=affine(idx.map(i=>a.mesh[i].uv),dest);if(!m)continue;
         ctx.save();ctx.beginPath();ctx.moveTo(...dest[0]);ctx.lineTo(...dest[1]);ctx.lineTo(...dest[2]);ctx.closePath();ctx.clip();ctx.transform(...m);ctx.drawImage(a.img,0,0);ctx.restore()
       }
     }
   }
   ctx.restore()
 }
 const sqmTable=[[22,8],[21.76,7.6],[21.6,7.1],[21.3,6.6],[20.3,6.1],[19.25,5.6],[18.5,5.1],[18,4.6]],curve=s=>7.93-5*Math.log10(10**(4.316-s/5)+1);
 function limiting(s){if(s>=22)return 8;if(s<18)return 4.6+curve(s)-curve(18);
 for(let i=1;i<sqmTable.length;i++){let [x,y]=sqmTable[i],[p,q]=sqmTable[i-1];if(s>=x)return y+(s-x)*(q-y)/(p-x)}}
 // Read only two byte columns of each decoded row, not a permanent 20 MB sky map.
 let cachedKey='',cached=null;
 async function brightness(lat,lon){
   const key=lat+','+lon;if(key===cachedKey&&cached)return cached;
   cachedKey=key;cached=sample(lat,lon).catch(()=>null);return cached
 }
 async function sample(lat,lon){
   const [rows,cols,lat0,lon0,step,q0,qs]=window.SKY_MAP.grid;
   let y=(lat0-lat)/step;if(y<-.5||y>rows-.5||typeof DecompressionStream==='undefined')return null;
   let top=Math.max(0,Math.min(rows-2,Math.floor(y))),fy=Math.max(0,Math.min(1,y-top));
   let x=((lon-lon0)/step%cols+cols)%cols,a=Math.floor(x),bb=(a+1)%cols,fx=x-a;
   let bin=atob(window.SKY_MAP.data),data=Uint8Array.from(bin,c=>c.charCodeAt(0));
   let rd=new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate')).getReader();
   let sum=[0,0],n=[a,bb],above=[0,0],below=[0,0],offset=0,done=false;
   try{while(!done&&offset<cols*(top+2)){let res=await rd.read();if(res.done)break;let chunk=res.value,end=offset+chunk.length;
     for(let i=0;i<2;i++)while(n[i]<end){let row=Math.floor(n[i]/cols);sum[i]=(sum[i]+chunk[n[i]-offset])&255;
       if(row===top)above[i]=sum[i];if(row===top+1)below[i]=sum[i];n[i]+=cols}
     offset=end}
   }finally{await rd.cancel()}
   const blend=v=>v[0]*(1-fx)+v[1]*fx,sqm=q0+qs*(blend(above)*(1-fy)+blend(below)*fy),mag=limiting(sqm);
   const ix=[7.6,7.1,6.6,6.1,5.6,5.1,4.6,4.1].findIndex(m=>mag>=m);return {sqm,mag,bortle:ix<0?9:ix+1}
 }
 return {update,paint,brightness}
})();
