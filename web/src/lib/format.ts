// Türkçe biçimlendirme. Sunucudaki LocalDate/LocalDateTime değerleri saat dilimsizdir (Europe/Istanbul);
// tarayıcının saat dilimine çevrilmeden, metinden okunarak gösterilir.

const MONTHS = ['Oca', 'Şub', 'Mar', 'Nis', 'May', 'Haz', 'Tem', 'Ağu', 'Eyl', 'Eki', 'Kas', 'Ara']

const DATE_TIME = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2}))?/

/** "2026-12-04" → "4 Ara 2026"; "2026-12-04T09:30:00" → "4 Ara 2026 09:30". */
export function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  const match = DATE_TIME.exec(value)
  if (!match) return value
  const [, year, month, day, hour, minute] = match
  const date = `${Number(day)} ${MONTHS[Number(month) - 1]} ${year}`
  return hour ? `${date} ${hour}:${minute}` : date
}

/** Kısa tarih: içinde bulunulan yıl yazılmaz. "2026-12-04T09:30" → "4 Ara 09:30". */
export function formatDay(value: string | null | undefined): string {
  return formatDate(value).replace(` ${new Date().getFullYear()}`, '')
}

const numberFormats = new Map<number, Intl.NumberFormat>()

export function formatNumber(value: number, fractionDigits = 1): string {
  let format = numberFormats.get(fractionDigits)
  if (!format) {
    format = new Intl.NumberFormat('tr-TR', { maximumFractionDigits: fractionDigits })
    numberFormats.set(fractionDigits, format)
  }
  return format.format(value)
}

/** Yüzde değeri (0..100) → "%82". */
export function formatPercent(percent: number): string {
  return `%${formatNumber(percent, 0)}`
}
