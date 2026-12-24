import { lazy, Suspense } from 'react'
import type { PlanMapProps } from './PlanMap.tsx'
import { Loading } from './ui.tsx'

// Leaflet yalnızca harita gösteren sayfalarda yüklenir (ayrı parça).
const PlanMap = lazy(() => import('./PlanMap.tsx').then((module) => ({ default: module.PlanMap })))

export function LazyPlanMap(props: PlanMapProps) {
  return (
    <Suspense fallback={<Loading label="Harita yükleniyor…" />}>
      <PlanMap {...props} />
    </Suspense>
  )
}
