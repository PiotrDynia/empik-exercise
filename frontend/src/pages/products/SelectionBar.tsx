import { Alert, Anchor, Button, Group, Text } from '@mantine/core'
import { pl } from '../../i18n/pl'
import { formatNumber, pluralize } from '../../lib/format'
import { MAX_SELECTED_IDS, type Selection } from './selection'

type Props = {
  selection: Selection
  total: number
  /** Every row of the current page is ticked: offer to extend to all matching products. */
  pageFullySelected: boolean
  onSelectAllMatching: () => void
  onClear: () => void
  onBulkChange: () => void
}

/** "3 selected · select all 48 213 matching · change attribute…", shown above the table. */
export function SelectionBar({ selection, total, pageFullySelected, onSelectAllMatching, onClear, onBulkChange }: Props) {
  const tooMany = selection.mode === 'IDS' && selection.ids.size > MAX_SELECTED_IDS
  return (
    <Alert color="indigo" variant="light" p="xs">
      <Group justify="space-between" wrap="wrap" gap="xs">
        <Group gap="sm" wrap="wrap">
          {selection.mode === 'FILTER' ? (
            <Text size="sm" fw={500}>
              {pl.selection.allMatching(formatNumber(total))}
            </Text>
          ) : (
            <>
              <Text size="sm" fw={500}>
                {pl.selection.selectedPrefix} {formatNumber(selection.ids.size)}{' '}
                {pluralize(selection.ids.size, pl.selection.selected)}.
              </Text>
              {pageFullySelected && total > selection.ids.size && (
                <Anchor component="button" type="button" size="sm" onClick={onSelectAllMatching}>
                  {pl.selection.selectAllMatching(formatNumber(total))}
                </Anchor>
              )}
            </>
          )}
          {tooMany && (
            <Text size="sm" c="red">
              {pl.selection.tooMany(formatNumber(MAX_SELECTED_IDS))}
            </Text>
          )}
        </Group>
        <Group gap="xs">
          <Button variant="subtle" size="xs" onClick={onClear}>
            {pl.selection.clear}
          </Button>
          <Button size="xs" onClick={onBulkChange} disabled={tooMany}>
            {pl.selection.bulkChange}
          </Button>
        </Group>
      </Group>
    </Alert>
  )
}
