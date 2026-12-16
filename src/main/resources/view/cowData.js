// Decode CodinGame replay frames.
export const CONTRACT_VERSION = 2
export const MODULE_NAME = 'cow'

// ---------------------------------------------------------------- codes (mirror ViewCodes.java)

export const EV = {
  SALVO: 1, HIT: 2, TORP: 3, TORP_END: 4, TORP_SPOT: 5, RAM: 6, FIRE: 7, FIRE_OUT: 8,
  FLOOD: 9, FLOOD_OUT: 10, CONS: 11, CAPTURE: 12, SINK: 13, IGNORED: 14
}
export const EV_NAME = ['', 'salvo', 'hit', 'torp', 'torpEnd', 'torpSpot', 'ram', 'fire', 'fireOut',
  'flood', 'floodOut', 'cons', 'capture', 'sink', 'ignored']
export const ST = {
  FIRES_MASK: 0x7, FLOODS_SHIFT: 3, DCP: 1 << 5, HEAL: 1 << 6, HYDRO: 1 << 7,
  VISIBLE: 1 << 8, BLOOM: 1 << 9, BLOCKED: 1 << 10, DAMAGED: 1 << 11
}
export const CODE = { WATER: -1, ISLAND: -2 }
export const HIT_KINDS = ['citadel', 'pen', 'overpen', 'ricochet', 'shatter']
export const TORP_END = { HIT: 0, RANGE: 1, ISLAND: 2, DUD: 3 }
export const CONS = { DCP: 0, HEAL: 1, HYDRO: 2 }
export const END = { SCORE: 0, SCORE_EXHAUSTED: 1, FLEET_DESTROYED: 2, TURN_LIMIT: 3, FORFEIT: 4 }
export const IGN = { NOT_LOADED: 1, NOT_ON_TARGET: 2, LOCKED: 4, CONSUMABLE: 8, TORPEDO: 16, OTHER: 32 }
export const SAMPLES = 256
export const DEG = Math.PI / 180

/** Viewer options (config.js "options" can toggle them). vision: -1 everything, 0 or 1 what that player knows. */
export const api = { options: { vision: -1, zoom: 1, log: false } }

// ---------------------------------------------------------------- global data

/** Decoded global data: the raw object plus zones/ships/islands as objects and the 256 sample points per class. */
export function decodeGlobal (raw) {
  if (raw.version !== CONTRACT_VERSION) {
    console.warn(`[cow] contract version ${raw.version}, this module expects ${CONTRACT_VERSION}`)
  }
  // Validate the geometry before it can be used to size chart drawing loops.
  if (!Number.isFinite(raw.side) || raw.side <= 0 || !Array.isArray(raw.islands) ||
      raw.islands.some(({p, h}) => !Array.isArray(p) || p.length < 6 || p.length % 2 ||
        p.some(v => !Number.isFinite(v) || v < 0 || v > raw.side) ||
        (h != null && (!Number.isFinite(h) || h < 0)))) throw Error('Invalid map geometry')
  return {
    ...raw,
    zones: raw.zones.map(([x, y, r], id) => ({ id, x, y, r, letter: String.fromCharCode(65 + id) })),
    islands: raw.islands.map(({ h, p }) => ({ height: h ?? 0, points: p })),
    ships: raw.ships.map(([owner, type], id) => ({ id, owner, type })),
    // Optional keys arrive absent (the SDK's Gson drops nulls): made explicit nulls here.
    torpedo: raw.torpedo ?? null,
    types: raw.types.map(t => ({
      ...t,
      citadel: t.citadel ?? null,
      turrets: t.turrets.map(m => ({ ...m, arc: m.arc ?? null })),
      launchers: t.launchers.map(m => ({ ...m, arc: m.arc ?? null })),
      samples: expandSamples(t.dispersionBase)
    }))
  }
}

/** The 256 sample points (u, v) from the 32 base points: index 8 i + j, j in (c,d) (-c,d) (c,-d) (-c,-d) (d,c) (-d,c) (d,-c) (-d,-c). */
export function expandSamples (base) {
  const out = []
  for (const [c, d] of base) {
    out.push([c, d], [-c, d], [c, -d], [-c, -d], [d, c], [-d, c], [d, -c], [-d, -c])
  }
  return out
}

