import { Link } from 'react-router'
import type { ApprovalView } from '../api/types.ts'
import { formatDay } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'
import { ApprovalActions } from './ApprovalActions.tsx'
import { Badge } from './ui.tsx'

/** Onay talebi: ne isteniyor, kim istedi ve (beklemedeyse) karar butonları. */
export function ApprovalSummary({ approval }: { approval: ApprovalView }) {
  const planId = approval.type === 'APPROVE_PLAN' ? Number(approval.payload.planId) : null
  return (
    <article aria-label={`Onay talebi #${approval.id}`} className="flex flex-col gap-2.5">
      <div>
        <p className="max-w-3xl font-semibold">{approval.summary}</p>
        <p className="mt-0.5 flex flex-wrap items-center gap-x-3 text-sm text-muted">
          {approval.status !== 'PENDING' && (
            <Badge tone={statusTone(approval.status)}>{approval.statusLabel}</Badge>
          )}
          <span>
            {approval.requestedBy} istedi, {formatDay(approval.createdAt)}
          </span>
          {approval.status === 'PENDING' && <span>Son geçerlilik {formatDay(approval.expiresAt)}</span>}
          {planId !== null && Number.isFinite(planId) && (
            <Link to={`/plans/${planId}`} className="font-semibold text-sign underline underline-offset-3">
              Planı haritada gör
            </Link>
          )}
        </p>
      </div>
      <ApprovalActions approval={approval} />
    </article>
  )
}
