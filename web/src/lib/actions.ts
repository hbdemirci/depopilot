// Denetim kaydındaki işlem kodlarının (MCP tool adları ve REST işlemleri) okunur karşılıkları.
const LABELS: Record<string, string> = {
  propose_shipment_plan: 'Sevkiyat planı önerisi',
  get_plan: 'Plan sorgusu',
  get_daily_summary: 'Günün özeti',
  search_orders: 'Sipariş araması',
  get_order_status: 'Sipariş durumu sorgusu',
  request_order_cancellation: 'Sipariş iptal talebi',
  find_product: 'Ürün araması',
  list_low_stock: 'Azalan stok sorgusu',
  request_stock_adjustment: 'Stok düzeltme talebi',
  list_vehicles: 'Araç sorgusu',
  get_my_pick_tasks: 'Toplama görevleri sorgusu',
  complete_pick_task: 'Toplama görevi tamamlama',
  'POST /api/approvals/{id}/approve': 'Talep onayı',
  'POST /api/approvals/{id}/reject': 'Talep reddi',
  'POST /api/picking/tasks/{id}/complete': 'Toplama görevi tamamlama',
}

/** Bilinmeyen işlem (ör. yeni eklenen tool) koduyla gösterilir. */
export function actionLabel(action: string): string {
  return LABELS[action] ?? action
}