/**
 * Sample index shown as display shell k of a salvo of n barrels fired by player `owner` (CowViewSerializer.displaySample):
 * player 1 uses the u-mirror (index ^ 1) of player 0's point, so a mirror game is drawn as a mirror image.
 */
export function displaySample (k, n, owner = 0) {
  const group = Math.floor((32 * (2 * k + 1)) / (2 * n))
  const sym = (3 * k + n) % 8
  return (8 * group + sym) ^ (owner === 1 ? 1 : 0)
}

// ---------------------------------------------------------------- frames

function decodeShip (g, id, a) {
  const info = g.ships[id]
  const cls = g.types[info.type]
  const nt = cls.turrets.length
  const nl = cls.launchers.length
  const nc = cls.consumables.length
  if (a.length !== 7 + 2 * (nt + nl + nc)) throw new Error(`[cow] ship ${id}: array of ${a.length} values`)
  let k = 7
  const turrets = []
  for (let i = 0; i < nt; i++, k += 2) turrets.push({ angle: a[k] / 10, reload: a[k + 1] >> 1, ap: (a[k + 1] & 1) === 1 })
  const launchers = []
  for (let i = 0; i < nl; i++, k += 2) launchers.push({ angle: a[k] / 10, reload: a[k + 1] })
  const consumables = []
  for (let i = 0; i < nc; i++, k += 2) consumables.push({ kind: cls.consumables[i].kind, charges: a[k], cooldown: a[k + 1] })
  const st = a[5]
  return {
    id,
    owner: info.owner,
    type: info.type,
    cls,
    x: a[0] / 10, // metres
    y: a[1] / 10,
    heading: a[2] / 10, // degrees clockwise from east (screen), 0..359.9
    speed: a[3] / 10, // m/s along the heading
    hp: a[4] / 100,
    sunk: a[4] === 0,
    status: st,
    fires: st & ST.FIRES_MASK,
    floods: (st >> ST.FLOODS_SHIFT) & 3,
    dcp: (st & ST.DCP) !== 0,
    heal: (st & ST.HEAL) !== 0,
    hydro: (st & ST.HYDRO) !== 0,
    visible: (st & ST.VISIBLE) !== 0,
    bloom: (st & ST.BLOOM) !== 0,
    blocked: (st & ST.BLOCKED) !== 0,
    damaged: (st & ST.DAMAGED) !== 0,
    gear: Math.floor(a[6] / 5) - 1,
    rudderGear: (a[6] % 5) - 2,
    turrets,
    launchers,
    consumables
  }
}

/**
 * Turns the frames into full states, in order. Keeps the game-long registries: salvos[id] and torpedoes[id]
 * (launch data plus, once known, the landing or end), which every frame's events point to.
 */
export class Decoder {
  constructor (global) {
    this.g = global
    this.frames = []
    this.rawShips = []
    this.salvos = []
    this.torpedoes = []
    this.longestFlight = 0
    this.lastSeen = global.ships.map(() => -1)
    this.messages = global.ships.map(() => '') // MSG of each ship ("" = none), updated by the frames' "m" key
  }

  decode (frameInfo, raw) {
    const g = this.g
    const prev = this.frames.length ? this.frames[this.frames.length - 1] : null
    const index = this.frames.length
    if (raw == null) { // a turn without module data: nothing changed
      const same = { ...prev, frameInfo, index, events: [], previous: prev }
      this.frames.push(same)
      return same
    }
    for (const [id, text] of raw.m || []) this.messages[id] = text
    const turn = raw.t
    const T1 = turn * g.turnSeconds // game time of this state (end of turn `turn`)
    const T0 = Math.max(0, T1 - g.turnSeconds)
    const zones = g.zones.map((z, i) => ({
      id: i, owner: raw.z[3 * i], progress: [raw.z[3 * i + 1], raw.z[3 * i + 2]]
    }))
    const ships = raw.sh.map((a, i) => {
      if (a === 0) a = this.rawShips[i]
      this.rawShips[i] = a
      const ship = decodeShip(g, i, a)
      ship.message = this.messages[i] // the MSG of the orders of this turn ("" = none)
      return ship
    })
    // Accept the seven fields as dense rows or sparse pairs.
    if (raw.h != null) this.hasHealth = true
    if (raw.conditions || this.hasHealth) {
      ships.forEach((s, id) => { s.condition = raw.conditions?.[id] || Array(7).fill(0) })
      const packed = raw.h || []
      for (let i = 0; i < packed.length; i += 2) {
        const key = packed[i]
        ships[Math.floor(key / 7)].condition[key % 7] = packed[i + 1]
      }
    }
    ships.forEach((s, i) => { if (s.visible) this.lastSeen[i] = index })
    const state = {
      index,
      frameInfo,
      turn,
      T0,
      T1,
      scores: raw.s,
      zones,
      ships,
      lastKnown: this.lastSeen.slice(), // per ship: index of the last frame where its enemy saw it, -1 never
      events: [],
      end: raw.end ? { winner: raw.end[0], reason: raw.end[1] } : null,
      previous: prev
    }
    state.previous = prev || state
    for (const e of raw.ev || []) state.events.push(this.decodeEvent(e, state, state.previous))
    this.frames.push(state)
    return state
  }

