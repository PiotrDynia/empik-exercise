import { Alert, Button, Center, Group, Loader, Pagination, Select, Stack, Text, Title } from '@mantine/core'
import { getRouteApi, Link } from '@tanstack/react-router'
import { lazy, Suspense, useState } from 'react'
import { useProducts } from '../../api/products'
import { pl } from '../../i18n/pl'
import { formatNumber, pluralize } from '../../lib/format'
import { nextSort, PAGE_SIZES, toApiParams } from './listSearch'
import { ProductFilters } from './ProductFilters'
import { ProductTable } from './ProductTable'
import { currentSelection, filterKey, selectedCount, toBulkSelection, toggleIds, type Selection } from './selection'
import { SelectionBar } from './SelectionBar'
import { errorMessage } from '../../lib/errors'

const route = getRouteApi('/products')

// Opened on demand; it pulls in the form's field components, which the list itself doesn't need.
const BulkChangeModal = lazy(() => import('./BulkChangeModal').then((m) => ({ default: m.BulkChangeModal })))

export function ProductListPage() {
  const search = route.useSearch()
  const navigate = route.useNavigate()
  const products = useProducts(toApiParams(search))
  const data = products.data
  const [rawSelection, setSelection] = useState<Selection>()
  const [bulkOpen, setBulkOpen] = useState(false)
  // A selection made under other filters no longer applies (paging and sorting keep it).
  const selection = currentSelection(rawSelection, search)
  const pageIds = data?.items.map((p) => p.id) ?? []
  const pageFullySelected =
    selection?.mode === 'IDS' && pageIds.length > 0 && pageIds.every((id) => selection.ids.has(id))

  return (
    <Stack>
      <Group justify="space-between" align="baseline">
        <Title order={2}>{pl.products.title}</Title>
        <Group gap="md" align="baseline">
          {data && (
            <Text c="dimmed">
              {pl.products.foundPrefix} {formatNumber(data.total)} {pluralize(data.total, pl.products.found)}
            </Text>
          )}
          <Button component={Link} to="/products/new">
            {pl.product.add}
          </Button>
        </Group>
      </Group>

      <ProductFilters />

      {selection && data && (
        <SelectionBar
          selection={selection}
          total={data.total}
          pageFullySelected={pageFullySelected}
          onSelectAllMatching={() => setSelection({ filterKey: filterKey(search), mode: 'FILTER' })}
          onClear={() => setSelection(undefined)}
          onBulkChange={() => setBulkOpen(true)}
        />
      )}

      {products.isError && !data && (
        <Alert color="red" title={errorMessage(products.error, pl.products.loadError)}>
          <Button variant="light" color="red" onClick={() => products.refetch()}>
            {pl.products.retry}
          </Button>
        </Alert>
      )}

      {products.isPending && (
        <Center py="xl">
          <Loader />
        </Center>
      )}

      {data && data.items.length > 0 && (
        <ProductTable
          items={data.items}
          sort={search.sort}
          onSort={(field) => navigate({ search: (prev) => ({ ...prev, sort: nextSort(prev.sort, field), page: 1 }) })}
          stale={products.isPlaceholderData}
          selected={{
            all: selection?.mode === 'FILTER',
            ids: selection?.mode === 'IDS' ? selection.ids : new Set(),
          }}
          onSelect={(ids, checked) => setSelection(toggleIds(selection, search, ids, checked))}
        />
      )}

      {data && data.items.length === 0 && (
        <Center py="xl">
          {data.total > 0 ? (
            // e.g. an old link to page 40 after the data shrank
            <Stack align="center" gap="xs">
              <Text c="dimmed">{pl.products.pageOutOfRange}</Text>
              <Button variant="light" onClick={() => navigate({ search: (prev) => ({ ...prev, page: 1 }) })}>
                {pl.products.goToFirstPage}
              </Button>
            </Stack>
          ) : (
            <Text c="dimmed">{pl.products.empty}</Text>
          )}
        </Center>
      )}

      {data && data.total > 0 && (
        <Group justify="space-between">
          <Pagination
            total={data.totalPages}
            value={search.page}
            onChange={(page) => navigate({ search: (prev) => ({ ...prev, page }) })}
            siblings={1}
            boundaries={1}
          />
          <Group gap="xs">
            <Text size="sm" c="dimmed">
              {pl.products.pageSize}
            </Text>
            <Select
              aria-label={pl.products.pageSize}
              data={PAGE_SIZES.map(String)}
              value={String(search.size)}
              onChange={(value) =>
                value && navigate({ search: (prev) => ({ ...prev, size: Number(value) as 25 | 50 | 100, page: 1 }) })
              }
              allowDeselect={false}
              w={80}
            />
          </Group>
        </Group>
      )}
      {bulkOpen && selection && data && (
        <Suspense>
          <BulkChangeModal
            selection={toBulkSelection(selection, search)}
            count={selectedCount(selection, data.total)}
            categoryId={search.category}
            onClose={() => setBulkOpen(false)}
          />
        </Suspense>
      )}
    </Stack>
  )
}
