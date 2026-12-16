// CodinGame PIXI module. Logical size 1920 × 1080.
import { sampleFrame, footprint, eventDamage, DEG, EV } from './cowData.js'
import { drawChart } from './cowChart.js'
import { drawHull, drawProfile } from './cowFleetArt.js'

export const teams = ['#47e2a4','#fd4d2a']
const white='#f1f8fa', muted='#91acbc', dark='#071924', gold='#ffda88'
const left=420, width=1080, rowTop=114, rowHeight=(width-rowTop)/3
const clamp=(x,a=0,b=1)=>Math.min(b,Math.max(a,x))
const format=n=>Math.round(n).toLocaleString('en-US')
const pad=n=>String(n).padStart(2,'0')
const hitAreas=[]
export function hitTest(x,y) {
  if(x<left||x>=left+width) return y>=rowTop && y<width ? Math.floor((y-rowTop)/rowHeight)+(x<left?0:3) : -1
  let r=Infinity, pick=-1
  for (const p of hitAreas) {
    const dx=x-p.x,dy=y-p.y,d=Math.hypot(dx,dy)
    if(d>=r)continue
    // At high zoom, the drawn bow and stern can be well beyond the
    // overview's click radius. Follow the rendered ellipse and heading.
    if(d>=35) {
      if(p.w<=70)continue
      const c=Math.cos(p.a),s=Math.sin(p.a)
      if(Math.hypot((dx*c+dy*s)/(p.w/2+2),(dy*c-dx*s)/(p.b/2+2))>1)continue
    }
    r=d;pick=p.id
  }
  return pick
}

function text(c,str,x,y,size,color=white,align='left',bold=600,max=999,mono=false) {
  c.fillStyle=color
  c.font=bold+' '+size+'px '+(mono?'"Consolas","Courier New",monospace':'"Segoe UI",Arial,sans-serif')
  c.textAlign=align;c.textBaseline='middle'
  c.fillText(str,x,y,max)
}
function line(c,x,y,x2,y2,col,w=1) {
  c.beginPath();c.moveTo(x,y);c.lineTo(x2,y2);c.strokeStyle=col;c.lineWidth=w;c.stroke()
}
function box(c,x,y,w,h,col,r=0) {
  c.fillStyle=col
  if(!r){c.fillRect(x,y,w,h);return}
  c.beginPath()
  if(c.roundRect)c.roundRect(x,y,w,h,r)
  else c.rect(x,y,w,h)
  c.fill()
}
function circle(c,x,y,r,fill,border,w=1,a=0,b=Math.PI*2) {
  c.beginPath();c.arc(x,y,r,a,b)
  if(fill){c.fillStyle=fill;c.fill()}
  if(border){c.strokeStyle=border;c.lineWidth=w;c.stroke()}
}
function diamond(c,x,y,r,col,fill) {
  c.save();c.translate(x,y);c.rotate(Math.PI/4)
  box(c,-r,-r,r*2,r*2,fill,3)
  c.strokeStyle=col;c.lineWidth=1.8;c.strokeRect(-r,-r,2*r,2*r);c.restore()
}
function meter(c,x,y,w,h,p,col) {
  box(c,x,y,w,h,'#324655')
  box(c,x,y,w*clamp(p),h,col)
  for(let i=1;i<10;i++)box(c,x+w*i/10,y,2,h,'#0a1a2777')
}