  decodeEvent (e, state, prev) {
    const g = this.g
    const t = e[1] / 100
    const ev = { type: e[0], name: EV_NAME[e[0]], t, T: state.T0 + t }
    switch (e[0]) {
      case EV.SALVO: {
        const [, , ship, turret, ap, lx, ly, flightCs, H, L, A, B, C] = e
        const s0 = prev.ships[ship] // pose at the start of the turn
        const mount = s0.cls.turrets[turret]
        const salvo = {
          id: this.salvos.length,
          ship,
          owner: g.ships[ship].owner,
          turret,
          ap: ap === 1,
          barrels: mount.barrels,
          from: mountPosition(s0, mount),
          to: { x: lx, y: ly },
          launchT: ev.T,
          flight: flightCs / 100, // The landing instant, a whole number of 0.1 s sub-steps after the launch
          landT: ev.T + flightCs / 100,
          H,
          L,
          A,
          B,
          C,
          result: null
        }
        this.salvos.push(salvo)
        this.longestFlight = Math.max(this.longestFlight, salvo.flight)
        ev.salvo = salvo
        break
      }
      case EV.HIT: {
        const salvo = this.salvos[e[2]]
        const blocked = e[3]
        const n = salvo.barrels
        let k = 4
        const codes = e.slice(k, k + n)
        k += n
        let island = null
        if (blocked > 0) {
          island = { x: e[k], y: e[k + 1] }
          k += 2
        }
        const hits = []
        for (; k + 7 <= e.length; k += 7) {
          hits.push({ target: e[k], damage: e[k + 1] / 100, counts: e.slice(k + 2, k + 7) })
        }
        salvo.result = { T: ev.T, blocked, codes, island, hits }
        Object.assign(ev, { salvo, blocked, codes, island, hits })
        break
      }
      case EV.TORP: {
        const [, , ship, launcher, xDm, yDm, ...headings] = e
        ev.torpedoes = headings.map(h => {
          const torp = {
            id: this.torpedoes.length,
            ship,
            owner: g.ships[ship].owner,
            launcher,
            x0: xDm / 10,
            y0: yDm / 10,
            angle: h / 100, // degrees clockwise from east
            launchT: ev.T,
            end: null, // { T, cause, target, damage }
            spotT: g.league < 3 ? ev.T : null // when the enemy of the owner starts to see it
          }
          this.torpedoes.push(torp)
          return torp
        })
        break
      }
      case EV.TORP_END: { // cause HIT (target, damage), DUD (target, no damage: within the arming time), RANGE, ISLAND
        const torp = this.torpedoes[e[2]]
        torp.end = { T: ev.T, cause: e[3], target: e[4], damage: e[5] / 100 }
        Object.assign(ev, { torpedo: torp, cause: e[3], target: e[4], damage: e[5] / 100 })
        break
      }
      case EV.TORP_SPOT: {
        const torp = this.torpedoes[e[2]]
        if (torp.spotT == null) torp.spotT = ev.T
        ev.torpedo = torp
        break
      }
      case EV.RAM:
        Object.assign(ev, { a: e[2], b: e[3], damageA: e[4] / 100, damageB: e[5] / 100 })
        break
      case EV.FIRE: case EV.FLOOD:
        ev.ship = e[2]
        ev.node = e[3]
        break
      case EV.SINK:
        ev.ship = e[2]
        break
      case EV.FIRE_OUT: case EV.FLOOD_OUT:
        Object.assign(ev, { ship: e[2], count: e[3] })
        break
      case EV.CONS:
        Object.assign(ev, { ship: e[2], kind: e[3] })
        break
      case EV.CAPTURE:
        Object.assign(ev, { zone: e[2], player: e[3] })
        break
      case EV.IGNORED:
        Object.assign(ev, { ship: e[2], mask: e[3] })
        break
      default:
        console.warn('[cow] unknown event', e)
    }
    return ev
  }
}

