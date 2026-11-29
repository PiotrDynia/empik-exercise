import { Group, Text } from '@mantine/core'
import { useCategoryOptions, useDictionaryEntry } from '../../api/catalog'
import type { BulkJob } from '../../api/types'
import { AnchorLink } from '../../components/links'
import { pl } from '../../i18n/pl'

/** What the job was run on: ticked products, or the filters (with a link back to that list view). */
export function JobSelection({ selection }: { selection: BulkJob['selection'] }) {
  const categories = useCategoryOptions()
  const filter = selection.type === 'FILTER' ? selection.filter : {}
  const entry = useDictionaryEntry(filter.entryId)

  if (selection.type === 'IDS') return <Text size="sm">{pl.jobs.selectionIds(selection.count)}</Text>

  const parts: string[] = []
  if (filter.q) parts.push(`${pl.jobs.filterLabels.q}: „${filter.q}”`)
  if (filter.categoryId !== undefined) {
    const path = categories.options.find((c) => c.id === filter.categoryId)?.path ?? `#${filter.categoryId}`
    parts.push(`${pl.jobs.filterLabels.category}: ${path}`)
  }
  if (filter.status) parts.push(`${pl.jobs.filterLabels.status}: ${pl.status[filter.status]}`)
  if (filter.entryId !== undefined) {
    parts.push(`${pl.jobs.filterLabels.entry}: ${entry.data?.value ?? `#${filter.entryId}`}`)
  }

  return (
    <Group gap="xs" wrap="wrap">
      <Text size="sm">{parts.length === 0 ? pl.jobs.selectionAll : `${pl.jobs.selectionFilter} — ${parts.join(', ')}`}</Text>
      <AnchorLink
        to="/products"
        search={{ q: filter.q, category: filter.categoryId, status: filter.status, entry: filter.entryId }}
        size="sm"
      >
        {pl.jobs.showOnList}
      </AnchorLink>
    </Group>
  )
}