// Replay speeds are scaled map metres per second. V2 rounds full speed
// to 264 / 288 metres per three-second turn (33 / 36 displayed knots).
export function formatSpeed(g,speed) {
  const kt=speed/(g.variant==='V2'?8/3:2.6854)
  return (Math.abs(kt)<.05?0:kt).toFixed(1)+' kt'
}
const bell=['FULL','STOP','1/4','1/2','3/4','FULL']
function telegraph(c,x,y,gear,active=true) {
  const color=active?(gear<0?'#ff937b':gear===0?gold:'#88dfcc'):'#819cab'
  if(active)box(c,x,y-15,84,30,color+'1b',4)
  if(gear){
    const sign=Math.sign(gear)
    c.beginPath()
    c.moveTo(x+13,y-6*sign);c.lineTo(x+6,y+4*sign);c.lineTo(x+20,y+4*sign)
    c.fillStyle=color;c.fill()
  }
  text(c,bell[gear+1],x+(gear?51:42),y,20,color,'center',700,61,true)
}
// The helm shows the requested detent, not the ship's angular velocity.
function helm(c,x,y,order,large=false) {
  const span=large?62:33
  const color=order<0?'#ff937b':order>0?'#76e6bf':white
  for(const dir of [-1,1])for(const n of [1,2]){
    const a=x+dir*(10+(n-1)*span),b=a+dir*(span-4)
    const on=order*dir>=n
    c.beginPath()
    c.moveTo(a,y-8);c.lineTo(b-dir*6,y-8);c.lineTo(b,y)
    c.lineTo(b-dir*6,y+8);c.lineTo(a,y+8);c.lineTo(a+dir*6,y);c.closePath()
    c.fillStyle=on?color:'#314c5d';c.fill()
    if(large)text(c,n===2?'FULL':'1/2',(a+b)/2,y-23,18,order===dir*n?color:muted,'center',650)
  }
  line(c,x,y-12,x,y+12,order===0?white:muted,order===0?4:2)
  if(large)text(c,'0',x,y-23,18,order===0?white:muted,'center',650)
}

const renderCache = new WeakMap()
function surfaces(c,g) {
  if(renderCache.has(g))return renderCache.get(g)
  function surface(w,h,draw){
    const el=c.canvas.ownerDocument?.createElement('canvas') || new OffscreenCanvas(w,h)
    el.width=w;el.height=h
    const ctx=el.getContext('2d')
    ctx.save();draw(ctx);ctx.restore();return el
  }
  const chart=surface(2000,2000,ctx=>{ctx.scale(2,2);drawChart(ctx,g)})
  const hull=g.ships.map(s=>surface(360,140,ctx=>{
    ctx.translate(180,70);ctx.scale(3,3);drawHull(ctx,s.type,teams[s.owner])
  }))
  const profile=g.types.map((_,type)=>surface(1200,360,ctx=>{
    ctx.scale(2,2)
    drawProfile(ctx,type)
  }))
  const cache={chart,hull,profile}
  renderCache.set(g,cache);return cache
}

// Tint the detailed roster artwork once per class and colour. Cut the hull
// horizontally in screen space so both sides read from left to right.
const paints=new WeakMap()
function paintSet(src){
  if(paints.has(src))return paints.get(src)
  const {width:w,height:h}=src
  const pixels=src.getContext('2d').getImageData(0,0,w,h)
  const shades={}
  let left=w,right=0
  for(let i=0;i<pixels.data.length;i+=4){
    if(pixels.data[i+3]<96)continue
    const x=i/4%w
    left=Math.min(left,x);right=Math.max(right,x+1)
  }
  for(const [name,r,g,b] of [['mint',49,226,187],['red',255,83,54],['repair',190,199,208],['lost',86,94,104]]){
    const a=document.createElement('canvas')
    a.width=w;a.height=h
    const c=a.getContext('2d'),img=c.createImageData(w,h)
    for(let i=0;i<pixels.data.length;i+=4){
      const level=.48+.56*pixels.data[i+1]/220
      img.data[i]=r*level;img.data[i+1]=g*level;img.data[i+2]=b*level;img.data[i+3]=pixels.data[i+3]
    }
    c.putImageData(img,0,0)
    shades[name]=a
  }
  const set={left:left/w,right:right/w,shades}
  paints.set(src,set)
  return set
}

