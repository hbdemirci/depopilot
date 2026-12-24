#!/usr/bin/env node
// Planlayıcının kullandığı yol ağını OpenStreetMap'ten üretir (ADR-013). Yalnızca harita verisini yenilemek ya da
// bölgeyi değiştirmek için elle çalıştırılır; uygulama çalışırken internete çıkmaz.
//
//   node scripts/build-road-network.mjs                 # Overpass API'den indirir (~10 MB sıkıştırılmış)
//   node scripts/build-road-network.mjs yollar.json     # önceden kaydedilmiş Overpass yanıtını kullanır
//
// Çıktı: server/src/main/resources/roads/ege.txt.gz. Satır biçimi (sekmeyle ayrılmış):
//   kaynak düğüm, hedef düğüm, yol sınıfı (M/T/P/S/U), tek yön (0/1), uzunluk (m), geometri (polyline, 5 ondalık)
// Veri © OpenStreetMap katkıcıları, ODbL 1.0.

import { readFileSync, mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { gzipSync } from 'node:zlib'

const BBOX = [37.3, 26.2, 39.3, 29.0] // güney, batı, kuzey, doğu: İzmir, Manisa, Aydın
const TOLERANCE_M = 10 // çizgi sadeleştirme (Douglas-Peucker)
const OUTPUT = join(dirname(fileURLToPath(import.meta.url)), '../server/src/main/resources/roads/ege.txt.gz')
const CLASSES = { motorway: 'M', trunk: 'T', primary: 'P', secondary: 'S', tertiary: 'U' }

const QUERY = `[out:json][timeout:180][bbox:${BBOX.join(',')}];
way["highway"~"^(motorway|trunk|primary|secondary|tertiary)(_link)?$"];
out body geom qt;`

async function load(file) {
  if (file) return JSON.parse(readFileSync(file, 'utf8'))
  const response = await fetch('https://overpass-api.de/api/interpreter', {
    method: 'POST',
    headers: { 'User-Agent': 'road-network-import/1.0' },
    body: new URLSearchParams({ data: QUERY }),
  })
  if (!response.ok) throw new Error(`Overpass yanıtı: ${response.status}`)
  return response.json()
}

const RAD = Math.PI / 180
const EARTH_M = 6_371_008.8

function meters([lat1, lon1], [lat2, lon2]) {
  const h =
    Math.sin(((lat2 - lat1) * RAD) / 2) ** 2 +
    Math.cos(lat1 * RAD) * Math.cos(lat2 * RAD) * Math.sin(((lon2 - lon1) * RAD) / 2) ** 2
  return 2 * EARTH_M * Math.asin(Math.min(1, Math.sqrt(h)))
}

const lineLength = (points) => points.slice(1).reduce((sum, p, i) => sum + meters(points[i], p), 0)

/** 1: yalnızca çizim yönünde, -1: ters yönde, 0: çift yön. */
function direction(tags) {
  if (['yes', 'true', '1'].includes(tags.oneway)) return 1
  if (['-1', 'reverse'].includes(tags.oneway)) return -1
  if (tags.oneway === 'no') return 0
  const implied = tags.highway.startsWith('motorway') || ['roundabout', 'circular'].includes(tags.junction)
  return implied ? 1 : 0
}

const closed = (tags) => ['no', 'private'].includes(tags.motor_vehicle ?? tags.vehicle ?? tags.access)

/** Yolları kavşaklarda böler: her kenar iki düğüm arasında kesintisiz bir yol parçasıdır. */
function toEdges(ways) {
  const uses = new Map()
  for (const way of ways) {
    way.nodes.forEach((node, i) => {
      const end = i === 0 || i === way.nodes.length - 1
      uses.set(node, (uses.get(node) ?? 0) + (end ? 2 : 1))
    })
  }
  const edges = []
  for (const way of ways) {
    const dir = direction(way.tags)
    const nodes = dir === -1 ? way.nodes.toReversed() : way.nodes
    const geometry = (dir === -1 ? way.geometry.toReversed() : way.geometry).map((p) => [p.lat, p.lon])
    const roadClass = CLASSES[way.tags.highway.replace('_link', '')]
    let start = 0
    for (let i = 1; i < nodes.length; i++) {
      if (uses.get(nodes[i]) < 2) continue
      const line = geometry.slice(start, i + 1)
      edges.push({ from: nodes[start], to: nodes[i], roadClass, oneway: dir !== 0, line, length: lineLength(line) })
      start = i
    }
  }
  return edges
}

/** Yalnızca iki kenarın buluştuğu (gerçek kavşak olmayan) düğümleri, sınıf ve yön aynıysa ortadan kaldırır. */
function contract(edges) {
  const at = new Map()
  const link = (node, edge) => at.set(node, [...(at.get(node) ?? []), edge])
  const unlink = (node, edge) => at.set(node, at.get(node).filter((e) => e !== edge))
  const live = new Set(edges)
  for (const edge of edges) {
    link(edge.from, edge)
    link(edge.to, edge)
  }
  const reversed = (e) => ({ ...e, from: e.to, to: e.from, line: e.line.toReversed() })
  for (const node of [...at.keys()]) {
    const around = at.get(node)
    if (around.length !== 2 || around[0] === around[1]) continue
    let [a, b] = around
    if (a.roadClass !== b.roadClass || a.oneway !== b.oneway) continue
    const [oldA, oldB] = [a, b]
    if (a.oneway) {
      if (a.from === node) [a, b] = [b, a]
      if (a.to !== node || b.from !== node) continue // iki yol aynı düğüme giriyor ya da çıkıyor
    } else {
      if (a.to !== node) a = reversed(a)
      if (b.from !== node) b = reversed(b)
    }
    if (a.from === b.to) continue // halka oluşturma
    const merged = { ...a, to: b.to, line: [...a.line, ...b.line.slice(1)], length: a.length + b.length }
    for (const old of [oldA, oldB]) {
      live.delete(old)
      unlink(old.from, old)
      unlink(old.to, old)
    }
    live.add(merged)
    link(merged.from, merged)
    link(merged.to, merged)
  }
  return [...live]
}

/** Her düğümünden her düğümüne gidilebilen en büyük parça (Kosaraju). Adalar ve kör uçlar dışarıda kalır. */
function largestConnected(edges) {
  const out = new Map()
  const back = new Map()
  const add = (map, from, to) => (map.has(from) ? map.get(from).push(to) : map.set(from, [to]))
  for (const e of edges) {
    add(out, e.from, e.to)
    add(back, e.to, e.from)
    if (!e.oneway) {
      add(out, e.to, e.from)
      add(back, e.from, e.to)
    }
  }
  const nodes = [...new Set(edges.flatMap((e) => [e.from, e.to]))]
  const order = []
  const seen = new Set()
  for (const root of nodes) {
    if (seen.has(root)) continue
    seen.add(root)
    const stack = [[root, 0]]
    while (stack.length > 0) {
      const frame = stack[stack.length - 1]
      const next = (out.get(frame[0]) ?? [])[frame[1]++]
      if (next === undefined) order.push(stack.pop()[0])
      else if (!seen.has(next)) {
        seen.add(next)
        stack.push([next, 0])
      }
    }
  }
  const component = new Map()
  let best = { size: 0 }
  for (const root of order.reverse()) {
    if (component.has(root)) continue
    component.set(root, root)
    const stack = [root]
    let size = 0
    while (stack.length > 0) {
      const node = stack.pop()
      size++
      for (const next of back.get(node) ?? []) {
        if (component.has(next)) continue
        component.set(next, root)
        stack.push(next)
      }
    }
    if (size > best.size) best = { root, size }
  }
  return edges.filter((e) => component.get(e.from) === best.root && component.get(e.to) === best.root)
}

function simplify(line) {
  const scale = Math.cos(line[0][0] * RAD)
  const xy = line.map(([lat, lon]) => [lon * RAD * EARTH_M * scale, lat * RAD * EARTH_M])
  const keep = new Set([0, line.length - 1])
  const stack = [[0, line.length - 1]]
  while (stack.length > 0) {
    const [a, b] = stack.pop()
    const [dx, dy] = [xy[b][0] - xy[a][0], xy[b][1] - xy[a][1]]
    const norm = dx * dx + dy * dy
    let [worst, at] = [TOLERANCE_M, -1]
    for (let i = a + 1; i < b; i++) {
      const t = norm === 0 ? 0 : ((xy[i][0] - xy[a][0]) * dx + (xy[i][1] - xy[a][1]) * dy) / norm
      const c = Math.max(0, Math.min(1, t))
      const d = Math.hypot(xy[i][0] - xy[a][0] - c * dx, xy[i][1] - xy[a][1] - c * dy)
      if (d > worst) [worst, at] = [d, i]
    }
    if (at >= 0) {
      keep.add(at)
      stack.push([a, at], [at, b])
    }
  }
  return line.filter((_, i) => keep.has(i))
}

/** Google "encoded polyline" biçimi, 5 ondalık (~1 m). */
function encode(line) {
  let text = ''
  let previous = [0, 0]
  for (const point of line) {
    const current = point.map((v) => Math.round(v * 1e5))
    for (const k of [0, 1]) {
      const delta = current[k] - previous[k]
      let value = delta < 0 ? ~(delta << 1) : delta << 1
      while (value >= 0x20) {
        text += String.fromCharCode((0x20 | (value & 0x1f)) + 63)
        value >>= 5
      }
      text += String.fromCharCode(value + 63)
    }
    previous = current
  }
  return text
}

const osm = await load(process.argv[2])
const ways = osm.elements
  .filter((e) => e.type === 'way' && e.nodes.length > 1 && !closed(e.tags))
  .sort((a, b) => a.id - b.id)
const edges = largestConnected(contract(toEdges(ways))).filter((e) => e.from !== e.to)

const ids = new Map()
const id = (node) => ids.get(node) ?? (ids.set(node, ids.size), ids.size - 1)
const rows = edges.map((e) =>
  [id(e.from), id(e.to), e.roadClass, e.oneway ? 1 : 0, Math.max(1, Math.round(e.length)), encode(simplify(e.line))].join('\t'),
)
const header = [
  '# DepoPilot yol ağı (scripts/build-road-network.mjs). Bölge: ' + BBOX.join(','),
  '# Veri: © OpenStreetMap katkıcıları, ODbL 1.0 (https://www.openstreetmap.org/copyright), ' + osm.osm3s.timestamp_osm_base,
  `nodes\t${ids.size}\tedges\t${rows.length}`,
]
mkdirSync(dirname(OUTPUT), { recursive: true })
const packed = gzipSync([...header, ...rows, ''].join('\n'), { level: 9 })
writeFileSync(OUTPUT, packed)
const km = Math.round(edges.reduce((sum, e) => sum + e.length, 0) / 1000)
console.log(`${ways.length} yol → ${ids.size} düğüm, ${rows.length} kenar, ${km} km, ${(packed.length / 1e6).toFixed(2)} MB`)