// ---------------------------------------------------------------- geometry helpers (all in metres, degrees, seconds)

/** Shortest signed difference b - a in degrees, -180..180. */
export function angleDiff (a, b) {
  return ((((b - a) % 360) + 540) % 360) - 180
}

/** World position of a hardpoint (turret or launcher) of a ship pose {x, y, heading}. */
export function mountPosition (pose, mount) {
  const c = Math.cos(pose.heading * DEG)
  const s = Math.sin(pose.heading * DEG)
  return { x: pose.x + c * mount.fwd - s * mount.lat, y: pose.y + s * mount.fwd + c * mount.lat }
}

/** World direction (degrees clockwise from east) of a mount: ship heading + rest yaw + relative angle. */
export function mountWorldAngle (heading, mount, relAngle) {
  return heading + mount.yaw + relAngle
}

/**
 * Ship pose at progress p (0..1) of the turn from prev to cur: cubic Hermite on the position with the end
 * velocities (speed along the heading, times the turn length) as tangents; linear when the ship was blocked or
 * is sunk. Heading: shortest-path interpolation.
 */
export function shipPose (prev, cur, p, turnSeconds, linear = false) {
  const heading = prev.heading + angleDiff(prev.heading, cur.heading) * p
  if (linear || cur.blocked || prev.sunk || p <= 0 || p >= 1) {
    const q = Math.min(1, Math.max(0, p))
    return { x: prev.x + (cur.x - prev.x) * q, y: prev.y + (cur.y - prev.y) * q, heading }
  }
  const p2 = p * p
  const p3 = p2 * p
  const h00 = 2 * p3 - 3 * p2 + 1
  const h10 = p3 - 2 * p2 + p
  const h01 = -2 * p3 + 3 * p2
  const h11 = p3 - p2
  const m0 = prev.speed * turnSeconds
  const m1 = cur.speed * turnSeconds
  const c0 = Math.cos(prev.heading * DEG)
  const s0 = Math.sin(prev.heading * DEG)
  const c1 = Math.cos(cur.heading * DEG)
  const s1 = Math.sin(cur.heading * DEG)
  return {
    x: h00 * prev.x + h10 * m0 * c0 + h01 * cur.x + h11 * m1 * c1,
    y: h00 * prev.y + h10 * m0 * s0 + h01 * cur.y + h11 * m1 * s1,
    heading
  }
}

/** Shell height at the fraction s of the ground distance. */
export function shellHeight (salvo, s) {
  const r = 1 - s
  return s * r * (r * salvo.A + s * salvo.B) + salvo.C * s * s * r * r
}

/** A salvo in flight at game time T: ground point, height and fraction s (s = time fraction, an approximation), or null. */
export function salvoAt (salvo, T) {
  if (T < salvo.launchT || T > salvo.landT) return null
  const s = salvo.flight > 0 ? (T - salvo.launchT) / salvo.flight : 1
  return {
    s,
    x: salvo.from.x + (salvo.to.x - salvo.from.x) * s,
    y: salvo.from.y + (salvo.to.y - salvo.from.y) * s,
    h: shellHeight(salvo, s)
  }
}

/** Water footprint of display shell k (where it splashes if it misses): P + u H e + v L f. */
export function footprint (global, salvo, k) {
  const cls = global.types[global.ships[salvo.ship].type]
  const [u, v] = cls.samples[displaySample(k, salvo.barrels, salvo.owner)]
  const dx = salvo.to.x - salvo.from.x
  const dy = salvo.to.y - salvo.from.y
  const d = Math.hypot(dx, dy) || 1
  const fx = dx / d
  const fy = dy / d
  return { x: salvo.to.x + u * salvo.H * -fy + v * salvo.L * fx, y: salvo.to.y + u * salvo.H * fx + v * salvo.L * fy }
}