// Six shared columns: deck fires in 1/3/4/6, waterline flooding in 2/5.
export const conditionSlots=[0,4,1,2,5,3]
// The SDK also imports this module in headless, decode-only environments.
let statusPaths
function statusIcon(c,x,waterSlot){
  const [fireFrame,floodFrame,flame,waves]=statusPaths??=[
    new Path2D('M0 -17 L17 13 H-17 Z'),
    new Path2D('M0 17 L17 -13 H-17 Z'),
    new Path2D('M-6 8 L-8 4 L-5 -2 L-4 2 L0 -9 L3 0 L5 -3 L8 4 L6 8 L2 9 L0 3 L-2 9 Z'),
    new Path2D('M-10 -5 L-5 -8 L0 -5 L5 -8 L10 -5 M-6 1 L-3 -1 L0 1 L3 -1 L6 1')
  ]
  c.save()
  c.translate(Math.round(x),waterSlot?175:143)
  c.lineJoin='bevel';c.lineCap='butt'
  const frame=waterSlot?floodFrame:fireFrame
  const ink=waterSlot?'#449dff':'#ffcf30'
  c.fillStyle=c.strokeStyle='#06131f'
  c.lineWidth=6;c.stroke(frame);c.fill(frame)
  c.fillStyle=c.strokeStyle=ink
  c.lineWidth=2.6;c.stroke(frame)
  if(waterSlot){
    c.lineWidth=3;c.stroke(waves)
  }else c.fill(flame)
  c.restore()
}

function profileHealth(c,s,src,tint,enemy){
  const w=[382,364,324][s.type],set=paintSet(src)
  const x0=210+w*((s.owner?1-set.right:set.left)-.5)
  const breadth=w*(set.right-set.left)
  const info=s.condition
  const alive=!(s.sunk||s.hidden)
  const recover=alive&&info&&!enemy?info[0]/100:0
  const ticks=info?info.slice(1):Array(6).fill(0)
  if(!info){
    for(let i=0;i<s.fires;i++)ticks[i]=1
    for(let i=0;i<s.floods;i++)ticks[4+i]=1
  }
  const current=alive?clamp(s.hp/s.cls.hp,0,1):0
  const repaired=clamp(current+recover/s.cls.hp,current,1)
  const right=x0+breadth
  function segment(texture,a,b){
    if(b<=a)return
    const from=a===0?0:Math.round(x0+a*breadth)
    const to=b===1?420:Math.round(x0+b*breadth)
    c.save()
    c.beginPath();c.rect(from,64,to-from,135);c.clip()
    c.translate(210,178)
    if(s.owner)c.scale(-1,1)
    c.imageSmoothingQuality='high'
    c.drawImage(texture,-w/2,-w*158/600,w,w*.3)
    c.restore()
  }
  segment(tint===teams[0]?set.shades.mint:set.shades.red,0,current)
  segment(set.shades.repair,current,repaired)
  segment(set.shades.lost,repaired,1)
  if(alive&&!s.ghost)conditionSlots.forEach((node,i)=>{
    if(ticks[node]>0){
      const fraction=(i+.5)/conditionSlots.length
      statusIcon(c,s.owner?right-breadth*fraction:x0+breadth*fraction,node>=4)
    }
  })
}

