import type { PlanDetail } from '../api/types.ts'
import { formatNumber } from '../lib/format.ts'

/** Planın üç sayısı ve basit (baseline) plana göre tek cümlelik fark; cümle sunucudan gelir (spec 7.2). */
export function PlanFigures({ plan, large = false }: { plan: PlanDetail; large?: boolean }) {
  const figures = [
    [formatNumber(plan.metrics.vehicleCount, 0), 'araç'],
    [formatNumber(plan.orderCount, 0), 'sipariş'],
    [formatNumber(plan.metrics.totalKm, 0), 'km'],
  ]
  return (
    <div aria-label="Plan metrikleri">
      <ul className={`flex flex-wrap ${large ? 'gap-x-10 gap-y-2' : 'gap-x-4'}`}>
        {figures.map(([value, unit]) => (
          <li key={unit} className="text-muted">
            <span className={`mr-0.5 font-extrabold tracking-tight text-ink ${large ? 'text-4xl' : 'text-xl'}`}>
              {value}
            </span>{' '}
            {unit}
          </li>
        ))}
      </ul>
      <p className="mt-1 text-sm text-muted">{plan.comparison.summary}</p>
    </div>
  )
}
