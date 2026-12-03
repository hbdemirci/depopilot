import { useSearchParams } from 'react-router'

/** Filtre ve sayfa durumunu adres çubuğunda tutar (paylaşılabilir bağlantı, geri tuşu çalışır). */
export function useUrlFilters<K extends string>(keys: readonly K[]) {
  const [params, setParams] = useSearchParams()
  const values = Object.fromEntries(keys.map((key) => [key, params.get(key) ?? ''])) as Record<K, string>
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)

  function apply(next: Record<K, string>) {
    const search = new URLSearchParams()
    for (const key of keys) {
      const value = next[key].trim()
      if (value) search.set(key, value)
    }
    setParams(search)
  }

  function setPage(nextPage: number) {
    const search = new URLSearchParams(params)
    search.set('page', String(nextPage))
    setParams(search)
  }

  return { values, page, apply, setPage }
}
