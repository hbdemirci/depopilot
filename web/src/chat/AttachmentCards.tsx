import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { api } from '../api/endpoints.ts'
import type { Attachment, Role } from '../api/types.ts'
import { isStaff } from '../auth/roles.ts'
import { ApprovalSummary } from '../components/ApprovalSummary.tsx'
import { PlanMetricsCard } from '../components/PlanMetricsCard.tsx'
import { Badge, Button, ErrorMessage, Loading } from '../components/ui.tsx'
import { formatDate } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'

const REF_LABELS: Record<string, string> = {
  ORDER: 'Sipariş',
  PRODUCT: 'Ürün',
  VEHICLE: 'Araç',
  PICK_LIST: 'Toplama listesi',
}

/** Asistan yanıtının ekleri: plan kartı (metrikler, haritada göster), onay kartı ve kayıt etiketleri. */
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
  const plans = attachments.filter((a) => a.type === 'SHIPMENT_PLAN')
  const actions = attachments.filter((a) => a.type === 'PENDING_ACTION')
  const refs = attachments.filter((a) => a.type !== 'SHIPMENT_PLAN' && a.type !== 'PENDING_ACTION')
  return (
    <div className="mt-2 flex flex-col gap-2">
      {plans.map((a) => (
        <PlanAttachmentCard
          key={`plan-${a.id}`}
          planId={a.id}
          shown={selectedPlanId === a.id}
          canView={isStaff(role)}
          onShow={() => onShowPlan(a.id)}
        />
      ))}
      {actions.map((a) => (
        <PendingActionCard key={`action-${a.id}`} actionId={a.id} isManager={role === 'MANAGER'} />
      ))}
      {refs.length > 0 && (
        <ul aria-label="İlgili kayıtlar" className="flex flex-wrap gap-1.5">
          {refs.map((a) => (
            <li key={`${a.type}-${a.id}`}>
              <RefChip attachment={a} linkOrders={isStaff(role)} />
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function RefChip({ attachment, linkOrders }: { attachment: Attachment; linkOrders: boolean }) {
  const label = `${REF_LABELS[attachment.type] ?? attachment.type} ${attachment.key ?? '#' + attachment.id}`
  const className = 'inline-block rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs text-slate-700'
  if (attachment.type === 'ORDER' && attachment.key && linkOrders) {
    return (
      <Link to={`/orders?orderNo=${encodeURIComponent(attachment.key)}`} className={`${className} hover:bg-slate-50`}>
        {label}
      </Link>
    )
  }
  return <span className={className}>{label}</span>
}

function PlanAttachmentCard({
  planId,
  shown,
  canView,
  onShow,
}: {
  planId: number
  shown: boolean
  canView: boolean
  onShow: () => void
}) {
  const plan = useQuery({ queryKey: ['plan', planId], queryFn: () => api.plan(planId), enabled: canView })
  if (!canView) return null
  return (
    <section aria-label={`Sevkiyat planı #${planId}`} className="rounded-lg border border-blue-200 bg-blue-50/40 p-3">
      {plan.isPending && <Loading label="Plan yükleniyor…" />}
      {plan.isError && <ErrorMessage error={plan.error} />}
      {plan.data && (
        <>
          <div className="mb-2 flex flex-wrap items-center gap-2">
            <span className="text-sm font-semibold">
              Plan #{plan.data.id} · {plan.data.cities.join(', ')} · {formatDate(plan.data.deliveryDate)}
            </span>
            <Badge tone={statusTone(plan.data.status)}>{plan.data.statusLabel}</Badge>
          </div>
          <PlanMetricsCard plan={plan.data} compact />
          <div className="mt-2 flex gap-2">
            <Button variant={shown ? 'secondary' : 'primary'} disabled={shown} onClick={onShow}>
              {shown ? 'Haritada gösteriliyor' : 'Haritada göster'}
            </Button>
            <Link
              to={`/plans/${plan.data.id}`}
              className="inline-flex items-center rounded-md px-3 py-1.5 text-sm text-blue-700 hover:underline"
            >
              Ayrıntı
            </Link>
          </div>
        </>
      )}
    </section>
  )
}

function PendingActionCard({ actionId, isManager }: { actionId: number; isManager: boolean }) {
  const approval = useQuery({
    queryKey: ['approval', actionId],
    queryFn: () => api.approval(actionId),
    enabled: isManager,
  })
  if (!isManager) {
    return (
      <section
        aria-label={`Onay talebi #${actionId}`}
        className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-sm text-amber-900"
      >
        Talep #{actionId} müdür onayı bekliyor. Onaylanana kadar hiçbir değişiklik yapılmaz.
      </section>
    )
  }
  return (
    <section className="rounded-lg border border-amber-200 bg-amber-50/60 p-3">
      {approval.isPending && <Loading label="Onay talebi yükleniyor…" />}
      {approval.isError && <ErrorMessage error={approval.error} />}
      {approval.data && <ApprovalSummary approval={approval.data} />}
    </section>
  )
}
