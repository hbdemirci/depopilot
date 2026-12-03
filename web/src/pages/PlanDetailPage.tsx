import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import { useCurrentUser } from '../auth/useSession.ts'
import { ApprovalSummary } from '../components/ApprovalSummary.tsx'
import { LazyPlanMap } from '../components/LazyPlanMap.tsx'
import { PlanMetricsCard } from '../components/PlanMetricsCard.tsx'
import { Badge, Card, ErrorMessage, Loading, PageHeader, Table, Td, Th } from '../components/ui.tsx'
import { routeColor } from '../lib/colors.ts'
import { formatDate, formatNumber, formatPercent } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'

export function PlanDetailPage() {
  const user = useCurrentUser()
  const id = Number(useParams().id)
  const valid = Number.isInteger(id) && id > 0
  const plan = useQuery({ queryKey: ['plan', id], queryFn: () => api.plan(id), enabled: valid })
  const geoJson = useQuery({ queryKey: ['plan-geojson', id], queryFn: () => api.planGeoJson(id), enabled: valid })
  const actionId = plan.data?.actionId ?? null
  const approval = useQuery({
    queryKey: ['approval', actionId],
    queryFn: () => api.approval(actionId!),
    enabled: actionId !== null && user.role === 'MANAGER',
  })

  if (!valid) return <ErrorMessage error={new Error('Geçersiz plan numarası.')} />

  return (
    <>
      <Link to="/plans" className="text-sm text-blue-700 hover:underline">
        ← Planlar
      </Link>
      {plan.isPending && <Loading />}
      {plan.isError && <ErrorMessage error={plan.error} />}
      {plan.data && (
        <>
          <PageHeader title={`Plan #${plan.data.id} · ${plan.data.cities.join(', ')}`}>
            <div className="flex flex-wrap items-center gap-2 text-sm text-slate-600">
              <Badge tone={statusTone(plan.data.status)}>{plan.data.statusLabel}</Badge>
              Teslim {formatDate(plan.data.deliveryDate)} · {plan.data.createdBy} · {formatDate(plan.data.createdAt)}
              {plan.data.approvedBy && <> · onaylayan {plan.data.approvedBy}</>}
            </div>
          </PageHeader>
          <div className="grid gap-4 lg:grid-cols-[2fr_3fr]">
            <div className="flex flex-col gap-4">
              <PlanMetricsCard plan={plan.data} compact />
              {approval.data && (
                <Card>
                  <ApprovalSummary approval={approval.data} />
                </Card>
              )}
              {approval.isError && <ErrorMessage error={approval.error} />}
            </div>
            <div className="h-[28rem]">
              {geoJson.isPending && <Loading label="Harita yükleniyor…" />}
              {geoJson.isError && <ErrorMessage error={geoJson.error} />}
              {geoJson.data && <LazyPlanMap geoJson={geoJson.data} className="h-full" />}
            </div>
          </div>
          <h2 className="mt-6 mb-2 text-base font-semibold">Seferler</h2>
          <Table>
            <thead>
              <tr>
                <Th>Araç</Th>
                <Th className="text-right">Durak</Th>
                <Th className="text-right">Sipariş</Th>
                <Th className="text-right">Mesafe</Th>
                <Th className="text-right">Ağırlık</Th>
                <Th className="text-right">Hacim</Th>
                <Th>Duraklar (sırayla)</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {plan.data.shipments.map((shipment, index) => (
                <tr key={shipment.id}>
                  <Td>
                    <span className="flex items-center gap-2">
                      <span className="inline-block h-2 w-5 rounded-full" style={{ background: routeColor(index) }} />
                      <span className="font-medium">{shipment.vehicle.plate}</span>
                    </span>
                    <span className="text-xs text-slate-500">{shipment.vehicle.typeLabel}</span>
                  </Td>
                  <Td className="text-right">{shipment.stopCount}</Td>
                  <Td className="text-right">{shipment.orderCount}</Td>
                  <Td className="text-right">{formatNumber(shipment.distanceKm)} km</Td>
                  <Td className="text-right">
                    {formatNumber(shipment.totalWeightKg, 0)} kg
                    <span className="block text-xs text-slate-500">{formatPercent(shipment.weightUtilizationPct)}</span>
                  </Td>
                  <Td className="text-right">
                    {formatNumber(shipment.totalVolumeM3, 2)} m³
                    <span className="block text-xs text-slate-500">{formatPercent(shipment.volumeUtilizationPct)}</span>
                  </Td>
                  <Td className="text-xs text-slate-600">
                    {shipment.stops.map((stop) => `${stop.sequence}. ${stop.customerName} (${stop.district})`).join(' → ')}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          {plan.data.droppedOrders.length > 0 && (
            <>
              <h2 className="mt-6 mb-2 text-base font-semibold">Plana alınamayan siparişler</h2>
              <ul className="flex flex-col gap-1 text-sm">
                {plan.data.droppedOrders.map((dropped) => (
                  <li key={dropped.orderId}>
                    <span className="font-medium">{dropped.orderNo}</span> — {dropped.reasonLabel}
                  </li>
                ))}
              </ul>
            </>
          )}
        </>
      )}
    </>
  )
}