// Three sparse silhouettes stay distinct at the roster's smallest scale.
function consumable(c,kind,x,y,size,active,waiting,empty) {
  c.save()
  c.translate(x,y);c.scale(size/32,size/32)
  const col=active?'#092421':empty?'#627584':waiting?'#adbfcd':'#dcf5fa'
  box(c,-16,-16,32,32,active?'#6af3bc':empty?'#112430':waiting?'#263644':'#204454',6)
  c.fillStyle=c.strokeStyle=col
  c.lineWidth=3;c.lineCap='round';c.lineJoin='round'
  if(kind===0){
    // Extinguisher
    box(c,-4,-5,11,17,col,3)
    line(c,1,-5,1,-10,col,3)
    line(c,0,-9,7,-11,col,2.5)
    line(c,2,-8,7,-7,col,2)
    c.beginPath();c.moveTo(0,-9);c.quadraticCurveTo(-9,-9,-9,-1);c.lineTo(-9,4);c.stroke()
    line(c,-10,5,-9,1,col,4)
    line(c,-2,2,5,2,active?'#6af3bc':'#193342',2)
  } else if(kind===1){
    box(c,-4,-11,8,22,col,1);box(c,-11,-4,22,8,col,1)
  } else {
    c.beginPath();c.arc(0,0,10,Math.PI,2*Math.PI);c.stroke()
    box(c,-12,-1,7,12,col,2);box(c,5,-1,7,12,col,2)
  }
  c.restore()
}
function supplies(c,s,expanded=false){
  const active=[s.dcp,s.heal,s.hydro]
  const n=s.consumables.length
  s.consumables.forEach((m,i)=>{
    const on=active[m.kind], empty=m.charges===0, wait=m.cooldown>0
    const x=expanded?669+i*145:369-(n-1-i)*47
    const y=expanded?1006:46
    consumable(c,m.kind,x,y,expanded?34:38,on,wait,empty)
    if(expanded){
      const count=m.charges<0?'∞':'×'+m.charges
      text(c,count,x+24,y,20,on?'#6af3bc':white,'left',650,42,true)
      if(wait&&!empty&&!on){
        circle(c,x+76,y,8,null,muted,1.8)
        line(c,x+76,y,x+76,y-5,muted,1.7)
        line(c,x+76,y,x+80,y+2,muted,1.7)
        text(c,m.cooldown,x+89,y,19,muted,'left',600,40,true)
      }
    }else if(wait&&!empty&&!on){
      const def=s.cls.consumables[i]
      const total=Math.max(1,Math.ceil((def.work+def.reload)/3))
      box(c,x-15,y+13,30,3,'#0f2737')
      box(c,x-15,y+13,30*clamp(1-m.cooldown/total),3,'#99d9ef')
    }
  })
}

// Read the two counters independently, in the replay's group order.
function torpedoStatus(c,s,x,y) {
  if (!s.launchers.length) return
  c.save()
  c.translate(x,y)
  c.save()
  c.rotate(-Math.PI/4)
  c.fillStyle='#cee1eb'
  c.fill(new Path2D('M-16 -6 L-10 -3 H8 Q15 -3 17 0 Q15 3 8 3 H-10 L-16 6Z'))
  line(c,7,-3,7,3,'#142c3a',2)
  line(c,-10,-8,4,-8,muted,1.8)
  line(c,-8,8,0,8,muted,1.8)
  c.restore()
  for(const [i,group] of s.launchers.entries()){
    const cx=43+i*49,ready=group.reload===0
    const color=ready?'#7aebc4':'#adcfe1'
    box(c,cx-22,-19,44,38,ready?'#123d39':'#172f40',5)
    if(ready){
      line(c,cx-9,0,cx-3,6,color,3.6)
      line(c,cx-3,6,cx+10,-8,color,3.6)
    }else{
      text(c,group.reload,cx,-2,23,white,'center',650,40,true)
      box(c,cx-18,12,36,3,'#405c6b')
      box(c,cx-18,12,36*clamp(1-group.reload/s.cls.torpedoReloadTurns),3,color)
    }
  }
  c.restore()
}