/** Torpedo position at game time T (straight line, constant speed), or null before launch / after its end. */
export function torpedoAt (torp, T, speed) {
  if (T < torp.launchT) return null
  if (torp.end && T > torp.end.T) return null
  const d = speed * (T - torp.launchT)
  return { x: torp.x0 + d * Math.cos(torp.angle * DEG), y: torp.y0 + d * Math.sin(torp.angle * DEG) }
}

/** Discrete damage an event does to a ship (shell hits, torpedo hits, rams), HP. */
export function eventDamage (ev, shipId) {
  if (ev.type === EV.HIT) {
    let d = 0
    for (const h of ev.hits) if (h.target === shipId) d += h.damage
    return d
  }
  if (ev.type === EV.TORP_END && ev.cause === TORP_END.HIT && ev.target === shipId) return ev.damage
  if (ev.type === EV.RAM) return (ev.a === shipId ? ev.damageA : 0) + (ev.b === shipId ? ev.damageB : 0)
  return 0
}

/** HP shown at time t (s into the turn): discrete hits at their times, the rest (fire, flood, heal, rounding) linear. */
export function hpAt (prevShip, curShip, events, t, turnSeconds) {
  let all = 0
  let before = 0
  for (const e of events) {
    const d = eventDamage(e, curShip.id)
    all += d
    if (e.t <= t) before += d
  }
  // A final hit may exceed the remaining HP. That excess was discarded when
  // the referee clamped HP to zero; it is not a repair before the impact.
  const residual = prevShip.hp - curShip.hp - all
  const rest = curShip.sunk ? Math.max(0, residual) : residual
  const hp = prevShip.hp - before - rest * Math.min(1, Math.max(0, t / turnSeconds))
  return Math.min(curShip.cls.hp, Math.max(0, hp))
}

/** What player `viewer` knows of ship `id` in decoded frame `state`: its state, the last-known one (ghost), or null. */
export function knownShip (decoder, state, id, viewer) {
  const s = state.ships[id]
  if (viewer < 0 || s.owner === viewer || s.visible) return { ship: s, ghost: false }
  const k = state.lastKnown[id]
  return k < 0 ? null : { ship: decoder.frames[k].ships[id], ghost: true }
}

// A local dump and an SDK replay share the same state, event and time model.
export function decodeDump (input) {
  const dump = typeof input === 'string' ? JSON.parse(input) : input
  if (dump?.format !== 'cow-view-dump' || dump.module !== MODULE_NAME ||
      dump.version !== CONTRACT_VERSION || dump.global?.version !== CONTRACT_VERSION) {
    throw new Error('Expected a Code of Warships .view.json replay (version ' + CONTRACT_VERSION + ')')
  }
  const g = decodeGlobal(dump.global)
  if (!Array.isArray(dump.frames) || !dump.frames.length || dump.frames.length > g.maxTurns + 1 ||
      g.ships.length !== 6 || g.zones.length !== 3 || !(g.side > 0) || !(g.turnSeconds > 0)) {
    throw new Error('Invalid replay map or frame count')
  }
  const d = new Decoder(g)
  d.players = dump.players
  d.frameDuration = dump.frameDuration || 200
  d.seed = dump.seed
  let date = 0
  dump.frames.forEach((raw, number) => {
    if (raw?.t !== number || raw.sh?.length !== g.ships.length || raw.s?.length !== 2 ||
        raw.z?.length !== 3 * g.zones.length) throw new Error('Invalid replay frame ' + number)
    const frameDuration = number ? d.frameDuration : 0
    d.decode({ number, frameDuration, date }, raw)
    date += frameDuration
  })
  return d
}

// Launch times are sorted. During a seek we need only inspect the records
// which could still be alive, independent of the prior playback position.
function firstLaunch (records, T) {
  let a = 0
  let b = records.length
  while (a < b) {
    const m = (a + b) >>> 1
    if (records[m].launchT < T) a = m + 1
    else b = m
  }
  return a
}

function mountsAt (a, b, p) {
  return a.map((m, i) => ({ ...m, angle: m.angle + angleDiff(m.angle, b[i].angle) * p }))
}

