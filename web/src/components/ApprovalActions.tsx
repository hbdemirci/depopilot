import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/endpoints.ts'
import type { ApprovalView } from '../api/types.ts'
import { Button, ErrorMessage, inputClass } from './ui.tsx'

const MAX_REASON = 300

/**
 * Bekleyen talep için Onayla / Reddet (yalnızca müdür; sunucu da REST'te MANAGER ister). Kayıtlar bu arada
 * değiştiyse sunucu 409 döner ve talep beklemede kalır; mesaj olduğu gibi gösterilir.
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

  if (approval.status !== 'PENDING') return null

  function submitReject(event: FormEvent) {
    event.preventDefault()
    reject.mutate()
  }

  return (
    <div className="mt-3 flex flex-col gap-2">
      {!rejecting ? (
        <div className="flex flex-wrap gap-2">
          <Button variant="success" disabled={pending} onClick={() => approve.mutate()}>
            {approve.isPending ? 'Onaylanıyor…' : 'Onayla'}
          </Button>
          <Button variant="secondary" disabled={pending} onClick={() => setRejecting(true)}>
            Reddet
          </Button>
        </div>
      ) : (
        <form onSubmit={submitReject} className="flex flex-col gap-2">
          <label className="flex flex-col gap-1 text-xs font-medium text-slate-600">
            Red gerekçesi
            <textarea
              className={inputClass}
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
