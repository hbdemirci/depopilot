import 'leaflet/dist/leaflet.css'
import { divIcon, latLngBounds, type LatLngTuple } from 'leaflet'
import { useEffect, useMemo } from 'react'
import { MapContainer, Marker, Polyline, TileLayer, Tooltip, useMap } from 'react-leaflet'
import type { PlanGeoJson, Position, RouteProperties, StopProperties } from '../api/types.ts'
import { formatNumber, formatPercent } from '../lib/format.ts'
import { routeColor } from '../lib/colors.ts'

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
    if (points.length > 0) map.fitBounds(latLngBounds(points), { padding: [32, 32], maxZoom: 12 })
  }, [map, points])
  return null
}

const DEPOT_ICON = divIcon({ className: '', html: '<div class="depot-marker">D</div>', iconSize: [26, 26] })

function stopIcon(sequence: number, color: string) {
  return divIcon({
    className: '',
    html: `<div class="stop-marker" style="background:${color};width:22px;height:22px">${sequence}</div>`,
    iconSize: [22, 22],
  })
}

/** Plan haritası: her araç rotası ayrı renkte, numaralı duraklar, depo. */
export function PlanMap({ geoJson, className = '' }: { geoJson: PlanGeoJson; className?: string }) {
  const { depot, routes, stops } = useMemo(() => split(geoJson), [geoJson])
  const points = useMemo(
    () => [...(depot ? [depot] : []), ...stops.map((stop) => stop.position)],
    [depot, stops],
  )

  return (
    <div className={`relative h-full min-h-72 overflow-hidden rounded-lg border border-slate-200 ${className}`}>
      <MapContainer center={depot ?? [38.43, 27.42]} zoom={9} className="h-full w-full" scrollWheelZoom>
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> katkıcıları'
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        {routes.map(({ properties, line }) => (
          <Polyline
            key={properties.shipmentId}
            positions={line}
            pathOptions={{ color: routeColor(properties.vehicleIndex), weight: 4, opacity: 0.85 }}
          >
            <Tooltip sticky>
              {properties.plate} · {properties.stopCount} durak · {formatNumber(properties.distanceKm)} km
            </Tooltip>
          </Polyline>
        ))}
        {stops.map(({ properties, position }) => (
          <Marker
            key={`${properties.shipmentId}-${properties.sequence}`}
            position={position}
            icon={stopIcon(properties.sequence, routeColor(properties.vehicleIndex))}
          >
            <Tooltip>
              <strong>
                {properties.plate} · {properties.sequence}. durak
              </strong>
              <br />
              {properties.customerName} — {properties.district}/{properties.city}
              <br />
              {properties.orderNos.join(', ')}
            </Tooltip>
          </Marker>
        ))}
        {depot && (
          <Marker position={depot} icon={DEPOT_ICON}>
            <Tooltip>Depo</Tooltip>
          </Marker>
        )}
        <FitBounds points={points} />
      </MapContainer>
      <RouteLegend routes={routes.map((route) => route.properties)} />
    </div>
  )
}

function RouteLegend({ routes }: { routes: RouteProperties[] }) {
  if (routes.length === 0) return null
  return (
    <ul
      aria-label="Araç rotaları"
      className="absolute right-2 bottom-6 z-[1000] max-h-[45%] overflow-y-auto rounded-md bg-white/95 px-3 py-2 text-xs shadow"
    >
      {routes.map((route) => (
        <li key={route.shipmentId} className="flex items-center gap-2 py-0.5">
          <span
            className="inline-block h-1.5 w-5 rounded-full"
            style={{ background: routeColor(route.vehicleIndex) }}
          />
          <span className="font-medium">{route.plate}</span>
          <span className="text-slate-500">
            {route.stopCount} durak · {formatNumber(route.distanceKm)} km · ağırlık{' '}
            {formatPercent(route.weightUtilizationPct)}
          </span>
        </li>
      ))}
    </ul>
  )
}
