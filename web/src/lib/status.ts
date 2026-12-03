export type Tone = 'neutral' | 'blue' | 'green' | 'amber' | 'red' | 'violet'

/** Durum kodundan rozet rengi (sipariş, plan, onay, görev durumları). */
export function statusTone(status: string): Tone {
  switch (status) {
    case 'PENDING':
    case 'PROPOSED':
    case 'TODO':
      return 'amber'
    case 'APPROVED':
    case 'DELIVERED':
    case 'DONE':
    case 'PICKED':
    case 'COMPLETED':
      return 'green'
    case 'REJECTED':
    case 'CANCELLED':
      return 'red'
    case 'EXPIRED':
      return 'neutral'
    case 'EXPRESS':
      return 'violet'
    default:
      return 'blue'
  }
}
