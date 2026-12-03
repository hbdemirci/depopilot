import type { PlanDetail } from '../api/types.ts'
import { formatNumber, formatRatio, formatSigned, formatSignedPercent } from '../lib/format.ts'

function DiffBadge({ value, label }: { value: number | null; label: string }) {
  const better = value !== null && value < 0
  const worse = value !== null && value > 0
  const tone = better ? 'bg-emerald-50 text-emerald-700' : worse ? 'bg-red-50 text-red-700' : 'bg-slate-100 text-slate-600'
  return <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${tone}`}>{label}</span>
}

/** Plan metrikleri ve basit (baseline) plana göre fark: araç sayısı ve % km (spec 7.2, Faz 8). */
export function PlanMetricsCard({ plan, compact = false }: { plan: PlanDetail; compact?: boolean }) {
  const { metrics, comparison } = plan
  return (
    <div aria-label="Plan metrikleri" className="rounded-lg border border-slate-200 bg-white p-3">
      <dl className={`grid gap-3 ${compact ? 'grid-cols-2' : 'grid-cols-2 sm:grid-cols-4'}`}>
        <div>
          <dt className="text-xs text-slate-500">Araç</dt>
          <dd className="flex flex-wrap items-center gap-x-2">
            <span className="text-lg font-semibold">{metrics.vehicleCount}</span>
            <DiffBadge
              value={comparison.vehicleCountDiff}
              label={`${formatSigned(comparison.vehicleCountDiff)} araç`}
            />
          </dd>
          <dd className="text-xs text-slate-500">Basit plan: {comparison.baselineVehicleCount}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">Toplam mesafe</dt>
          <dd className="flex flex-wrap items-center gap-x-2">
            <span className="text-lg font-semibold">{formatNumber(metrics.totalKm)} km</span>
            <DiffBadge
              value={comparison.totalKmDiffPercent}
              label={`${formatSignedPercent(comparison.totalKmDiffPercent)} km`}
            />
          </dd>
          <dd className="text-xs text-slate-500">Basit plan: {formatNumber(comparison.baselineTotalKm)} km</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">Ortalama doluluk</dt>
          <dd className="text-lg font-semibold">{formatRatio(metrics.avgWeightUtilization)}</dd>
          <dd className="text-xs text-slate-500">hacim {formatRatio(metrics.avgVolumeUtilization)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-500">Sipariş / durak</dt>
          <dd className="text-lg font-semibold">
            {plan.orderCount} / {plan.stopCount}
          </dd>
          <dd className="text-xs text-slate-500">
            {/* Kapasite ve stok yetersizliği dahil: metrics.droppedOrderCount yalnızca optimizasyonun dışarıda bıraktıkları. */}
            {plan.droppedOrders.length > 0 ? `${plan.droppedOrders.length} sipariş plana alınamadı` : 'Dışarıda sipariş yok'}
          </dd>
        </div>
      </dl>
      <p className="mt-2 border-t border-slate-100 pt-2 text-sm text-slate-700">{comparison.summary}</p>
    </div>
  )
}
