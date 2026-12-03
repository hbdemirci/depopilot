import { request } from './client.ts'
import type {
  ApprovalView,
  AuditEntry,
  ChatReply,
  CompletedTask,
  LoginResponse,
  MyPickTasks,
  OrderSummary,
  PageResponse,
  PlanDetail,
  PlanGeoJson,
  PlanSummary,
  StockEntryView,
  UserInfo,
} from './types.ts'

export interface PageQuery {
  page?: number
  size?: number
}

export interface OrderQuery extends PageQuery {
  status?: string
  priority?: string
  city?: string
  district?: string
  dueDate?: string
  orderNo?: string
}

export interface StockQuery extends PageQuery {
  q?: string
  locationCode?: string
  aisle?: string
  category?: string
}

export interface ApprovalQuery extends PageQuery {
  status?: string
  type?: string
}

export interface AuditQuery extends PageQuery {
  username?: string
  channel?: string
  action?: string
  success?: string
}

/** Sunucu (/api/**) ve asistan (/api/chat) uçları; Vite proxy / nginx yönlendirir. */
export const api = {
  login: (username: string, password: string) =>
    request<LoginResponse>('/api/auth/login', {
      method: 'POST',
      body: { username, password },
      anonymous: true,
    }),
  me: () => request<UserInfo>('/api/auth/me'),

  chat: (message: string, conversationId: string | null) =>
    request<ChatReply>('/api/chat', {
      method: 'POST',
      body: conversationId ? { conversationId, message } : { message },
    }),

  plans: (query: PageQuery) => request<PageResponse<PlanSummary>>('/api/plans', { query: { ...query } }),
  plan: (id: number) => request<PlanDetail>(`/api/plans/${id}`),
  planGeoJson: (id: number) => request<PlanGeoJson>(`/api/plans/${id}/geojson`),

  approvals: (query: ApprovalQuery) =>
    request<PageResponse<ApprovalView>>('/api/approvals', { query: { ...query } }),
  approval: (id: number) => request<ApprovalView>(`/api/approvals/${id}`),
  approve: (id: number) => request<ApprovalView>(`/api/approvals/${id}/approve`, { method: 'POST' }),
  reject: (id: number, reason: string) =>
    request<ApprovalView>(`/api/approvals/${id}/reject`, { method: 'POST', body: { reason } }),

  audit: (query: AuditQuery) => request<PageResponse<AuditEntry>>('/api/audit', { query: { ...query } }),
  orders: (query: OrderQuery) => request<PageResponse<OrderSummary>>('/api/orders', { query: { ...query } }),
  stock: (query: StockQuery) => request<PageResponse<StockEntryView>>('/api/stock', { query: { ...query } }),

  myPickTasks: (limit = 20) => request<MyPickTasks>('/api/picking/my-tasks', { query: { limit } }),
  completePickTask: (taskId: number) =>
    request<CompletedTask>(`/api/picking/tasks/${taskId}/complete`, { method: 'POST' }),
}