function shipAt (d, frame, id, p, t, vision) {
  const prev = frame.previous
  const ship = frame.ships[id]
  const a = prev.ships[id]
  const enemy = vision >= 0 && vision !== ship.owner
  // Visibility is sampled at the end of a turn. Never interpolate across
  // either edge of a hidden interval: it would disclose an unseen course.
  if (enemy && !(p === 1 ? ship.visible : a.visible && ship.visible)) {
    const seen = p === 1 ? frame.lastKnown[id] : prev.lastKnown[id]
    const old = d.frames[Math.max(0, seen)].ships[id]
    return { ...old, message: '', ghost: seen >= 0, hidden: seen < 0, visible: false, lastSeen: seen }
  }
  if (p === 1) return { ...ship, message: enemy ? '' : ship.message, ghost: false, hidden: false }
  const s = {
    ...a,
    // V2 moves on a single segment and can stop abruptly at a boundary.
    ...shipPose(a, ship, p, d.g.turnSeconds, d.g.variant === 'V2'),
    message: enemy ? '' : ship.message,
    ghost: false,
    hidden: false,
    gear: ship.gear,
    rudderGear: ship.rudderGear,
    speed: a.speed + p * (ship.speed - a.speed),
    hp: hpAt(a, ship, frame.events, t, d.g.turnSeconds),
    turrets: mountsAt(a.turrets, ship.turrets, p),
    launchers: mountsAt(a.launchers, ship.launchers, p),
    consumables: a.consumables.map(m => ({ ...m }))
  }
  for (const [i, turret] of s.turrets.entries()) {
    // A change of ammo starts a new cycle only on a previously loaded mount.
    if (turret.ap !== ship.turrets[i].ap && !turret.reload) turret.reload = ship.cls.gunReloadTurns
    turret.ap = ship.turrets[i].ap
  }
  const active = ['dcp', 'heal', 'hydro']
  for (const [i, item] of s.consumables.entries()) {
    const flag = active[item.kind]
    if (!s[flag] || ship[flag]) continue
    const { work, reload } = ship.cls.consumables[i]
    const used = Math.ceil((work + reload) / d.g.turnSeconds) - item.cooldown
    s[flag] = used * d.g.turnSeconds + t < work
  }
  if (a.condition && ship.condition) {
    const part = a.hp === ship.hp ? p : Math.max(0, Math.min(1, (a.hp - s.hp) / (a.hp - ship.hp)))
    const elapsed = Math.floor(t * 10 + 1e-6)
    s.condition = a.condition.map((v, i) => i ? Math.max(0, v - elapsed) : v + (ship.condition[0] - v) * part)
  }
  for (const e of frame.events) {
    if (e.t > t) continue
    // The reload starts in the launch frame. The recorded end-of-turn
    // counter already includes the first decrement.
    if (e.type === EV.SALVO) {
      if (e.salvo.ship === id) {
        s.turrets[e.salvo.turret].reload = ship.cls.gunReloadTurns
        s.bloom = ship.bloom
      }
      continue
    }
    if (e.type === EV.TORP) {
      const group = e.torpedoes[0]
      if (group?.ship === id) s.launchers[group.launcher].reload = ship.cls.torpedoReloadTurns
      continue
    }
    if (e.ship !== id) continue
    if (s.condition) {
      if (e.type === EV.CONS && e.kind === CONS.DCP) s.condition.fill(0, 1)
      if ((e.type === EV.FIRE || e.type === EV.FLOOD) && e.node != null) {
        const k = (e.type === EV.FIRE ? 1 : 5) + e.node
        s.condition[k] = ship.condition[k] + Math.max(0, Math.round(10 * (d.g.turnSeconds - t)))
      }
    }
    if (e.type === EV.FIRE) s.fires++
    if (e.type === EV.FIRE_OUT) s.fires -= e.count
    if (e.type === EV.FLOOD) s.floods++
    if (e.type === EV.FLOOD_OUT) s.floods -= e.count
    if (e.type === EV.CONS) {
      s[active[e.kind]] = true
      const index = s.consumables.findIndex(m => m.kind === e.kind)
      if (index >= 0) {
        const { work, reload } = ship.cls.consumables[index]
        const item = s.consumables[index]
        item.charges = ship.consumables[index].charges
        item.cooldown = Math.ceil((work + reload) / d.g.turnSeconds)
      }
    }
  }
  if (ship.sunk && !s.hp) s.sunk = true
  return s
}

function torpedoKnown (tr, T, vision) {
  return vision < 0 || tr.owner === vision || (tr.spotT != null && tr.spotT <= T)
}

