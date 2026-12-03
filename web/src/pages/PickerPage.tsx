import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api } from '../api/endpoints.ts'
import type { CompletedTask, PickTaskView } from '../api/types.ts'
import { Button, EmptyState, ErrorMessage, Loading } from '../components/ui.tsx'
import { formatNumber } from '../lib/format.ts'

/**
 * Toplayıcı ekranı (telefon): sıradaki görev büyük puntoyla raf kodu, ürün ve adet; "Toplandı" stoktan düşer ve
 * sıradaki göreve geçer. Sıra sunucudaki optimize edilmiş toplama sırasıdır.
 */
export function PickerPage() {
  const queryClient = useQueryClient()
  const [last, setLast] = useState<CompletedTask | null>(null)
  const tasks = useQuery({ queryKey: ['my-tasks'], queryFn: () => api.myPickTasks(20) })

  const complete = useMutation({
    mutationFn: (task: PickTaskView) => api.completePickTask(task.taskId),
    onSuccess: (result) => {
      setLast(result)
      void queryClient.invalidateQueries({ queryKey: ['my-tasks'] })
      void queryClient.invalidateQueries({ queryKey: ['stock'] })
    },
    // Görev bu arada iptal edildiyse ya da stok yetmiyorsa liste yenilenir; mesaj ekranda kalır.
    onError: () => void queryClient.invalidateQueries({ queryKey: ['my-tasks'] }),
  })

  const current = tasks.data?.tasks[0]
  const upcoming = tasks.data?.tasks.slice(1, 6) ?? []
  const list = current ? tasks.data?.lists.find((l) => l.id === current.pickListId) : undefined

  return (
    <div className="mx-auto flex max-w-md flex-col gap-4">
      {tasks.isPending && <Loading label="Görevler yükleniyor…" />}
      {tasks.isError && <ErrorMessage error={tasks.error} />}
      {last && (
        <p role="status" className="rounded-md bg-emerald-50 px-3 py-2 text-sm text-emerald-800">
          ✓ {last.task.locationCode} · {last.task.productName} × {last.task.quantity} toplandı
          {last.orderStatus === 'PICKED' ? ` — ${last.task.orderNo} hazır.` : '.'}
        </p>
      )}
      {complete.isError && <ErrorMessage error={complete.error} />}
      {tasks.data && !current && <EmptyState>Bekleyen görevin yok. Yeni liste atandığında burada görünür.</EmptyState>}
      {current && (
        <section aria-label="Sıradaki görev" className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          <p className="text-xs font-medium tracking-wide text-slate-500 uppercase">
            Sıradaki görev · {current.sequence}. adım
          </p>
          <p className="mt-2 font-mono text-5xl font-bold tracking-tight text-slate-900" aria-label="Raf">
            {current.locationCode}
          </p>
          <p className="mt-3 text-xl font-semibold text-slate-900">{current.productName}</p>
          <p className="text-sm text-slate-500">{current.sku}</p>
          <p className="mt-3 text-4xl font-bold text-blue-700" aria-label="Adet">
            {current.quantity} adet
          </p>
          <p className="mt-1 text-sm text-slate-600">Sipariş {current.orderNo}</p>
          <Button
            variant="success"
            className="mt-5 w-full py-4 text-lg"
            disabled={complete.isPending}
            onClick={() => complete.mutate(current)}
          >
            {complete.isPending ? 'Kaydediliyor…' : 'Toplandı'}
          </Button>
        </section>
      )}
      {list && (
        <section aria-label="Liste ilerlemesi" className="rounded-lg border border-slate-200 bg-white p-3 text-sm">
          <div className="flex justify-between">
            <span className="font-medium">
              Liste #{list.id} · {list.vehiclePlate}
            </span>
            <span>
              {list.doneCount}/{list.taskCount}
            </span>
          </div>
          <div className="mt-2 h-2 overflow-hidden rounded-full bg-slate-100">
            <div
              className="h-full bg-emerald-500"
              style={{ width: `${list.taskCount === 0 ? 0 : (list.doneCount / list.taskCount) * 100}%` }}
            />
          </div>
          <p className="mt-2 text-xs text-slate-500">
            Toplam bekleyen görev: {tasks.data?.totalTodo} · yürüme mesafesi {formatNumber(list.walkingDistanceM, 0)} m
          </p>
        </section>
      )}
      {upcoming.length > 0 && (
        <section aria-label="Sonraki görevler">
          <h2 className="mb-1 text-sm font-semibold text-slate-700">Sonra</h2>
          <ol className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white text-sm">
            {upcoming.map((task) => (
              <li key={task.taskId} className="flex items-center justify-between px-3 py-2">
                <span className="font-mono font-semibold">{task.locationCode}</span>
                <span className="mx-2 flex-1 truncate text-slate-700">{task.productName}</span>
                <span className="font-medium">× {task.quantity}</span>
              </li>
            ))}
          </ol>
        </section>
      )}
    </div>
  )
}
