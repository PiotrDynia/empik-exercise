import { Badge, Checkbox, Group, Table, Text, Tooltip, UnstyledButton } from '@mantine/core'
import type { ProductListItem } from '../../api/types'
import { AnchorLink } from '../../components/links'
import { pl } from '../../i18n/pl'
import { formatDateTime } from '../../lib/format'
import type { Sort, SortField } from './listSearch'

type Props = {
  items: ProductListItem[]
  sort: Sort
  onSort: (field: SortField) => void
  /** A newer page is loading; the current rows stay visible but dimmed. */
  stale: boolean
  /** Ticked rows; `all` = every product matching the filters (rows shown ticked and locked). */
  selected: { all: boolean; ids: ReadonlySet<number> }
  onSelect: (ids: number[], checked: boolean) => void
}

export function ProductTable({ items, sort, onSort, stale, selected, onSelect }: Props) {
  const isSelected = (id: number) => selected.all || selected.ids.has(id)
  const pageIds = items.map((p) => p.id)
  const selectedOnPage = pageIds.filter(isSelected).length
  return (
    <Table.ScrollContainer minWidth={960}>
      <Table striped highlightOnHover verticalSpacing="xs" style={{ opacity: stale ? 0.6 : 1, transition: 'opacity 150ms' }}>
        <Table.Thead>
          <Table.Tr>
            <Table.Th w={40}>
              <Checkbox
                aria-label={pl.selection.selectPage}
                checked={selectedOnPage === pageIds.length && pageIds.length > 0}
                indeterminate={selectedOnPage > 0 && selectedOnPage < pageIds.length}
                disabled={selected.all}
                onChange={(e) => onSelect(pageIds, e.currentTarget.checked)}
              />
            </Table.Th>
            <SortableTh field="name" sort={sort} onSort={onSort}>
              {pl.products.columns.name}
            </SortableTh>
            <Table.Th>{pl.products.columns.ean}</Table.Th>
            <Table.Th>{pl.products.columns.category}</Table.Th>
            <Table.Th>{pl.products.columns.status}</Table.Th>
            <Table.Th>
              <Tooltip label={pl.products.completenessHint}>
                <span>{pl.products.columns.completeness}</span>
              </Tooltip>
            </Table.Th>
            <SortableTh field="updatedAt" sort={sort} onSort={onSort}>
              {pl.products.columns.updatedAt}
            </SortableTh>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {items.map((p) => (
            <Table.Tr key={p.id} bg={isSelected(p.id) ? 'var(--mantine-primary-color-light)' : undefined}>
              <Table.Td>
                <Checkbox
                  aria-label={pl.selection.selectRow(p.name)}
                  checked={isSelected(p.id)}
                  disabled={selected.all}
                  onChange={(e) => onSelect([p.id], e.currentTarget.checked)}
                />
              </Table.Td>
              <Table.Td>
                <AnchorLink to="/products/$productId" params={{ productId: p.id }} size="sm">
                  {p.name}
                </AnchorLink>
              </Table.Td>
              <Table.Td ff="monospace">{p.ean}</Table.Td>
              <Table.Td>
                <Text size="sm" c="dimmed">
                  {p.categoryPath}
                </Text>
              </Table.Td>
              <Table.Td>
                <Badge color={p.status === 'ACTIVE' ? 'green' : 'gray'} variant="light">
                  {pl.status[p.status]}
                </Badge>
              </Table.Td>
              <Table.Td>
                <Badge color={p.requiredFilled === p.requiredTotal ? 'green' : 'orange'} variant="outline">
                  {p.requiredFilled}/{p.requiredTotal}
                </Badge>
              </Table.Td>
              <Table.Td>{formatDateTime(p.updatedAt)}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  )
}

function SortableTh({
  field,
  sort,
  onSort,
  children,
}: {
  field: SortField
  sort: Sort
  onSort: (field: SortField) => void
  children: string
}) {
  const [sortField, direction] = sort.split(',')
  const active = sortField === field
  const arrow = !active ? '↕' : direction === 'asc' ? '↑' : '↓'
  return (
    <Table.Th aria-sort={active ? (direction === 'asc' ? 'ascending' : 'descending') : 'none'}>
      <UnstyledButton onClick={() => onSort(field)} fw={700} fz="sm">
        <Group gap={4} wrap="nowrap">
          {children}
          <Text span c={active ? undefined : 'dimmed'} aria-hidden>
            {arrow}
          </Text>
        </Group>
      </UnstyledButton>
    </Table.Th>
  )
}