// Do not show unseen launches, private messages or damage labels on a
// contact which has disappeared. Shells themselves are always public.
function publicEvent (ev, ships, vision, source) {
  if (vision < 0) return ev
  // A later sighting must not reveal a hidden hit from an earlier frame.
  const concealed = id => ships[id]?.ghost || ships[id]?.hidden ||
    (source.ships[id]?.owner !== vision && !source.ships[id]?.visible)
  if ((ev.type === EV.CONS || ev.type === EV.IGNORED) && ships[ev.ship]?.owner !== vision) return null
  if (ev.type === EV.TORP_SPOT && ev.torpedo.owner === vision) return null
  if (ev.torpedo && !torpedoKnown(ev.torpedo, ev.T, vision)) return null
  if (ev.torpedoes && ev.torpedoes[0].owner !== vision) return null
  if (ev.ship != null && concealed(ev.ship)) return null
  if (ev.type === EV.RAM && (concealed(ev.a) || concealed(ev.b))) return null
  if (ev.type === EV.HIT) {
    const hits = ev.hits.filter(h => !concealed(h.target))
    const codes = ev.codes.map(c => c >= 0 && concealed(c >> 3) ? CODE.WATER : c)
    return { ...ev, hits, codes, salvo: { ...ev.salvo, result: { ...ev.salvo.result, hits, codes } } }
  }
  if (ev.type === EV.SALVO) return { ...ev, salvo: { ...ev.salvo, result: null } }
  if (ev.type === EV.TORP) return { ...ev, torpedoes: ev.torpedoes.map(t => ({ ...t, spotT: null, end: null })) }
  if (ev.type === EV.TORP_SPOT) return { ...ev, torpedo: { ...ev.torpedo, end: null } }
  return ev
}

/**
 * Pure, random-access render state. T and effect ages are game seconds,
 * coordinates are metres, headings clockwise degrees. Ships retain stable
 * ids: skip hidden ships and draw ghosts only at their last known position.
 * The decoder and frames remain untouched, including across vision changes.
 */
export function sampleFrame (decoder, state, progress = 1, vision = -1) {
  const d = decoder
  const g = d.g
  const still = state.turn === state.previous.turn || state.end?.reason === END.FORFEIT
  const p = still ? 1 : Math.min(1, Math.max(0, progress))
  const snapshot = p === 1 ? state : state.previous
  const t = p * g.turnSeconds
  const T = state.end?.reason === END.FORFEIT ? state.T0 : still ? state.T1 : state.T0 + t
  const ships = state.ships.map((_, i) => shipAt(d, state, i, p, t, vision))
  const salvos = []
  const torpedoes = []
  const effects = []
  const events = []
  for (let i = firstLaunch(d.salvos, T - d.longestFlight - 1e-6); i < d.salvos.length; ++i) {
    const s = d.salvos[i]
    if (s.launchT > T || s.launchT >= state.T1) break
    const pos = salvoAt(s, T)
    if (pos && (!s.result || s.result.T > T)) {
      salvos.push({ ...s, ...pos, result: vision < 0 ? s.result : null })
    }
  }
  if (g.torpedo) {
    const { speed, range } = g.torpedo
    for (let i = firstLaunch(d.torpedoes, T - range / speed - 0.1); i < d.torpedoes.length; ++i) {
      const tr = d.torpedoes[i]
      if (tr.launchT > T || tr.launchT >= state.T1) break
      if (!torpedoKnown(tr, T, vision) || tr.end?.T <= T) continue
      const pos = torpedoAt(tr, T, speed)
      if (pos) torpedoes.push({ ...tr, ...pos, spotT: vision === tr.owner ? null : tr.spotT, end: null })
    }
  }
  let first = state.index
  while (first > 0 && d.frames[first - 1].T1 >= T - 5) --first
  for (let i = first; i <= state.index; ++i) {
    for (const e of d.frames[i].events) {
      if (e.T > T || e.T < T - 5) continue
      const shown = publicEvent(e, ships, vision, d.frames[i])
      if (!shown) continue
      effects.push({ ...shown, age: T - e.T })
      if (i === state.index) events.push(shown)
    }
  }
  return {
    ...state, T, ships, salvos, torpedoes, events, effects,
    scores: snapshot.scores, zones: snapshot.zones, end: snapshot.end, lastKnown: snapshot.lastKnown
  }
}

