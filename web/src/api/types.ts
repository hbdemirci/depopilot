// Sunucu (server) ve asistan REST sözleşmesinin TypeScript karşılıkları. Java tarafındaki record'larla birebir;
// alan eklenirse burada da güncellenmeli. Tarihler ISO metin (LocalDate: "2026-12-04", LocalDateTime: yerel saat).

export type Role = 'MANAGER' | 'DISPATCHER' | 'PICKER' | 'CUSTOMER'

export interface UserInfo {
  username: string
  fullName: string
  role: Role
  roleLabel: string
  customerId: number | null
}

export interface LoginResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  expiresAt: string
  user: UserInfo
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
  hasMore: boolean
}

// --- Planlar -------------------------------------------------------------------------------------------------

export type PlanStatus = 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'EXPIRED'

export interface PlanSummary {
  id: number
  status: PlanStatus
  statusLabel: string
  deliveryDate: string
  cities: string[]
  vehicleCount: number
  totalKm: number
  droppedOrderCount: number
  createdBy: string
  createdAt: string
}

export interface PlanMetrics {
  vehicleCount: number
  totalKm: number
  avgWeightUtilization: number
  avgVolumeUtilization: number
  droppedOrderCount: number
  solveMs: number
}

export interface Comparison {
  baselineVehicleCount: number
  baselineTotalKm: number
  vehicleCountDiff: number
  totalKmDiffPercent: number | null
  summary: string
}

export interface VehicleInfo {
  id: number
  plate: string
  type: string
  typeLabel: string
  maxWeightKg: number
  maxVolumeM3: number
}

export interface OrderRef {
  id: number
  orderNo: string
}

export interface StopView {
  sequence: number
  customerId: number
  customerName: string
  district: string
  city: string
  lat: number
  lon: number
  orders: OrderRef[]
}

export interface ShipmentView {
  id: number
  vehicle: VehicleInfo
  status: string
  statusLabel: string
  stopCount: number
  orderCount: number
  totalWeightKg: number
  totalVolumeM3: number
  weightUtilizationPct: number
  volumeUtilizationPct: number
  distanceKm: number
  stops: StopView[]
}

export interface DroppedOrderView {
  orderId: number
  orderNo: string
  reason: string
  reasonLabel: string
}

export interface PlanDetail {
  id: number
  status: PlanStatus
  statusLabel: string
  deliveryDate: string
  cities: string[]
  createdBy: string
  createdAt: string
  actionId: number | null
  approvedBy: string | null
  orderCount: number
  stopCount: number
  metrics: PlanMetrics
  baselineMetrics: PlanMetrics
  comparison: Comparison
  shipments: ShipmentView[]
  droppedOrders: DroppedOrderView[]
}

// GET /api/plans/{id}/geojson (RFC 7946, koordinatlar [boylam, enlem]).
export interface DepotProperties {
  kind: 'DEPOT'
  name: string
}

export interface RouteProperties {
  kind: 'ROUTE'
  shipmentId: number
  vehicleIndex: number
  plate: string
  vehicleType: string
  stopCount: number
  orderCount: number
  distanceKm: number
  weightUtilizationPct: number
  volumeUtilizationPct: number
}

export interface StopProperties {
  kind: 'STOP'
  shipmentId: number
  vehicleIndex: number
  plate: string
  sequence: number
  customerName: string
  district: string
  city: string
  orderNos: string[]
}

export type Position = [number, number]

export type PlanFeature =
  | { type: 'Feature'; geometry: { type: 'Point'; coordinates: Position }; properties: DepotProperties }
  | { type: 'Feature'; geometry: { type: 'LineString'; coordinates: Position[] }; properties: RouteProperties }
  | { type: 'Feature'; geometry: { type: 'Point'; coordinates: Position }; properties: StopProperties }

export interface PlanGeoJson {
  type: 'FeatureCollection'
  planId: number
  features: PlanFeature[]
}

// --- Onaylar -------------------------------------------------------------------------------------------------

export type ActionStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED'
export type ActionType = 'APPROVE_PLAN' | 'STOCK_ADJUSTMENT' | 'CANCEL_ORDER'

export interface ApprovalView {
  id: number
  type: ActionType
  typeLabel: string
  status: ActionStatus
  statusLabel: string
  summary: string
  payload: Record<string, unknown>
  requestedBy: string
  requesterRole: Role
  requesterRoleLabel: string
  requestedVia: 'MCP' | 'REST'
  createdAt: string
  expiresAt: string
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
}

// --- Audit ---------------------------------------------------------------------------------------------------

export interface AuditEntry {
  id: number
  createdAt: string
  username: string
  role: Role
  roleLabel: string
  channel: 'MCP' | 'REST'
  action: string
  arguments: Record<string, unknown> | null
  success: boolean
  errorMessage: string | null
  durationMs: number
}

// --- Siparişler ----------------------------------------------------------------------------------------------

export type OrderStatus =
  | 'NEW'
  | 'PLANNED'
  | 'PICKING'
  | 'PICKED'
  | 'LOADED'
  | 'IN_TRANSIT'
  | 'DELIVERED'
  | 'CANCELLED'

export type OrderPriority = 'NORMAL' | 'EXPRESS'

export interface OrderSummary {
  id: number
  orderNo: string
  status: OrderStatus
  statusLabel: string
  priority: OrderPriority
  priorityLabel: string
  dueDate: string
  createdAt: string
  customerId: number
  customerName: string
  city: string
  district: string
}

// --- Stok ----------------------------------------------------------------------------------------------------

export type ProductCategory = 'ELECTRONICS' | 'HOME_LIVING' | 'COSMETICS' | 'STATIONERY' | 'SPORTS'

export interface StockEntryView {
  id: number
  sku: string
  productName: string
  category: ProductCategory
  categoryLabel: string
  locationCode: string
  quantity: number
}

// --- Toplama -------------------------------------------------------------------------------------------------

export interface PickListSummary {
  id: number
  shipmentId: number
  planId: number
  vehiclePlate: string
  deliveryDate: string
  picker: string
  status: string
  statusLabel: string
  taskCount: number
  doneCount: number
  remainingCount: number
  walkingDistanceM: number
}

export interface PickTaskView {
  taskId: number
  pickListId: number
  sequence: number
  locationCode: string
  sku: string
  productName: string
  quantity: number
  orderNo: string
  status: 'TODO' | 'DONE' | 'CANCELLED'
  statusLabel: string
}

export interface MyPickTasks {
  lists: PickListSummary[]
  tasks: PickTaskView[]
  totalTodo: number
}

export interface CompletedTask {
  task: PickTaskView
  orderId: number
  orderStatus: OrderStatus
  list: PickListSummary
  next: PickTaskView | null
  remainingTodo: number
}

// --- Sohbet (asistan) ----------------------------------------------------------------------------------------

export type AttachmentType = 'SHIPMENT_PLAN' | 'PENDING_ACTION' | 'ORDER' | 'PRODUCT' | 'VEHICLE' | 'PICK_LIST'

export interface Attachment {
  type: AttachmentType
  id: number
  key?: string
}

export interface ChatReply {
  conversationId: string
  reply: string
  attachments: Attachment[]
}
