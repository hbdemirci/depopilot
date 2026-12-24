import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination } from '../components/ui.tsx'
import { formatDay, formatNumber } from '../lib/format.ts'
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
      <PageHeader title="Planlar" />
      {plans.isPending && <Loading />}
      {plans.isError && <ErrorMessage error={plans.error} />}
      {plans.data && plans.data.items.length === 0 && (
        <EmptyState>Henüz plan yok. Sohbette "Yarın teslim edilecek İzmir siparişlerini planla" yazın.</EmptyState>
      )}
      {plans.data && plans.data.items.length > 0 && (
        <>
          <ul className="border-t border-line">
            {plans.data.items.map((plan) => (
              <li key={plan.id} className="border-b border-line">
                <Link
                  to={`/plans/${plan.id}`}
                  className="-mx-3 grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-6 gap-y-1 rounded-lg px-3 py-4 hover:bg-sign-soft sm:grid-cols-[minmax(0,1fr)_7rem_7rem_8rem]"
                >
                  <span className="min-w-0">
                    <span className="block truncate text-lg font-bold">{plan.cities.join(', ')}</span>
                    <span className="text-sm text-muted">
                      Teslim {formatDay(plan.deliveryDate)}, plan #{plan.id}
                    </span>
                  </span>
                  <Figure value={formatNumber(plan.vehicleCount, 0)} unit="araç" />
                  <Figure value={formatNumber(plan.totalKm, 0)} unit="km" />
                  <span className="col-start-2 row-start-1 text-sm sm:col-start-auto sm:row-start-auto">
                    <Badge tone={statusTone(plan.status)}>{plan.statusLabel}</Badge>
                  </span>
                </Link>
              </li>
            ))}
          </ul>
          <Pagination
            page={plans.data.page}
            totalPages={plans.data.totalPages}
            onPage={(next) => setParams({ page: String(next) })}
          />
        </>
      )}
    </>
  )
}

function Figure({ value, unit }: { value: string; unit: string }) {
  return (
    <span className="hidden text-sm text-muted sm:block">
      <span className="text-xl font-bold text-ink">{value}</span> {unit}
    </span>
  )
}
