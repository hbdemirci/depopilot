import { sessionStore } from '../auth/session.ts'

/** Sunucunun Türkçe ProblemDetail yanıtından üretilen hata. */
export class ApiError extends Error {
  readonly status: number
  readonly title: string

  constructor(status: number, title: string, detail: string) {
    super(detail)
    this.name = 'ApiError'
    this.status = status
    this.title = title
  }
}

export type QueryValue = string | number | boolean | null | undefined

export interface RequestOptions {
  method?: 'GET' | 'POST'
  query?: Record<string, QueryValue>
  body?: unknown
  signal?: AbortSignal
  /** Giriş isteği gibi token'sız çağrılar için. */
  anonymous?: boolean
}

export function buildUrl(path: string, query?: Record<string, QueryValue>): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, String(value))
    }
  }
  const search = params.toString()
  return search ? `${path}?${search}` : path
}

const FALLBACK_MESSAGES: Record<number, string> = {
  401: 'Oturumunuzun süresi doldu; lütfen yeniden giriş yapın.',
  403: 'Bu işlem için yetkiniz yok.',
  404: 'Kayıt bulunamadı.',
  409: 'Kayıt bu arada değişti; sayfayı yenileyip tekrar deneyin.',
  502: 'Servise şu anda ulaşılamıyor.',
  503: 'Servis şu anda kullanılamıyor.',
}

async function toError(response: Response): Promise<ApiError> {
  let title = response.statusText || 'Hata'
  let detail = FALLBACK_MESSAGES[response.status] ?? `İstek başarısız oldu (${response.status}).`
  try {
    const problem = (await response.json()) as { title?: string; detail?: string }
    if (problem.title) title = problem.title
    if (problem.detail) detail = problem.detail
  } catch {
    // Gövde JSON değil (ör. proxy hatası); varsayılan mesaj kalır.
  }
  return new ApiError(response.status, title, detail)
}

/** Tipli JSON isteği. 401'de oturum kapanır ve giriş sayfasına dönülür (AuthProvider dinler). */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const token = options.anonymous ? null : sessionStore.token()
  if (token) headers.Authorization = `Bearer ${token}`
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(buildUrl(path, options.query), {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error
    throw new ApiError(0, 'Bağlantı hatası', 'Sunucuya ulaşılamadı; bağlantınızı kontrol edin.')
  }

  if (!response.ok) {
    const error = await toError(response)
    if (response.status === 401 && token) sessionStore.clear()
    throw error
  }
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}