function fleet(c,side,frame,options,images,g) {
  const tint=options.palette[side], x=side?1500:0
  const ships=frame.ships.filter(s=>s.owner===side)
  const grad=c.createLinearGradient(0,0,0,190)
  grad.addColorStop(0,tint+'24');grad.addColorStop(1,'#08203100')
  c.save();c.translate(x,0)
  box(c,0,0,420,1080,'#081824')
  box(c,0,0,420,192,grad)
  box(c,0,0,420,5,tint)
  if(options.platform){
    text(c,options.players?.[side]?.name||'Player '+(side+1),32,47,28,white,'left',650,212)
    text(c,frame.scores[side],388,47,47,tint,'right',750,134,true)
  }else text(c,frame.scores[side],210,47,62,tint,'center',750,320,true)
  meter(c,32,87,356,7,frame.scores[side]/g.winScore,tint)
  for(let k=0;k<ships.length;k++){
    const s=ships[k], y=rowTop+k*rowHeight, selected=options.selected===s.id,hover=options.hover===s.id
    c.save();c.translate(0,y)
    if(selected||hover) {
      box(c,0,0,420,rowHeight-1,tint+(selected?'19':'0d'))
      box(c,side?415:0,0,5,rowHeight-1,tint)
    }
    line(c,26,0,394,0,'#223848',2)
    const hidden=s.ghost||s.hidden
    if(s.sunk || hidden)c.globalAlpha=0.59
    const enemy=options.vision>=0 && options.vision!==side
    text(c,s.cls.species,32,46,31,white,'left',650,209)
    if(!enemy&&!s.sunk&&!hidden){
      torpedoStatus(c,s,221,46)
      supplies(c,s)
    }
    profileHealth(c,s,images.profile[s.type],tint,options.vision>=0&&options.vision!==side)
    const hp=s.hidden?'—':format(s.hp)
    const hpCol=s.sunk?'#546779':tint
    const percentage=s.hp<=0?0:Math.max(1,Math.floor(100*s.hp/s.cls.hp))
    text(c,hp,32,220,29,s.sunk?muted:white,'left',720,103,true)
    text(c,'/ '+format(s.cls.hp),140,220,22,muted,'left',500,113,true)
    text(c,s.hidden?'—':percentage+'%',388,220,27,hpCol,'right',720,90,true)
    c.globalAlpha=1
    let note=s.sunk?'SUNK':s.hidden?'UNSPOTTED':s.ghost?'LAST SEEN':null
    if(note)text(c,note,32,281,20,s.sunk?'#e99986':muted,'left',700)
    else {
      const reload=s.turrets.map(t=>t.reload)
      const ready=reload.length?Math.min(...reload):0
      text(c,formatSpeed(g,s.speed),32,281,23,white,'left',650,106,true)
      if(!enemy){
        telegraph(c,145,281,s.gear)
        helm(c,316,281,s.rudderGear)
      }
      const special=!enemy&&s.blocked?'CONTACT':''
      const label=special||(enemy?'SPOTTED':ready?'RELOAD '+ready:'READY')
      text(c,label,32,82,18,special?gold:enemy||ready?muted:'#88dfcc','left',650,132)
    }
    c.restore()
  }
  c.restore()
}

function zones(c,g,f,k,teams) {
  for(const z of g.zones){
    const state=f.zones[z.id],col=teams[state.owner]||'#ddf4f7'
    const x=z.x*k,y=z.y*k,r=z.r*k
    circle(c,x,y,r,col+(state.owner===-1?'09':'26'))
    c.setLineDash([10,7]);circle(c,x,y,r,null,col+'cf',2.5);c.setLineDash([])
    for(let i=0;i<2;i++){
      const p=state.progress[i]/g.captureTarget
      if(p>0)circle(c,x,y,r-4-i*4,null,teams[i],6,-Math.PI/2,(p*2-.5)*Math.PI)
    }
    diamond(c,x,y,17,col+'dd',state.owner<0?'#12394cdd':'#092636ee')
    text(c,z.letter,x,y,25,col,'center',750)
  }
}

function wake(c,decoder,f,s,k,vision) {
  if(s.hidden||s.ghost||s.sunk)return
  const trail=[[s.x*k,s.y*k]]
  for(let i=f.index-1;i>=0 && trail.length<=18;i--){
    const p=decoder.frames[i].ships[s.id]
    if(vision>=0&&p.owner!==vision&&!p.visible)break
    trail.push([p.x*k,p.y*k])
  }
  for(let i=1;i<trail.length;i++){
    const [x,y]=trail[i-1],[u,v]=trail[i]
    const dx=u-x,dy=v-y,d=Math.hypot(dx,dy)
    if(d===0)continue
    c.globalAlpha=(1-i/19)*.5
    line(c,x,y,u,v,'#bdfbff',5)
    for(const j of [-1,1]){
      const a=j*(5+i*.55)/d
      line(c,x+dy*a,y-dx*a,u+dy*a,v-dx*a,'#acf6ff',1.8)
    }
  }
  c.globalAlpha=1
}

