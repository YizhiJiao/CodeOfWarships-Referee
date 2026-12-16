// CodinGame SDK 4.7.8, PixiJS 6. Only this adapter depends on the SDK lifecycle.
import { api, MODULE_NAME, decodeGlobal, Decoder } from './cowData.js'
import * as replay from './cowRender.js'
export * from './cowData.js'

export class CowModule {
  static get moduleName () { return MODULE_NAME }

  handleGlobalData (players, raw) {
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
    this.current = current
    this.progress = fraction
    this.paint()
  }

  animateScene () {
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
    this.base.update()
  }
}
