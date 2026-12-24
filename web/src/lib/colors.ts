// Araç rotası renkleri (vehicleIndex sırasıyla). Birbirinden ve harita zemininden ayırt edilebilir tonlar.
export const ROUTE_COLORS = [
  '#2563eb', // mavi
  '#dc2626', // kırmızı
  '#16a34a', // yeşil
  '#d97706', // turuncu
  '#7c3aed', // mor
  '#0891b2', // camgöbeği
  '#db2777', // pembe
  '#15201c', // siyah
] as const

export function routeColor(vehicleIndex: number): string {
  return ROUTE_COLORS[vehicleIndex % ROUTE_COLORS.length]
}
