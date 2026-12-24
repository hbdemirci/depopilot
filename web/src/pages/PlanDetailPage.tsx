import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import type { ShipmentView } from '../api/types.ts'
import { useCurrentUser } from '../auth/useSession.ts'
import { ApprovalActions } from '../components/ApprovalActions.tsx'
import { LazyPlanMap } from '../components/LazyPlanMap.tsx'
import { PlanFigures } from '../components/PlanFigures.tsx'
import { Badge, ErrorMessage, Loading, PageHeader, Plate } from '../components/ui.tsx'
import { routeColor } from '../lib/colors.ts'
import { formatDay, formatNumber, formatPercent } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'

/** Plan: üç sayı, onay, harita ve araçlar. Araca basınca rotası haritada öne çıkar, durakları açılır. */
export function PlanDetailPage() {
  const user = useCurrentUser()
  const id = Number(useParams().id)
  const valid = Number.isInteger(id) && id > 0
  const [selected, setSelected] = useState<number | null>(null)
  const plan = useQuery({ queryKey: ['plan', id], queryFn: () => api.plan(id), enabled: valid })
  const geoJson = useQuery({ queryKey: ['plan-geojson', id], queryFn: () => api.planGeoJson(id), enabled: valid })
  const actionId = plan.data?.actionId ?? null
  const approval = useQuery({
    queryKey: ['approval', actionId],
    queryFn: () => api.approval(actionId!),
    enabled: actionId !== null && user.role === 'MANAGER',
  })

  if (!valid) return <ErrorMessage error={new Error('Geçersiz plan numarası.')} />
  if (plan.isPending) return <Loading />
  if (plan.isError) return <ErrorMessage error={plan.error} />

  const { shipments, droppedOrders } = plan.data
  return (
    <>
      <PageHeader title={plan.data.cities.join(', ')}>
        <p className="mt-1 flex flex-wrap items-center gap-x-4 text-muted">
          <span>Teslim {formatDay(plan.data.deliveryDate)}</span>
          <span>Plan #{plan.data.id}</span>
          <Badge tone={statusTone(plan.data.status)}>{plan.data.statusLabel}</Badge>
        </p>
      </PageHeader>

      <div className="mb-6 flex flex-wrap items-end justify-between gap-x-10 gap-y-4">
        <PlanFigures plan={plan.data} large />
        {approval.isError && <ErrorMessage error={approval.error} />}
        {approval.data && (
          <article aria-label={`Onay talebi #${approval.data.id}`}>
            <ApprovalActions approval={approval.data} />
          </article>
        )}
      </div>

      <div className="grid gap-6 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <div className="h-[24rem] lg:sticky lg:top-6 lg:order-2 lg:h-[calc(100dvh-3rem)] lg:max-h-[44rem]">
          {geoJson.isPending && <Loading label="Harita yükleniyor…" />}
          {geoJson.isError && <ErrorMessage error={geoJson.error} />}
          {geoJson.data && <LazyPlanMap geoJson={geoJson.data} selected={selected} onSelect={setSelected} />}
        </div>
        <div>
          <ul aria-label="Araçlar" className="border-t border-line">
            {shipments.map((shipment, index) => (
              <Vehicle
                key={shipment.id}
                shipment={shipment}
                color={routeColor(index)}
                open={selected === index}
                onToggle={() => setSelected(selected === index ? null : index)}
              />
            ))}
          </ul>
          {droppedOrders.length > 0 && (
            <details className="mt-5">
              <summary className="cursor-pointer font-semibold">{droppedOrders.length} sipariş plana alınamadı</summary>
              <ul className="mt-2 text-sm text-muted">
                {droppedOrders.map((dropped) => (
                  <li key={dropped.orderId} className="py-1">
                    <Link
                      to={`/orders?orderNo=${encodeURIComponent(dropped.orderNo)}`}
                      className="font-semibold text-sign underline underline-offset-3"
                    >
                      {dropped.orderNo}
                    </Link>{' '}
                    {dropped.reasonLabel}
                  </li>
                ))}
              </ul>
            </details>
          )}
        </div>
      </div>
    </>
  )
}

function Vehicle({
  shipment,
  color,
  open,
  onToggle,
}: {
  shipment: ShipmentView
  color: string
  open: boolean
  onToggle: () => void
}) {
  // Aracı dolduran, iki orandan büyük olanıdır; ayrıntı satır açılınca görünür.
  const load = Math.max(shipment.weightUtilizationPct, shipment.volumeUtilizationPct)
  return (
    <li className="border-b border-line">
      <button
        type="button"
        aria-expanded={open}
        onClick={onToggle}
        className={`-mx-3 flex w-[calc(100%+1.5rem)] flex-col gap-2 rounded-lg px-3 py-3.5 text-left ${open ? 'bg-sign-soft' : 'hover:bg-sign-soft'}`}
      >
        <span className="flex w-full items-center gap-3">
          <span aria-hidden className="h-7 w-1.5 rounded-full" style={{ background: color }} />
          <Plate>{shipment.vehicle.plate}</Plate>
          <span className="ml-auto pt-0.5 text-sm text-muted">
            {shipment.stopCount} durak, {formatNumber(shipment.distanceKm, 0)} km
          </span>
        </span>
        <span className="flex w-full items-center gap-3 pl-4.5 text-sm text-muted">
          <span aria-hidden className="h-1.5 flex-1 overflow-hidden rounded-full bg-line">
            <span className="block h-full rounded-full" style={{ width: `${Math.min(load, 100)}%`, background: color }} />
          </span>
          <span className="pt-0.5">{formatPercent(load)} dolu</span>
        </span>
      </button>
      {open && (
        <div className="pt-3 pb-4 pl-4.5">
          <p className="text-sm text-muted">
            {shipment.vehicle.typeLabel}, {formatNumber(shipment.totalWeightKg, 0)} kg (
            {formatPercent(shipment.weightUtilizationPct)}), {formatNumber(shipment.totalVolumeM3)} m³ (
            {formatPercent(shipment.volumeUtilizationPct)})
          </p>
          <ol aria-label={`${shipment.vehicle.plate} durakları`} className="mt-2 text-sm">
            {shipment.stops.map((stop) => (
              <li key={stop.sequence} className="flex gap-3 py-1">
                <span className="w-6 text-right font-bold" style={{ color }}>
                  {stop.sequence}
                </span>
                <span className="min-w-0 flex-1 truncate">{stop.customerName}</span>
                <span className="text-muted">{stop.district}</span>
              </li>
            ))}
          </ol>
        </div>
      )}
    </li>
  )
}
