import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { formatDate, formatNumber } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'

export function PlansPage() {
  const [params, setParams] = useSearchParams()
  const page = Number(params.get('page') ?? 0)
  const plans = useQuery({
    queryKey: ['plans', { page }],
    queryFn: () => api.plans({ page, size: 20 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Sevkiyat planları" />
      {plans.isPending && <Loading />}
      {plans.isError && <ErrorMessage error={plans.error} />}
      {plans.data && plans.data.items.length === 0 && (
        <EmptyState>Henüz plan yok. Sohbette "Yarın teslim edilecek İzmir siparişlerini planla" deneyin.</EmptyState>
      )}
      {plans.data && plans.data.items.length > 0 && (
        <>
          <Table>
            <thead>
              <tr>
                <Th>Plan</Th>
                <Th>Teslim</Th>
                <Th>Şehirler</Th>
                <Th>Durum</Th>
                <Th className="text-right">Araç</Th>
                <Th className="text-right">Toplam km</Th>
                <Th className="text-right">Dışarıda</Th>
                <Th>Oluşturan</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {plans.data.items.map((plan) => (
                <tr key={plan.id} className="hover:bg-slate-50">
                  <Td>
                    <Link to={`/plans/${plan.id}`} className="font-medium text-blue-700 hover:underline">
                      #{plan.id}
                    </Link>
                  </Td>
                  <Td>{formatDate(plan.deliveryDate)}</Td>
                  <Td>{plan.cities.join(', ')}</Td>
                  <Td>
                    <Badge tone={statusTone(plan.status)}>{plan.statusLabel}</Badge>
                  </Td>
                  <Td className="text-right">{plan.vehicleCount}</Td>
                  <Td className="text-right">{formatNumber(plan.totalKm)}</Td>
                  <Td className="text-right">{plan.droppedOrderCount}</Td>
                  <Td>
                    {plan.createdBy}
                    <span className="block text-xs text-slate-500">{formatDate(plan.createdAt)}</span>
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={plans.data.page}
            totalPages={plans.data.totalPages}
            totalItems={plans.data.totalItems}
            onPage={(next) => setParams({ page: String(next) })}
          />
        </>
      )}
    </>
  )
}
