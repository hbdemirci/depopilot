import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { api } from '../api/endpoints.ts'
import type { Attachment, Role } from '../api/types.ts'
import { isStaff } from '../auth/roles.ts'
import { ApprovalActions } from '../components/ApprovalActions.tsx'
import { ApprovalSummary } from '../components/ApprovalSummary.tsx'
import { PlanFigures } from '../components/PlanFigures.tsx'
import { Badge, ErrorMessage, Loading } from '../components/ui.tsx'
import { formatDay } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'

const card = 'rounded-xl border border-line p-4'

/**
 * Asistan yanıtının ekleri: plan kartı (sayılar, onay, haritada göster), diğer onay talepleri ve siparişlere
 * bağlantı. Ürün, araç gibi açılacak sayfası olmayan kayıtlar yanıtın metninde zaten geçer, ayrıca gösterilmez.
 */
export function AttachmentCards({
  attachments,
  role,
  selectedPlanId,
  onShowPlan,
}: {
  attachments: Attachment[]
  role: Role
  selectedPlanId: number | null
  onShowPlan: (planId: number) => void
}) {
  const staff = isStaff(role)
  const plans = staff ? attachments.filter((a) => a.type === 'SHIPMENT_PLAN') : []
  const actions = attachments.filter((a) => a.type === 'PENDING_ACTION')
  const orders = staff ? attachments.filter((a) => a.type === 'ORDER' && a.key) : []
  return (
    <div className="mt-3 flex flex-col gap-3 empty:hidden">
      {plans.map((a) => (
        <PlanCard
          key={`plan-${a.id}`}
          planId={a.id}
          shown={selectedPlanId === a.id}
          isManager={role === 'MANAGER'}
          onShow={() => onShowPlan(a.id)}
        />
      ))}
      {actions.map((a) =>
        role === 'MANAGER' ? (
          <PendingActionCard key={`action-${a.id}`} actionId={a.id} shownPlanIds={plans.map((plan) => plan.id)} />
        ) : (
          <p key={`action-${a.id}`} className="rounded-xl bg-amber-50 px-4 py-3 text-sm text-amber-950">
            Talep #{a.id} müdür onayı bekliyor. Onaylanana kadar hiçbir değişiklik yapılmaz.
          </p>
        ),
      )}
      {orders.length > 0 && (
        <ul aria-label="İlgili siparişler" className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
          {orders.map((a) => (
            <li key={a.id}>
              <Link
                to={`/orders?orderNo=${encodeURIComponent(a.key!)}`}
                className="font-semibold text-sign underline underline-offset-3"
              >
                {a.key}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function PlanCard({
  planId,
  shown,
  isManager,
  onShow,
}: {
  planId: number
  shown: boolean
  isManager: boolean
  onShow: () => void
}) {
  const plan = useQuery({ queryKey: ['plan', planId], queryFn: () => api.plan(planId) })
  const actionId = plan.data?.actionId ?? null
  const approval = useQuery({
    queryKey: ['approval', actionId],
    queryFn: () => api.approval(actionId!),
    enabled: isManager && actionId !== null,
  })
  return (
    <section aria-label={`Sevkiyat planı #${planId}`} className={`${card} flex flex-col gap-3`}>
      {plan.isPending && <Loading label="Plan yükleniyor…" />}
      {plan.isError && <ErrorMessage error={plan.error} />}
      {plan.data && (
        <>
          <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
            <h2 className="font-bold">
              {plan.data.cities.join(', ')}, {formatDay(plan.data.deliveryDate)}
            </h2>
            <span className="text-sm text-muted">
              <Badge tone={statusTone(plan.data.status)}>{plan.data.statusLabel}</Badge>
            </span>
          </div>
          <PlanFigures plan={plan.data} />
          {approval.isError && <ErrorMessage error={approval.error} />}
          {approval.data && (
            <article aria-label={`Onay talebi #${approval.data.id}`}>
              <ApprovalActions approval={approval.data} />
            </article>
          )}
          <div className="flex flex-wrap items-center gap-x-5 text-sm">
            {!shown && (
              <button
                type="button"
                onClick={onShow}
                className="min-h-9 pt-0.5 font-semibold text-sign underline underline-offset-3"
              >
                Haritada göster
              </button>
            )}
            <Link
              to={`/plans/${plan.data.id}`}
              className="inline-flex min-h-9 items-center pt-0.5 font-semibold text-sign underline underline-offset-3"
            >
              Araçlar ve duraklar
            </Link>
          </div>
        </>
      )}
    </section>
  )
}

/** Müdürün kararı. Planı aynı yanıtta kart olarak görünen talep tekrarlanmaz; butonları plan kartındadır. */
function PendingActionCard({ actionId, shownPlanIds }: { actionId: number; shownPlanIds: number[] }) {
  const approval = useQuery({ queryKey: ['approval', actionId], queryFn: () => api.approval(actionId) })
  if (approval.isPending) return shownPlanIds.length > 0 ? null : <Loading label="Onay talebi yükleniyor…" />
  if (approval.isError) return <ErrorMessage error={approval.error} />
  if (approval.data.type === 'APPROVE_PLAN' && shownPlanIds.includes(Number(approval.data.payload.planId))) return null
  return (
    <section className={card}>
      <ApprovalSummary approval={approval.data} />
    </section>
  )
}
