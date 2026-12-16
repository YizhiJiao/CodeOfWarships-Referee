// Static chart, in a 1000 x 1000 coordinate space. The renderer caches this layer.
// All randomness stays local so seeking or reopening a match never changes the map.
export function drawChart (ctx, g) {
  let seed = 0x37fa6a9 ^ g.side
  function random () {
    seed ^= seed << 13
    seed ^= seed >>> 17
    seed ^= seed << 5
    return (seed >>> 0) / 4294967296
  }
  const tau = 2 * Math.PI
  const meter = 1000 / g.side
  const islands = g.islands.map(({ points, height }) => {
    const p = []
    let x = 0, y = 0
    for (let i = 0; i < points.length; i += 2) {
      const u = points[i] * meter, v = points[i + 1] * meter
      p.push([u, v])
      x += u
      y += v
    }
    return { p, height, x: x / p.length, y: y / p.length }
  })

  function polygon (p) {
    ctx.beginPath()
    ctx.moveTo(p[0][0], p[0][1])
    for (let i = 1; i < p.length; i++) ctx.lineTo(p[i][0], p[i][1])
    ctx.closePath()
  }
  function line (ink, width) {
    ctx.strokeStyle = ink
    ctx.lineWidth = width
    ctx.stroke()
  }
  function sea () {
    const light = ctx.createRadialGradient(450, 418, 72, 480, 471, 715)
    light.addColorStop(0, '#10475b')
    light.addColorStop(0.7, '#0b374b')
    light.addColorStop(1, '#06283b')
    ctx.fillStyle = light
    ctx.fillRect(0, 0, 1000, 1000)

    // Blend a few small fields at different scales. The last two are stretched
    // along the wind, so the surface reads as water even on an island-free map.
    const tile = ctx.canvas.ownerDocument
      ? ctx.canvas.ownerDocument.createElement('canvas')
      : new OffscreenCanvas(128, 128)
    tile.width = tile.height = 128
    const paint = tile.getContext('2d')
    const image = paint.createImageData(128, 128)
    for (let i = 0; i < image.data.length; i += 4) {
      const light = random() > 0.49
      image.data[i] = light ? 89 : 0
      image.data[i + 1] = light ? 194 : 6
      image.data[i + 2] = light ? 198 : 20
      image.data[i + 3] = random() * 130
    }
    paint.putImageData(image, 0, 0)
    ctx.save()
    ctx.translate(500, 500)
    ctx.rotate(-0.21)
    for (const [w, h, alpha] of [[10, 9, 0.19], [28, 40, 0.18], [112, 121, 0.16]]) {
      ctx.globalAlpha = alpha
      ctx.drawImage(tile, w / 12, 4, w, h, -600, -600, 1200, 1200)
    }
    for (const [w, h, alpha] of [[890, 253, 0.18], [389, 100, 0.15]]) {
      ctx.globalAlpha = alpha
      for (let y = -600; y < 600; y += h) {
        for (let x = -600 - random() * w; x < 600; x += w) ctx.drawImage(tile, x, y, w, h)
      }
    }
    ctx.restore()
  }

  function grid () {
    ctx.beginPath()
    for (let i = 1; i < 10; i++) {
      const x = i * 100
      ctx.moveTo(x, 0)
      ctx.lineTo(x, 1000)
      ctx.moveTo(0, x)
      ctx.lineTo(1000, x)
    }
    line('rgba(159,225,236,0.17)', 1)
    ctx.beginPath()
    for (let x = 100; x < 1000; x += 100) {
      for (let y = 100; y < 1000; y += 100) {
        ctx.moveTo(x - 4, y)
        ctx.lineTo(x + 4, y)
        ctx.moveTo(x, y - 4)
        ctx.lineTo(x, y + 4)
      }
    }
    line('rgba(190,242,239,0.37)', 1.4)
    ctx.beginPath()
    for (let i = 0; i < 4; i++) {
      for (let x = 0; x < 1000; x += 10) {
        ctx.moveTo(x, 0)
        ctx.lineTo(x, x % 100 === 0 ? 10 : x % 50 === 0 ? 6 : 3)
      }
      ctx.translate(1000, 0)
      ctx.rotate(Math.PI / 2)
    }
    line('rgba(173,222,224,0.45)', 1.2)
    ctx.fillStyle = 'rgba(192,228,230,0.66)'
    ctx.font = '600 15px Consolas, monospace'
    ctx.textAlign = 'center'
    ctx.textBaseline = 'middle'
    for (let i = 0; i < 10; i++) {
      ctx.fillText(String(i + 1), i * 100 + 50, 19)
      ctx.fillText(String.fromCharCode(65 + i), 16, i * 100 + 50)
    }
  }

  // Only the contours at sea are stylised. The land/sea boundary below is
  // always the exact polygon from the match, including at high zoom.
  function contours ({ p, x, y }) {
    const phase = random() * tau
    for (let j = 0; j < 4; j++) {
      const ring = []
      for (let i = 0; i < p.length; i++) {
        const a = p[i], b = p[(i + 1) % p.length]
        for (let k = 0; k < 4; k++) {
          const u = a[0] + (b[0] - a[0]) * k / 4 - x
          const v = a[1] + (b[1] - a[1]) * k / 4 - y
          const angle = Math.atan2(v, u)
          const wave = 1 + 0.19 * Math.sin(3 * angle + phase) + 0.11 * Math.cos(5 * angle - phase)
          const scale = 1 + (7 + j * (6 + 1.4 * j)) * wave / Math.hypot(u, v)
          ring.push([x + u * scale, y + v * scale])
        }
      }
      ctx.beginPath()
      const n = ring.length
      for (let i = 0; i <= n; i++) {
        const a = ring[i % n], b = ring[(i + 1) % n]
        const x0 = (a[0] + b[0]) / 2, y0 = (a[1] + b[1]) / 2
        if (i === 0) ctx.moveTo(x0, y0)
        else ctx.quadraticCurveTo(a[0], a[1], x0, y0)
      }
      ctx.fillStyle = 'rgba(30,162,167,0.068)'
      ctx.fill()
      line('rgba(103,215,210,' + (0.31 - 0.06 * j) + ')', 1)
    }
  }

  function land ({ p, height, x, y }) {
    // The same triangle fan as the referee: sea-level boundary, peak at vertex mean.
    const rise = Math.min(1, Math.sqrt(height / 1200))
    ctx.save()
    ctx.translate(1 + rise * 3, 1 + rise * 5)
    polygon(p)
    ctx.fillStyle = 'rgba(0,20,31,0.49)'
    ctx.fill()
    ctx.restore()
    polygon(p)
    line('#c6ebd9', 1.7)
    ctx.fillStyle = '#dcce9c'
    ctx.fill()
    // Legacy maps can lack height data. Show their true shoreline without
    // inventing a summit or passing 0/0 as a gradient stop.
    if (!(height > 0)) return
    ctx.save()
    ctx.clip()
    // All bands have absolute heights in metres, so nearby hills share one scale.
    const stops = [[0,228,211,162],[10,188,183,121],[35,119,159,95],[85,65,123,85],
      [145,50,92,72],[210,104,112,84],[360,142,128,107],[660,157,149,133],
      [1050,108,116,120],[1520,148,164,170],[1710,215,228,227],[2450,242,248,246],[3600,255,255,255]]
    const ring = f => p.map(([u,v]) => [u+(x-u)*f, v+(y-v)*f])
    for (let i=0; i<p.length; i++) {
      const a=p[i], b=p[(i+1)%p.length]
      const dx=b[0]-a[0], dy=b[1]-a[1], length=Math.hypot(dx,dy)
      const nx=-dy/length, ny=dx/length
      const depth=(x-a[0])*nx+(y-a[1])*ny
      const sun=(nx*0.75+ny*0.66)*(0.19+0.34*rise)
      const grad=ctx.createLinearGradient(x-nx*depth,y-ny*depth,x,y)
      let previous
      for (const [z,r,g,bl] of stops) {
        const light=1+sun*(z>1600?0.58:1)
        let rgb=[r,g,bl].map(c=>clampByte(c*light))
        if (z>height) {
          // Truncate the gradient at the actual peak. Snapping the final
          // colour to the next band made adjacent hills change abruptly.
          const fraction=(height-previous.z)/(z-previous.z)
          rgb=rgb.map((c,i)=>Math.round(previous.rgb[i]+(c-previous.rgb[i])*fraction))
        }
        grad.addColorStop(Math.min(1,z/height),'rgb('+rgb.join(',')+')')
        if (z>=height) break
        previous={z,rgb}
      }
      polygon([a,b,[x,y]])
      ctx.fillStyle=grad
      ctx.fill()
      line(grad,0.65)
      // Rock striations follow the slope. They change the tint only.
      for(let j=0;j<length/1.4;j++){
        const u=random(), v=Math.min(1,u+(0.5+random()*2)/length)
        const point=(t,f)=>[x+(a[0]+dx*t-x)*f,y+(a[1]+dy*t-y)*f]
        const k=0.36+random()*0.63
        polygon([point(u,k),point(v,k),point(u*0.85+v*0.15,k*random())])
        ctx.fillStyle=random()<0.5?'rgba(255,254,217,0.12)':'rgba(11,33,42,0.16)'
        ctx.fill()
      }
    }
    for(const z of [45,90,150,300,500,800,1200,1700,2200,2700]){
      if(z>=height*0.94)break
      polygon(ring(z/height))
      line(z>=1700?'rgba(48,79,93,0.42)':'rgba(255,249,210,0.39)',z===150||z===2200?0.96:0.56)
    }
    ctx.restore()
    polygon(p)
    ctx.setLineDash([2.2, 2.5, 5.5, 1.4, 0.9, 5.3])
    line('rgba(250,255,235,0.8)', 1.05)
    ctx.setLineDash([])
  }

  function clampByte(value) {
    return Math.max(0,Math.min(255,Math.round(value)))
  }

  function compass () {
    ctx.save()
    ctx.translate(80, 84)
    ctx.fillStyle = '#a6d5d7'
    ctx.font = 'bold 16px Arial, sans-serif'
    ctx.fillText('N', 0, -43)
    ctx.beginPath()
    ctx.arc(0, 0, 26, 0, tau)
    line('rgba(177,224,222,0.53)', 1)
    ctx.beginPath()
    for (let i = 0; i < 48; i++) {
      ctx.moveTo(0, -29)
      ctx.lineTo(0, i % 3 ? -31 : -34)
      ctx.rotate(tau / 48)
    }
    line('rgba(177,224,222,0.58)', 1.2)
    for (let i = 0; i < 8; i++) {
      const length = i === 0 ? 34 : i % 2 ? 17 : 29
      const width = i % 2 ? 2.2 : 4.7
      const nose = [0, -length]
      polygon([[0, 0], [-width, -width], nose])
      ctx.fillStyle = i === 0 ? '#f4e9c3' : '#95c6c8'
      ctx.fill()
      polygon([[0, 0], [width, -width], nose])
      ctx.fillStyle = '#346477'
      ctx.fill()
      line('#a5d0d1', 0.75)
      ctx.rotate(tau / 8)
    }
    ctx.restore()
  }

  function scaleBar () {
    const km = 1000 * meter
    ctx.save()
    ctx.translate(973 - 5 * km, 965)
    ctx.fillStyle = '#c1dedd'
    ctx.font = 'bold 14px Consolas, monospace'
    ctx.textAlign = 'left'
    ctx.fillText('0', -3, -12)
    ctx.textAlign = 'right'
    ctx.fillText('5 km', 5 * km + 2, -12)
    for (let i = 0; i < 5; i += 2) ctx.fillRect(i * km, 0, km, 4)
    ctx.strokeStyle = '#c1dedd'
    ctx.lineWidth = 1.25
    ctx.strokeRect(0, 0, 5 * km, 4)
    ctx.restore()
  }
  ctx.save()
  ctx.beginPath()
  ctx.rect(0, 0, 1000, 1000)
  ctx.clip()
  ctx.lineJoin = 'round'
  sea()
  islands.forEach(contours)
  // Draw all shelves before any dry land so nearby islands cannot cover each other.
  for (const [width, color] of [[27, '#23b5ba26'], [15, '#2ac6bc40'], [8, '#5ed9c65a'], [4, '#a3edd78c']]) {
    for (const { p } of islands) {
      polygon(p)
      line(color, width)
    }
  }
  grid()
  islands.forEach(land)
  compass()
  scaleBar()
  ctx.restore()
}
