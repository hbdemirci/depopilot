import 'leaflet/dist/leaflet.css'
import { divIcon, latLngBounds, type LatLngTuple } from 'leaflet'
import { Fragment, useEffect, useMemo } from 'react'
import { MapContainer, Marker, Polyline, TileLayer, Tooltip, useMap } from 'react-leaflet'
import type { PlanGeoJson, Position, RouteProperties, StopProperties } from '../api/types.ts'
import { formatNumber } from '../lib/format.ts'
import { routeColor } from '../lib/colors.ts'

export interface PlanMapProps {
  geoJson: PlanGeoJson
  /** Seçili sefer (vehicleIndex): yalnızca onun durakları numaralı görünür, diğer rotalar soluklaşır. */
  selected?: number | null
  onSelect?: (vehicleIndex: number | null) => void
  /** Haritanın üstünde araç seçme listesi. */
  legend?: boolean
}

// GeoJSON koordinatları [boylam, enlem]; Leaflet [enlem, boylam] ister.
const toLatLng = ([lon, lat]: Position): LatLngTuple => [lat, lon]

interface Route {
  properties: RouteProperties
  line: LatLngTuple[]
}

interface Stop {
  properties: StopProperties
  position: LatLngTuple
}

function split(geoJson: PlanGeoJson) {
  let depot: LatLngTuple | null = null
  const routes: Route[] = []
  const stops: Stop[] = []
  for (const feature of geoJson.features) {
    const { properties, geometry } = feature
    if (properties.kind === 'DEPOT' && geometry.type === 'Point') depot = toLatLng(geometry.coordinates)
    if (properties.kind === 'ROUTE' && geometry.type === 'LineString') {
      routes.push({ properties, line: geometry.coordinates.map(toLatLng) })
    }
    if (properties.kind === 'STOP' && geometry.type === 'Point') {
      stops.push({ properties, position: toLatLng(geometry.coordinates) })
    }
  }
  return { depot, routes, stops }
}

function FitBounds({ points }: { points: LatLngTuple[] }) {
  const map = useMap()
  useEffect(() => {
    if (points.length > 0) map.fitBounds(latLngBounds(points), { padding: [24, 24], maxZoom: 13 })
  }, [map, points])
  return null
}

const DEPOT_ICON = divIcon({ className: '', html: '<div class="depot-marker" style="width:26px;height:26px">D</div>', iconSize: [26, 26] })

/** Seçili seferde numaralı işaret, genel görünümde yalnızca küçük nokta. */
function stopIcon(sequence: number, color: string, numbered: boolean) {
  const size = numbered ? 24 : 12
  return divIcon({
    className: '',
    html: `<div class="stop-marker" style="background:${color};width:${size}px;height:${size}px">${numbered ? sequence : ''}</div>`,
    iconSize: [size, size],
  })
}

/** Plan haritası: her araç yollar üzerinden ayrı renkte; bir araç seçilince onun durakları numaralanır. */
export function PlanMap({ geoJson, selected = null, onSelect, legend = false }: PlanMapProps) {
  const { depot, routes, stops } = useMemo(() => split(geoJson), [geoJson])
  const points = useMemo(
    () => [
      ...(depot ? [depot] : []),
      ...routes.filter((r) => selected === null || r.properties.vehicleIndex === selected).flatMap((r) => r.line),
    ],
    [depot, routes, selected],
  )
  const shownStops = stops.filter((stop) => selected === null || stop.properties.vehicleIndex === selected)
  // Seçili rota en üstte çizilir.
  const ordered = routes.toSorted(
    (a, b) => Number(a.properties.vehicleIndex === selected) - Number(b.properties.vehicleIndex === selected),
  )

  return (
    <div className="relative isolate h-full min-h-80 overflow-hidden rounded-xl border border-line">
      <MapContainer center={depot ?? [38.43, 27.42]} zoom={9} zoomSnap={0.25} className="h-full w-full" scrollWheelZoom>
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> katkıcıları'
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        {ordered.map(({ properties, line }) => {
          const dimmed = selected !== null && properties.vehicleIndex !== selected
          return (
            <Fragment key={`${properties.shipmentId}-${dimmed}`}>
              {!dimmed && <Polyline positions={line} interactive={false} pathOptions={{ color: '#fff', weight: 8 }} />}
              <Polyline
                positions={line}
                pathOptions={{
                  color: routeColor(properties.vehicleIndex),
                  weight: dimmed ? 3 : 4.5,
                  opacity: dimmed ? 0.25 : 1,
                }}
                eventHandlers={{ click: () => onSelect?.(properties.vehicleIndex) }}
              >
                <Tooltip sticky>
                  {properties.plate}, {properties.stopCount} durak, {formatNumber(properties.distanceKm, 0)} km
                </Tooltip>
              </Polyline>
            </Fragment>
          )
        })}
        {shownStops.map(({ properties, position }) => (
          <Marker
            key={`${properties.shipmentId}-${properties.sequence}`}
            position={position}
            icon={stopIcon(properties.sequence, routeColor(properties.vehicleIndex), selected !== null)}
          >
            <Tooltip>
              <strong>
                {properties.sequence}. {properties.customerName}
              </strong>
              <br />
              {properties.district}, {properties.city}
            </Tooltip>
          </Marker>
        ))}
        {depot && (
          <Marker position={depot} icon={DEPOT_ICON} zIndexOffset={1000}>
            <Tooltip>Depo</Tooltip>
          </Marker>
        )}
        <FitBounds points={points} />
      </MapContainer>
      {legend && routes.length > 0 && (
        <ul
          aria-label="Araç rotaları"
          className="absolute top-3 right-3 z-[1000] max-h-[60%] overflow-y-auto rounded-lg bg-white p-1.5 text-sm shadow-md"
        >
          {routes.map(({ properties }) => {
            const active = properties.vehicleIndex === selected
            return (
              <li key={properties.shipmentId}>
                <button
                  type="button"
                  aria-pressed={active}
                  onClick={() => onSelect?.(active ? null : properties.vehicleIndex)}
                  className={`flex min-h-9 w-full items-center gap-2.5 rounded-md px-2 pt-0.5 ${active ? 'bg-sign-soft' : 'hover:bg-sign-soft'}`}
                >
                  <span
                    className="mb-0.5 h-1.5 w-5 rounded-full"
                    style={{ background: routeColor(properties.vehicleIndex) }}
                  />
                  <span className="font-semibold">{properties.plate}</span>
                  <span className="ml-auto pl-2 text-muted">{formatNumber(properties.distanceKm, 0)} km</span>
                </button>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