function spark(c,x,y,r,col) {
  const glow=c.createRadialGradient(x,y,0,x,y,r)
  glow.addColorStop(0,'#fffbe6');glow.addColorStop(.18,col);glow.addColorStop(1,col+'00')
  circle(c,x,y,r,glow)
}

function particles(c,f,k,g,teams) {
  for(const t of f.torpedoes){
    const x=t.x*k,y=t.y*k
    c.save();c.translate(x,y);c.rotate(t.angle*DEG)
    line(c,-23,0,0,0,'#e6ffff9e',1.6)
    c.beginPath();c.moveTo(5,0);c.lineTo(-4,-3);c.lineTo(-4,3);c.closePath()
    c.fillStyle=teams[t.owner];c.fill();c.strokeStyle='#fff';c.lineWidth=.8;c.stroke();c.restore()
  }
  for(const a of f.salvos) {
    for(let n=0;n<a.barrels;n++){
      const dest=g.variant==='V2'?a.to:footprint(g,a,n)
      const x=(a.x+a.s*(dest.x-a.to.x))*k,y=(a.y+a.s*(dest.y-a.to.y))*k
      const dx=x-a.from.x*k,dy=y-a.from.y*k
      const len=Math.hypot(dx,dy)||.01,q=Math.min(1,54/len)
      const trail=c.createLinearGradient(x-dx*q,y-dy*q,x,y)
      trail.addColorStop(0,teams[a.owner]+'00');trail.addColorStop(1,'#fff3c8')
      line(c,x-dx*q,y-dy*q,x,y,trail,a.barrels===1?2.6:1.65)
      spark(c,x,y,a.barrels===1?7:5.5,'#ffb855')
    }
  }
  for(const e of f.effects){
    if(e.age>3.2)continue
    c.save();c.globalAlpha=1-e.age/3.2
    if(e.type===EV.HIT||e.type===EV.TORP_END||e.type===EV.SINK||e.type===EV.RAM){
      let pos,burst=false
      if(e.type===EV.HIT){
        for(let n=0;n<e.codes.length;n++){
          const code=e.codes[n], dest=code>=0?f.ships[code>>3]:
            code===-2?e.island:g.variant==='V2'?e.salvo.to:footprint(g,e.salvo,n)
          if(!dest||dest.ghost||dest.hidden)continue
          const x=dest.x*k,y=dest.y*k,r=4+e.age*5
          circle(c,x,y,r,null,code===-1?'#bceafa':'#ffcb7f',1.5)
          if(code!==-1)spark(c,x,y,r*1.3,'#fa8124')
        }
      } else if(e.type===EV.TORP_END){
        const t=e.torpedo,d=(e.T-t.launchT)*(g.torpedo?.speed||0)
        pos={x:t.x0+Math.cos(t.angle*DEG)*d,y:t.y0+Math.sin(t.angle*DEG)*d}
        burst=e.damage>0
      } else {pos=f.ships[e.ship??e.a];burst=true}
      if(pos){
        const x=pos.x*k,y=pos.y*k,r=(6+e.age*7)*(e.type===EV.SINK?1.8:1)
        circle(c,x,y,r,null,burst?'#ffcb7f':'#bceafa',2)
        if(burst)spark(c,x,y,r*1.4,'#fa8124')
      }
    }
    c.restore()
  }
}


