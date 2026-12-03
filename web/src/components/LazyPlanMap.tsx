import { lazy, Suspense } from 'react'
import type { PlanGeoJson } from '../api/types.ts'
import { Loading } from './ui.tsx'

// Leaflet yalnızca harita gösteren sayfalarda yüklenir (ayrı parça).
const PlanMap = lazy(() => import('./PlanMap.tsx').then((module) => ({ default: module.PlanMap })))

export function LazyPlanMap(props: { geoJson: PlanGeoJson; className?: string }) {
  return (
    <Suspense fallback={<Loading label="Harita yükleniyor…" />}>
      <PlanMap {...props} />
    </Suspense>
  )
}
