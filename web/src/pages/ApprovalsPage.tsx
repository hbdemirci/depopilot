import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import { ApprovalSummary } from '../components/ApprovalSummary.tsx'
import { Card, EmptyState, ErrorMessage, Field, Loading, PageHeader, Pagination, inputClass } from '../components/ui.tsx'

const STATUSES = [
  ['PENDING', 'Onay bekliyor'],
  ['APPROVED', 'Onaylandı'],
  ['REJECTED', 'Reddedildi'],
  ['EXPIRED', 'Süresi doldu'],
  ['', 'Tümü'],
] as const

const TYPES = [
  ['', 'Tümü'],
  ['APPROVE_PLAN', 'Plan onayı'],
  ['STOCK_ADJUSTMENT', 'Stok düzeltme'],
  ['CANCEL_ORDER', 'Sipariş iptali'],
] as const

export function ApprovalsPage() {
  const [params, setParams] = useSearchParams()
  const status = params.get('status') ?? 'PENDING'
  const type = params.get('type') ?? ''
  const page = Number(params.get('page') ?? 0)
  const approvals = useQuery({
    queryKey: ['approvals', { status, type, page }],
    queryFn: () => api.approvals({ status, type, page, size: 20 }),
    placeholderData: keepPreviousData,
  })

  const update = (key: string, value: string) => {
    const next = new URLSearchParams(params)
    if (key !== 'page') next.delete('page')
    next.set(key, value)
    setParams(next)
  }

  return (
    <>
      <PageHeader title="Onaylar">
        <div className="flex flex-wrap gap-3">
          <Field label="Durum">
            <select className={inputClass} value={status} onChange={(e) => update('status', e.target.value)}>
              {STATUSES.map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Tür">
            <select className={inputClass} value={type} onChange={(e) => update('type', e.target.value)}>
              {TYPES.map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </Field>
        </div>
      </PageHeader>
      {approvals.isPending && <Loading />}
      {approvals.isError && <ErrorMessage error={approvals.error} />}
      {approvals.data && approvals.data.items.length === 0 && (
        <EmptyState>{status === 'PENDING' ? 'Bekleyen onay yok.' : 'Kayıt yok.'}</EmptyState>
      )}
      {approvals.data && approvals.data.items.length > 0 && (
        <>
          <ul className="grid gap-3 md:grid-cols-2">
            {approvals.data.items.map((approval) => (
              <li key={approval.id}>
                <Card className="h-full">
                  <ApprovalSummary approval={approval} />
                </Card>
              </li>
            ))}
          </ul>
          <Pagination
            page={approvals.data.page}
            totalPages={approvals.data.totalPages}
            totalItems={approvals.data.totalItems}
            onPage={(next) => update('page', String(next))}
          />
        </>
      )}
    </>
  )
}
