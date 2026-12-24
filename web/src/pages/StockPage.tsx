import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['q', 'category', 'locationCode', 'aisle'] as const
type Key = (typeof KEYS)[number]

const FIELDS: readonly FilterField<Key>[] = [
  { key: 'q', label: 'Ürün adı ya da kodu', placeholder: 'hoparlör' },
  {
    key: 'category',
    label: 'Kategori',
    type: 'select',
    options: [
      ['ELECTRONICS', 'Elektronik'],
      ['HOME_LIVING', 'Ev & Yaşam'],
      ['COSMETICS', 'Kozmetik'],
      ['STATIONERY', 'Kırtasiye'],
      ['SPORTS', 'Spor'],
    ],
  },
]

const MORE: readonly FilterField<Key>[] = [
  { key: 'locationCode', label: 'Raf kodu', placeholder: 'B-07-2' },
  { key: 'aisle', label: 'Koridor', placeholder: 'B' },
]

export function StockPage() {
  const { values, page, apply, setPage } = useUrlFilters(KEYS)
  const stock = useQuery({
    queryKey: ['stock', values, page],
    queryFn: () => api.stock({ ...values, page, size: 25 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Stok" />
      <FilterBar fields={FIELDS} more={MORE} values={values} onApply={apply} />
      {stock.isPending && <Loading />}
      {stock.isError && <ErrorMessage error={stock.error} />}
      {stock.data && stock.data.items.length === 0 && <EmptyState>Filtreye uyan stok kaydı yok.</EmptyState>}
      {stock.data && stock.data.items.length > 0 && (
        <>
          <Table>
            <thead>
              <tr>
                <Th>Ürün</Th>
                <Th>Raf</Th>
                <Th className="text-right">Adet</Th>
              </tr>
            </thead>
            <tbody>
              {stock.data.items.map((entry) => (
                <tr key={entry.id}>
                  <Td>
                    <span className="font-semibold">{entry.productName}</span>
                    <span className="block text-muted">{entry.sku}</span>
                  </Td>
                  <Td className="font-bold whitespace-nowrap">{entry.locationCode}</Td>
                  <Td className="text-right text-base font-bold">
                    {entry.quantity === 0 ? <span className="text-red-700">Tükendi</span> : entry.quantity}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={stock.data.page}
            totalPages={stock.data.totalPages}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
