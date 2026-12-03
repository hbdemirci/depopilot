import type { ApprovalView, MyPickTasks, PlanDetail, PlanGeoJson } from '../api/types.ts'

const metrics = (vehicleCount: number, totalKm: number) => ({
  vehicleCount,
  totalKm,
  avgWeightUtilization: 0.82,
  avgVolumeUtilization: 0.64,
  droppedOrderCount: 1,
  solveMs: 900,
})

export const plan: PlanDetail = {
  id: 12,
  status: 'PROPOSED',
  statusLabel: 'Önerildi',
  deliveryDate: '2026-12-04',
  cities: ['İzmir', 'Manisa'],
  createdBy: 'sevkiyat',
  createdAt: '2026-12-03T10:15:00',
  actionId: 7,
  approvedBy: null,
  orderCount: 40,
  stopCount: 35,
  metrics: metrics(4, 512.3),
  baselineMetrics: metrics(5, 626.4),
  comparison: {
    baselineVehicleCount: 5,
    baselineTotalKm: 626.4,
    vehicleCountDiff: -1,
    totalKmDiffPercent: -18.2,
    summary: 'Basit plana göre 1 araç daha az ve %18,2 daha az km.',
  },
  shipments: [],
  droppedOrders: [{ orderId: 99, orderNo: 'SP-10999', reason: 'CAPACITY', reasonLabel: 'Kapasite yetmedi' }],
}

export const geoJson: PlanGeoJson = { type: 'FeatureCollection', planId: 12, features: [] }

export function approval(overrides: Partial<ApprovalView> = {}): ApprovalView {
  return {
    id: 7,
    type: 'APPROVE_PLAN',
    typeLabel: 'Plan onayı',
    status: 'PENDING',
    statusLabel: 'Onay bekliyor',
    summary: 'Sevkiyat planı #12 — İzmir, Manisa, 4 Ara: 4 araç, 40 sipariş',
    payload: { planId: 12 },
    requestedBy: 'sevkiyat',
    requesterRole: 'DISPATCHER',
    requesterRoleLabel: 'Sevkiyat sorumlusu',
    requestedVia: 'MCP',
    createdAt: '2026-12-03T10:15:00',
    expiresAt: '2026-12-04T10:15:00',
    decidedBy: null,
    decidedAt: null,
    decisionNote: null,
    ...overrides,
  }
}

export function myTasks(remaining: number): MyPickTasks {
  const tasks = Array.from({ length: remaining }, (_, i) => ({
    taskId: 100 + i,
    pickListId: 3,
    sequence: 4 - remaining + i + 1,
    locationCode: ['B-07-2', 'C-01-1', 'D-12-4'][i % 3],
    sku: `ELK-10${i}`,
    productName: ['Bluetooth hoparlör', 'USB-C kablo', 'Kulaklık'][i % 3],
    quantity: i + 2,
    orderNo: `SP-1042${i}`,
    status: 'TODO' as const,
    statusLabel: 'Bekliyor',
  }))
  return {
    lists: [
      {
        id: 3,
        shipmentId: 5,
        planId: 12,
        vehiclePlate: '35 DP 101',
        deliveryDate: '2026-12-04',
        picker: 'toplayici1',
        status: 'IN_PROGRESS',
        statusLabel: 'Toplanıyor',
        taskCount: 4,
        doneCount: 4 - remaining,
        remainingCount: remaining,
        walkingDistanceM: 182,
      },
    ],
    tasks,
    totalTodo: remaining,
  }
}