// Overview markers share a tip-to-stern length of 30/880 of the chart.
// At close zoom the actual hull ellipse replaces the class marker.
function marker(c,s,col,w,symbol){
  const ink='#050f19'
  c.beginPath()
  if(symbol){
    const dd=s.type===2,L=w/2-2,B=w*(dd?8:9)/30-2
    c.moveTo(L,0)
    if(!dd)c.lineTo(L-B,B)
    c.lineTo(-L,B);c.lineTo(-L,-B)
    if(!dd)c.lineTo(L-B,-B)
    c.closePath()
  }else c.ellipse(0,0,w/2,w*s.cls.beam/(2*s.cls.length),0,0,Math.PI*2)
  c.lineJoin='round';c.lineWidth=symbol?4:2;c.strokeStyle=ink;c.stroke()
  if(s.ghost){c.lineWidth=2;c.strokeStyle=col;c.stroke()}
  else{c.fillStyle=col;c.fill()}
  if(symbol&&s.type!==2){
    c.clip()
    for(const offset of (s.type===0?[-.19,.09]:[-.05])){
      line(c,w*(offset+.16),-w*.31,w*(offset-.16),w*.31,s.ghost?col:ink,w*.11)
    }
  }
}

function boats(c,f,options,images,k){
  const selected=options.selected
  for(const s of f.ships){
    if(s.hidden)continue
    const x=s.x*k,y=s.y*k,col=options.palette[s.owner],primary=s.id===selected
    if(s.sunk){
      c.save();c.globalAlpha=.55
      line(c,x-6,y-6,x+6,y+6,col,3);line(c,x+6,y-6,x-6,y+6,col,3);c.restore()
      continue
    }
    c.save()
    if(s.ghost)c.globalAlpha=.45
    const physical=(s.cls.length||300)*k
    const w=options.shipStyle==='scale'?physical:options.shipStyle==='large'?Math.max(physical,72):
      Math.max(options.platform?width*30/880:[58,48,37][s.type],physical)
    if(primary||options.hover===s.id){
      circle(c,x,y,w*.66,col+'18',white,2)
      c.setLineDash([7,6])
      circle(c,x,y,w*.8,null,col,2)
      c.setLineDash([])
    }
    c.save();c.translate(x,y);c.rotate(s.heading*DEG)
    c.shadowColor='#02111f';c.shadowBlur=6;c.shadowOffsetY=2
    if(options.platform){
      c.shadowBlur=0;c.shadowOffsetY=0
      marker(c,s,col,w,w>physical&&options.shipStyle!=='large')
    }else c.drawImage(images.hull[s.id],-w*.6,-w*7/30,w*1.2,w*7/15)
    c.restore()
    if(options.platform&&!s.ghost){
      meter(c,x-17,y-w*.5-10,34,4,clamp(s.hp/s.cls.hp),col)
    }
    if(s.fires&&!s.ghost)spark(c,x,y,10+s.fires*2,'#ed6828')
    c.restore()
    hitAreas.push({x:x+left,y,id:s.id,w,b:w*s.cls.beam/s.cls.length,a:s.heading*DEG})
  }
}

function details(c,f,g,id,opts){
  const s=f.ships[id]
  if(!s||s.hidden)return
  const limited=opts.vision>=0&&s.owner!==opts.vision
  const col=opts.palette[s.owner],more=!limited&&!s.ghost&&!s.sunk
  const t=s.turrets.map(m=>(m.ap?'AP ':'HE ')+(m.reload||'✓')).join('  ')
  const summary='RELOAD   '+t
  const y=more?850:995
  const start=more?521:600
  box(c,start,y,1320-start,1060-y,'#041520f5',9)
  box(c,start,y+8,5,1052-y,col)
  if(more){
    for(let gear=4;gear>=-1;gear--)telegraph(c,537,y+25+(4-gear)*32,gear,gear===s.gear)
    line(c,636,y+15,636,1045,'#334a59')
    helm(c,1161,y+85,s.rudderGear,true)
    text(c,formatSpeed(g,s.speed),658,y+76,34,white,'left',700,163,true)
    text(c,pad(Math.round(s.heading+450)%360)+'°',949,y+76,23,muted,'right',600,88,true)
  }
  const startX=more?658:624
  text(c,s.cls.species,startX,y+29,26,col,'left',700,178)
  const hp=format(s.hp)+' HP'
  const label=s.sunk?'SUNK':s.ghost?'LAST SEEN':more?hp:
    hp+'    '+formatSpeed(g,s.speed)+'    '+pad(Math.round(s.heading+450)%360)+'°'
  text(c,label,1295,y+29,22,white,'right',500,435,true)
  if(more){
    text(c,summary,startX,y+120,21,muted,'left',500,636,true)
    supplies(c,s,true)
    torpedoStatus(c,s,1178,1006)
    if(s.message)text(c,s.message,startX,y+190,20,muted,'left',500,636,true)
  }
}

