import { Button, Group, SegmentedControl, Stack, Text } from '@mantine/core'
import { getRouteApi } from '@tanstack/react-router'
import { useCallback } from 'react'
import { useCategoryOptions } from '../../api/catalog'
import { CategorySelect } from '../../components/CategorySelect'
import type { ProductStatus } from '../../api/types'
import { pl } from '../../i18n/pl'
import { DictionaryFilter } from './DictionaryFilter'
import type { ListSearch } from './listSearch'
import { SearchBox } from './SearchBox'

const route = getRouteApi('/products')

type FilterPatch = Partial<Pick<ListSearch, 'q' | 'category' | 'status' | 'attr' | 'entry'>>

export function ProductFilters() {
  const search = route.useSearch()
  const navigate = route.useNavigate()
  const categories = useCategoryOptions()

  // Any filter change goes back to page 1: the old page number is meaningless for a new result set.
  const update = useCallback(
    (patch: FilterPatch) => navigate({ search: (prev) => ({ ...prev, ...patch, page: 1 }) }),
    [navigate],
  )
  const onSearch = useCallback((q: string | undefined) => update({ q }), [update])

  const hasFilters =
    search.q !== undefined || search.category !== undefined || search.status !== undefined || search.entry !== undefined

  return (
    <Stack gap="xs">
      <Group align="flex-end" gap="sm" wrap="wrap">
        <SearchBox value={search.q} onSearch={onSearch} />
        <CategorySelect
          label={pl.filters.category}
          placeholder={pl.filters.categoryPlaceholder}
          categories={categories.options}
          value={search.category !== undefined ? String(search.category) : null}
          onChange={(value) => update({ category: value ? Number(value) : undefined })}
          clearable
          nothingFoundMessage={pl.filters.nothingFound}
          w={320}
        />
        <Stack gap={4}>
          <Text size="sm" fw={500}>
            {pl.filters.status}
          </Text>
          <SegmentedControl
            value={search.status ?? 'ALL'}
            onChange={(value) => update({ status: value === 'ALL' ? undefined : (value as ProductStatus) })}
            data={[
              { value: 'ALL', label: pl.filters.statusAll },
              { value: 'DRAFT', label: pl.status.DRAFT },
              { value: 'ACTIVE', label: pl.status.ACTIVE },
            ]}
          />
        </Stack>
        <DictionaryFilter
          attributeId={search.attr}
          entryId={search.entry}
          onChange={(attr, entry) => update({ attr, entry })}
        />
        {hasFilters && (
          <Button
            variant="subtle"
            onClick={() => update({ q: undefined, category: undefined, status: undefined, attr: undefined, entry: undefined })}
          >
            {pl.filters.clear}
          </Button>
        )}
      </Group>
    </Stack>
  )
}
