import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/endpoints.ts'
import type { ApprovalView } from '../api/types.ts'
import { formatDay } from '../lib/format.ts'
import { Button, ErrorMessage, inputClass } from './ui.tsx'

const MAX_REASON = 300

/**
 * Talebin kararı: beklemedeyse Onayla / Reddet (yalnızca müdür; sunucu da REST'te MANAGER ister), karar verildiyse
 * kimin ne dediği. Kayıtlar bu arada değiştiyse sunucu 409 döner ve talep beklemede kalır; mesaj olduğu gibi gösterilir.
 */
export function ApprovalActions({ approval }: { approval: ApprovalView }) {
  const queryClient = useQueryClient()
  const [rejecting, setRejecting] = useState(false)
  const [reason, setReason] = useState('')

  const onDecided = (decided: ApprovalView) => {
    queryClient.setQueryData(['approval', decided.id], decided)
    void queryClient.invalidateQueries({ queryKey: ['approvals'] })
    void queryClient.invalidateQueries({ queryKey: ['plans'] })
    void queryClient.invalidateQueries({ queryKey: ['plan'] })
    void queryClient.invalidateQueries({ queryKey: ['orders'] })
    void queryClient.invalidateQueries({ queryKey: ['stock'] })
  }

  const approve = useMutation({ mutationFn: () => api.approve(approval.id), onSuccess: onDecided })
  const reject = useMutation({ mutationFn: () => api.reject(approval.id, reason.trim()), onSuccess: onDecided })
  const pending = approve.isPending || reject.isPending
  const error = approve.error ?? reject.error

  if (approval.status !== 'PENDING') {
    if (!approval.decidedBy) return null
    return (
      <p className="max-w-3xl text-sm text-muted">
        <span className="font-semibold text-ink">{approval.decidedBy}</span>, {formatDay(approval.decidedAt)}
        {approval.decisionNote && <>: {approval.decisionNote}</>}
      </p>
    )
  }

  function submitReject(event: FormEvent) {
    event.preventDefault()
    reject.mutate()
  }

  return (
    <div className="flex flex-col gap-2">
      {!rejecting ? (
        <div className="flex flex-wrap gap-2">
          <Button disabled={pending} onClick={() => approve.mutate()}>
            {approve.isPending ? 'Onaylanıyor…' : 'Onayla'}
          </Button>
          <Button variant="secondary" disabled={pending} onClick={() => setRejecting(true)}>
            Reddet
          </Button>
        </div>
      ) : (
        <form onSubmit={submitReject} className="flex max-w-xl flex-col gap-2">
          <label className="flex flex-col gap-1 text-sm font-medium text-muted">
            Red gerekçesi
            <textarea
              className={`${inputClass} py-2`}
              rows={2}
              required
              maxLength={MAX_REASON}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              autoFocus
            />
          </label>
          <div className="flex gap-2">
            <Button type="submit" variant="danger" disabled={pending || reason.trim() === ''}>
              {reject.isPending ? 'Reddediliyor…' : 'Reddet'}
            </Button>
            <Button variant="secondary" disabled={pending} onClick={() => setRejecting(false)}>
              Vazgeç
            </Button>
          </div>
        </form>
      )}
      {error && <ErrorMessage error={error} />}
    </div>
  )
}
