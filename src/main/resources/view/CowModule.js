// CodinGame SDK 4.7.8, PixiJS 6. Only this adapter depends on the SDK lifecycle.
import { api, MODULE_NAME, decodeGlobal, Decoder } from './cowData.js'
import * as replay from './cowRender.js'
export * from './cowData.js'

function drawTitle (c, ms) {
  const opacity = Math.min(1, (3400 - ms) / 760)
  const p = Math.min(1, ms / 630)
  const scale = 1 + 0.15 * (1 - p) ** 3
  c.save()
  c.fillStyle = 'rgba(2,14,25,' + opacity * 0.56 + ')'
  c.fillRect(0, 0, 1920, 1080)
  c.globalAlpha = opacity * p
  c.translate(960, 532)
  c.scale(scale, scale)
  c.shadowColor = '#041523'
  c.shadowBlur = 18
  c.textAlign = 'center'
  c.fillStyle = '#edf7ff'
  c.font = 'bold 58px Georgia'
  c.letterSpacing = '12px'
  c.fillText('CODE OF', 6, -49)
  c.font = 'bold 139px Georgia'
  c.letterSpacing = '5px'
  c.fillText('WARSHIPS', 2, 89)
  for (const direction of [-1, 1]) {
    c.save()
    c.scale(direction, 1)
    const line = c.createLinearGradient(204, 0, 462, 0)
    line.addColorStop(0, '#e3d7b3')
    line.addColorStop(1, '#e3d7b300')
    c.fillStyle = line
    c.fillRect(204, -72, 258, 4)
    c.restore()
  }
  c.restore()
}

export class CowModule {
  static get moduleName () { return MODULE_NAME }

  handleGlobalData (players, raw) {
    this.opening = raw.opening === true
    this.titleTime = 0
    this.players = players
    this.global = decodeGlobal(raw)
    this.decoder = new Decoder(this.global)
    this.selected = -1
    this.current = null
  }

  handleFrameData (frameInfo, raw) {
    // Drawer calls this once per KEY_FRAME, before playback starts.
    return this.decoder.decode(frameInfo, raw)
  }

  reinitScene (container) {
    // The Node contract tests decode dumps without a browser or PixiJS.
    if (typeof document === 'undefined') return

    // Keep click coordinates in logical pixels when Drawer resizes the stage.
    const canvas = document.createElement('canvas')
    canvas.width = 1920
    canvas.height = 1080
    this.ctx = canvas.getContext('2d', { alpha: false })
    const base = new PIXI.BaseTexture(canvas, { mipmap: PIXI.MIPMAP_MODES.OFF })
    const texture = new PIXI.Texture(base)
    const sprite = new PIXI.Sprite(texture)
    container.addChild(sprite)
    this.base = base
    // The SDK destroys the stage on resize or on loading another game, leaving
    // textures intact. Ours is unique to this scene and must be freed explicitly.
    sprite.once('destroyed', () => {
      texture.destroy(true)
      if (this.base === base) this.ctx = this.base = null
    })

    if (replay.hitTest) {
      sprite.interactive = true
      sprite.on('pointertap', e => {
        const p = e.data.getLocalPosition(sprite)
        const id = replay.hitTest(p.x, p.y)
        this.selected = this.selected === id ? -1 : id
        this.paint()
      })
    }
  }

  updateScene (previous, current, progress) {
    if (!this.ctx) return
    const fraction = Math.max(0, Math.min(1, progress))
    if (this.current === current && this.progress === fraction && this.lastBase === this.base &&
        this.vision === api.options.vision && this.zoom === api.options.zoom) return
    // The hosted player can advance several replay frames between animation callbacks.
    // Tie the fade to the replay clock. The SDK holds frame zero for one second.
    if (this.opening) {
      if (current.index > 0) {
        const info = current.frameInfo
        this.titleTime = 1000 + info.date + fraction * info.frameDuration
      } else if (this.current?.index > 0) this.titleTime = 0
    }
    this.current = current
    this.progress = fraction
    this.paint()
  }

  animateScene (step) {
    if (this.opening && this.current?.index === 0 && this.titleTime < 630) {
      this.titleTime += step
      this.paint()
      return
    }
    // Settings may change with the timeline paused.
    if (this.vision !== api.options.vision || this.zoom !== api.options.zoom) this.paint()
  }

  paint () {
    if (!this.ctx || !this.current) return
    this.lastBase = this.base
    this.vision = api.options.vision
    this.zoom = api.options.zoom
    replay.drawReplay(this.ctx, this.decoder, this.current, this.progress, {
      platform: true, vision: this.vision, players: this.players, selected: this.selected, zoom: this.zoom
    })
    if (this.opening && this.titleTime < 3400) drawTitle(this.ctx, this.titleTime)
    this.base.update()
  }
}
