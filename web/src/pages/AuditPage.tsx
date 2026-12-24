import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { formatDay } from '../lib/format.ts'
import { actionLabel } from '../lib/actions.ts'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['username', 'success', 'channel', 'action'] as const
type Key = (typeof KEYS)[number]

const FIELDS: readonly FilterField<Key>[] = [
  { key: 'username', label: 'Kullanıcı', placeholder: 'sevkiyat' },
  {
    key: 'success',
    label: 'Sonuç',
    type: 'select',
    options: [
      ['true', 'Başarılı'],
      ['false', 'Hatalı ya da reddedildi'],
    ],
  },
]

const MORE: readonly FilterField<Key>[] = [
  {
    key: 'channel',
    label: 'Kanal',
    type: 'select',
    options: [
      ['MCP', 'Asistan (MCP)'],
      ['REST', 'Web'],
    ],
  },
  { key: 'action', label: 'İşlem kodu', placeholder: 'propose_shipment_plan' },
]

/** Denetim kaydı (yalnızca müdür): her MCP tool çağrısı ve REST'teki değiştirici işlemler. */
export function AuditPage() {
  const { values, page, apply, setPage } = useUrlFilters(KEYS)
  const audit = useQuery({
    queryKey: ['audit', values, page],
    queryFn: () => api.audit({ ...values, page, size: 25 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Denetim kaydı" />
      <FilterBar fields={FIELDS} more={MORE} values={values} onApply={apply} />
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
                <Th>İşlem</Th>
                <Th>Sonuç</Th>
              </tr>
            </thead>
            <tbody>
              {audit.data.items.map((entry) => (
                <tr key={entry.id}>
                  <Td className="whitespace-nowrap text-muted">{formatDay(entry.createdAt)}</Td>
                  <Td>
                    {entry.username}
                    <span className="block text-muted">{entry.roleLabel}</span>
                  </Td>
                  <Td>
                    <details>
                      <summary className="cursor-pointer font-semibold">{actionLabel(entry.action)}</summary>
                      <dl className="mt-2 grid max-w-xl grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-1 text-muted">
                        <dt>Kod</dt>
                        <dd className="break-all text-ink">{entry.action}</dd>
                        <dt>Girdi</dt>
                        <dd className="break-all text-ink">
                          {entry.arguments ? JSON.stringify(entry.arguments) : 'yok'}
                        </dd>
                        <dt>Kanal</dt>
                        <dd className="text-ink">
                          {entry.channel === 'MCP' ? 'Asistan (MCP)' : 'Web'}, {entry.durationMs} ms
                        </dd>
                      </dl>
                    </details>
                  </Td>
                  <Td>
                    <Badge tone={entry.success ? 'green' : 'red'}>{entry.success ? 'Başarılı' : 'Hatalı'}</Badge>
                    {entry.errorMessage && <span className="mt-0.5 block text-red-700">{entry.errorMessage}</span>}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={audit.data.page}
            totalPages={audit.data.totalPages}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
