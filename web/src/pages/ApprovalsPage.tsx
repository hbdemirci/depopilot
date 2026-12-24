import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { api } from '../api/endpoints.ts'
import { ApprovalSummary } from '../components/ApprovalSummary.tsx'
import { EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Segmented } from '../components/ui.tsx'

const TABS = [
  ['PENDING', 'Bekleyen'],
  ['APPROVED', 'Onaylanan'],
  ['REJECTED', 'Reddedilen'],
  ['EXPIRED', 'Süresi dolan'],
] as const

export function ApprovalsPage() {
  const [params, setParams] = useSearchParams()
  const status = params.get('status') ?? 'PENDING'
  const page = Number(params.get('page') ?? 0)
  const approvals = useQuery({
    queryKey: ['approvals', { status, page }],
    queryFn: () => api.approvals({ status, page, size: 20 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Onaylar" />
      <Segmented label="Durum" options={TABS} value={status} onChange={(next) => setParams({ status: next })} />
      {approvals.isPending && <Loading />}
      {approvals.isError && <ErrorMessage error={approvals.error} />}
      {approvals.data && approvals.data.items.length === 0 && (
        <EmptyState>{status === 'PENDING' ? 'Bekleyen onay yok.' : 'Kayıt yok.'}</EmptyState>
      )}
      {approvals.data && approvals.data.items.length > 0 && (
        <>
          <ul>
            {approvals.data.items.map((approval) => (
              <li key={approval.id} className="border-b border-line py-5">
                <ApprovalSummary approval={approval} />
              </li>
            ))}
          </ul>
          <Pagination
            page={approvals.data.page}
            totalPages={approvals.data.totalPages}
            onPage={(next) => setParams({ status, page: String(next) })}
          />
        </>
      )}
    </>
  )
}
