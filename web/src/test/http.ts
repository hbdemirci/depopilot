import { vi } from 'vitest'

export interface RecordedCall {
  method: string
  path: string
  query: URLSearchParams
  headers: Record<string, string>
  body: unknown
}

type Handler = (call: RecordedCall) => { status?: number; body?: unknown }

/**
 * fetch'i "METOT /yol" → yanıt tablosuyla değiştirir (sorgu dizgisi eşleşmeye girmez). Tabloda olmayan istek 404.
 * Yapılan çağrılar sırayla kaydedilir.
 */
export function mockApi(routes: Record<string, Handler | { status?: number; body?: unknown }>) {
  const calls: RecordedCall[] = []
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), 'http://localhost')
    const call: RecordedCall = {
      method: init?.method ?? 'GET',
      path: url.pathname,
      query: url.searchParams,
      headers: (init?.headers ?? {}) as Record<string, string>,
      body: init?.body ? JSON.parse(String(init.body)) : undefined,
    }
    calls.push(call)
    const route = routes[`${call.method} ${call.path}`]
    const result = typeof route === 'function' ? route(call) : route
    if (!result) {
      return new Response(JSON.stringify({ title: 'Bulunamadı', detail: `Test: ${call.method} ${call.path} yok` }), {
        status: 404,
      })
    }
    return new Response(result.body === undefined ? null : JSON.stringify(result.body), {
      status: result.status ?? 200,
      headers: { 'Content-Type': 'application/json' },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  return { calls, fetchMock }
}
