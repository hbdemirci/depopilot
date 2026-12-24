import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api } from '../api/endpoints.ts'
import type { CompletedTask, PickTaskView } from '../api/types.ts'
import { Button, EmptyState, ErrorMessage, Loading, Plate } from '../components/ui.tsx'

/**
 * Toplayıcı ekranı (telefon): sıradaki görevin raf kodu tabela gibi büyük, altında ürün ve adet; "Toplandı" stoktan düşer ve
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
  const upcoming = tasks.data?.tasks.slice(1, 5) ?? []
  const list = current ? tasks.data?.lists.find((l) => l.id === current.pickListId) : undefined

  return (
    <div className="mx-auto flex max-w-md flex-col gap-5">
      <h1 className="sr-only">Görevlerim</h1>
      {tasks.isPending && <Loading label="Görevler yükleniyor…" />}
      {tasks.isError && <ErrorMessage error={tasks.error} />}
      {last && (
        <p role="status" className="rounded-lg bg-sign-soft px-4 pt-3 pb-2.5 text-sm">
          {last.task.locationCode}, {last.task.productName} × {last.task.quantity} toplandı
          {last.orderStatus === 'PICKED' ? `. ${last.task.orderNo} hazır.` : '.'}
        </p>
      )}
      {complete.isError && <ErrorMessage error={complete.error} />}
      {tasks.data && !current && <EmptyState>Bekleyen görevin yok. Yeni liste atandığında burada görünür.</EmptyState>}
      {current && (
        <section aria-label="Sıradaki görev">
          <p className="road-sign px-6 pt-9 pb-6 text-center text-7xl leading-none font-extrabold tracking-tight" aria-label="Raf">
            {current.locationCode}
          </p>
          <div className="flex items-start justify-between gap-4 px-1 pt-5">
            <div className="min-w-0">
              <p className="text-2xl leading-tight font-bold">{current.productName}</p>
              <p className="mt-1 text-muted">Sipariş {current.orderNo}</p>
            </div>
            <p className="shrink-0 text-4xl leading-none font-extrabold" aria-label="Adet">
              {current.quantity} <span className="text-xl font-bold text-muted">adet</span>
            </p>
          </div>
          <Button
            className="mt-6 min-h-16 w-full text-xl"
            disabled={complete.isPending}
            onClick={() => complete.mutate(current)}
          >
            {complete.isPending ? 'Kaydediliyor…' : 'Toplandı'}
          </Button>
        </section>
      )}
      {list && (
        <section aria-label="Liste ilerlemesi" className="flex items-center gap-3 text-sm text-muted">
          <Plate>{list.vehiclePlate}</Plate>
          <span aria-hidden className="h-2 flex-1 overflow-hidden rounded-full bg-line">
            <span
              className="block h-full rounded-full bg-sign"
              style={{ width: `${list.taskCount === 0 ? 0 : (list.doneCount / list.taskCount) * 100}%` }}
            />
          </span>
          <span className="pt-0.5">
            {list.doneCount} / {list.taskCount}
          </span>
        </section>
      )}
      {upcoming.length > 0 && (
        <section aria-label="Sonraki görevler">
          <h2 className="font-bold">Sırada</h2>
          <ol className="mt-1 border-t border-line">
            {upcoming.map((task) => (
              <li key={task.taskId} className="flex items-center gap-3 border-b border-line py-2.5">
                <span className="w-18 font-bold">{task.locationCode}</span>
                <span className="min-w-0 flex-1 truncate">{task.productName}</span>
                <span className="font-semibold">× {task.quantity}</span>
              </li>
            ))}
          </ol>
        </section>
      )}
    </div>
  )
}
