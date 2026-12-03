import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { formatDate } from '../lib/format.ts'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['username', 'channel', 'action', 'success'] as const
type Key = (typeof KEYS)[number]

const FIELDS: readonly FilterField<Key>[] = [
  { key: 'username', label: 'Kullanıcı', placeholder: 'sevkiyat' },
  {
    key: 'channel',
    label: 'Kanal',
    type: 'select',
    options: [
      ['MCP', 'MCP (asistan)'],
      ['REST', 'REST (web)'],
    ],
  },
  { key: 'action', label: 'İşlem', placeholder: 'propose_shipment_plan' },
  {
    key: 'success',
    label: 'Sonuç',
    type: 'select',
    options: [
      ['true', 'Başarılı'],
      ['false', 'Hatalı / reddedildi'],
    ],
  },
]

/** Denetim kaydı (yalnızca müdür): her MCP tool çağrısı ve REST'teki değiştirici işlemler. */
export function AuditPage() {
  const { values, page, apply, setPage } = useUrlFilters(KEYS)
  const audit = useQuery({
    queryKey: ['audit', values, page],
    queryFn: () => api.audit({ ...values, page, size: 50 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Denetim kaydı" />
      <FilterBar fields={FIELDS} values={values} onApply={apply} />
      {audit.isPending && <Loading />}
      {audit.isError && <ErrorMessage error={audit.error} />}
      {audit.data && audit.data.items.length === 0 && <EmptyState>Kayıt yok.</EmptyState>}
      {audit.data && audit.data.items.length > 0 && (
        <>
          <Table>
            <thead>
              <tr>
                <Th>Zaman</Th>
                <Th>Kullanıcı</Th>
                <Th>Kanal</Th>
                <Th>İşlem</Th>
                <Th>Argümanlar</Th>
                <Th>Sonuç</Th>
                <Th className="text-right">Süre</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {audit.data.items.map((entry) => (
                <tr key={entry.id} className="hover:bg-slate-50">
                  <Td className="whitespace-nowrap text-slate-600">{formatDate(entry.createdAt)}</Td>
                  <Td>
                    {entry.username}
                    <span className="block text-xs text-slate-500">{entry.roleLabel}</span>
                  </Td>
                  <Td>
                    <Badge tone={entry.channel === 'MCP' ? 'violet' : 'blue'}>{entry.channel}</Badge>
                  </Td>
                  <Td className="font-mono text-xs">{entry.action}</Td>
                  <Td className="max-w-xs font-mono text-xs break-all text-slate-600">
                    {entry.arguments ? JSON.stringify(entry.arguments) : '—'}
                  </Td>
                  <Td>
                    {entry.success ? (
                      <Badge tone="green">Başarılı</Badge>
                    ) : (
                      <>
                        <Badge tone="red">Hatalı</Badge>
                        {entry.errorMessage && (
                          <span className="mt-1 block text-xs text-red-700">{entry.errorMessage}</span>
                        )}
                      </>
                    )}
                  </Td>
                  <Td className="text-right whitespace-nowrap text-slate-600">{entry.durationMs} ms</Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={audit.data.page}
            totalPages={audit.data.totalPages}
            totalItems={audit.data.totalItems}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