export function drawReplay(c,decoder,state,progress=1,options={}){
  const palette=options.vision===1?[teams[1],teams[0]]:teams
  options={...options,palette}
  const g=decoder.g, f=sampleFrame(decoder,state,progress,options.vision??-1)
  const images=surfaces(c,g),zoom=clamp(options.zoom||1,1,9)
  const k=width/g.side*zoom
  const target=f.ships[options.selected]
  const center=options.center||(target&&!target.hidden?target:{x:g.side/2,y:g.side/2})
  const mx=clamp(center.x*k-width/2,0,width*(zoom-1)),my=clamp(center.y*k-width/2,0,width*(zoom-1))
  hitAreas.length=0
  c.save()
  box(c,0,0,1920,1080,dark)
  c.save()
  c.beginPath();c.rect(left,0,width,width);c.clip()
  c.translate(left-mx,-my)
  c.drawImage(images.chart,0,0,width*zoom,width*zoom)
  zones(c,g,f,k,palette)
  if(options.ranges&&target&&!target.hidden&&!target.ghost&&!target.sunk){
    c.save()
    const x=target.x*k,y=target.y*k
    circle(c,x,y,target.cls.gunRange*k,null,'#ffffffa0',1.8)
    c.setLineDash([10,8])
    if((g.ruleLevel??4)>=3)circle(c,x,y,(target.bloom?target.cls.gunRange:target.cls.concealment)*k,null,'#65e9ffff',2)
    if(target.hydro&&(!(options.vision>=0)||target.owner===options.vision)){
      const hydro=target.cls.consumables.find(m=>m.kind===2)
      circle(c,x,y,(hydro?.shipRange??5000)*k,null,'#86fabd',2)
    }
    c.restore()
  }
  for(const s of f.ships)wake(c,decoder,f,s,k,options.vision??-1)
  if(g.variant==='V2'){
    c.setLineDash([7,6])
    for(const a of f.salvos)circle(c,a.to.x*k,a.to.y*k,a.H*k,teams[a.owner]+'21',teams[a.owner],2)
    c.setLineDash([])
  }
  particles(c,f,k,g,palette)
  boats(c,f,options,images,k)
  // Display the recorder's damage rather than trying to infer it from particles.
  for(const s of f.ships)if(!s.hidden&&!s.ghost){
    let total=0,age=4
    for(const e of f.effects){
      const amt=eventDamage(e,s.id)
      if(e.age<3.5&&amt>0){total+=amt;age=Math.min(age,e.age)}
    }
    if(total>=1){
      c.save()
      c.globalAlpha=clamp(3.5-age)
      c.shadowColor='#160e06';c.shadowBlur=5
      text(c,'−'+format(total),s.x*k,s.y*k-30-age*9,23,gold,'center',800,122,true)
      c.restore()
    }
  }
  for(const a of hitAreas){a.x-=mx;a.y-=my}
  c.restore()
  fleet(c,0,f,options,images,g)
  fleet(c,1,f,options,images,g)
  if(f.end){
    const p=f.end.winner
    box(c,650,960,620,97,'#041520f5',8)
    const winner=p<0?'DRAW':'VICTORY'
    text(c,winner,960,991,33,palette[p]||white,'center',750,580)
    text(c,['SCORE LIMIT','SCORE EXHAUSTED','FLEET DESTROYED','TURN LIMIT','FORFEIT'][f.end.reason]||'FINAL',960,1032,21,muted,'center',600)
  }else details(c,f,g,options.selected,options)
  c.restore()
  return {frame:f,camera:{mx,my,k}}
}
