import { Link } from 'react-router'
import type { ApprovalView } from '../api/types.ts'
import { formatDate } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'
import { ApprovalActions } from './ApprovalActions.tsx'
import { Badge } from './ui.tsx'

/** Onay talebinin özeti, durumu ve (beklemedeyse) karar butonları. */
export function ApprovalSummary({ approval }: { approval: ApprovalView }) {
  const planId = approval.type === 'APPROVE_PLAN' ? Number(approval.payload.planId) : null
  return (
    <article aria-label={`Onay talebi #${approval.id}`}>
      <div className="flex flex-wrap items-center gap-2">
        <Badge tone="violet">{approval.typeLabel}</Badge>
        <Badge tone={statusTone(approval.status)}>{approval.statusLabel}</Badge>
        <span className="text-xs text-slate-500">#{approval.id}</span>
      </div>
      <p className="mt-2 text-sm font-medium text-slate-900">{approval.summary}</p>
      <p className="mt-1 text-xs text-slate-500">
        {approval.requestedBy} ({approval.requesterRoleLabel}) · {approval.requestedVia === 'MCP' ? 'asistan' : 'web'}{' '}
        · {formatDate(approval.createdAt)}
        {approval.status === 'PENDING' && <> · son geçerlilik {formatDate(approval.expiresAt)}</>}
      </p>
      {approval.decidedBy && (
        <p className="mt-2 rounded-md bg-slate-50 px-2 py-1.5 text-sm text-slate-700">
          <span className="font-medium">{approval.decidedBy}</span> · {formatDate(approval.decidedAt)}
          {approval.decisionNote && <> — {approval.decisionNote}</>}
        </p>
      )}
      {planId !== null && Number.isFinite(planId) && (
        <Link to={`/plans/${planId}`} className="mt-2 inline-block text-sm text-blue-700 hover:underline">
          Plan #{planId} ayrıntısı ve haritası
        </Link>
      )}
      <ApprovalActions approval={approval} />
    </article>
  )
}
