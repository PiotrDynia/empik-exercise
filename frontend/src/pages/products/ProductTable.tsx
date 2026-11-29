import { Badge, Group, Table, Text, Tooltip, UnstyledButton } from '@mantine/core'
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
}

export function ProductTable({ items, sort, onSort, stale }: Props) {
  return (
    <Table.ScrollContainer minWidth={960}>
      <Table striped highlightOnHover verticalSpacing="xs" style={{ opacity: stale ? 0.6 : 1, transition: 'opacity 150ms' }}>
        <Table.Thead>
          <Table.Tr>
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
            <Table.Tr key={p.id}>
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
