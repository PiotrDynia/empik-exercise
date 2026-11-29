import { Button, Group, Modal, Stack, Table, Text } from '@mantine/core'
import { pl } from '../../i18n/pl'
import type { DiffRow } from './formModel'

type Props = {
  currentVersion: number
  rows: DiffRow[]
  saving: boolean
  onReload: () => void
  onOverwrite: () => void
  onCancel: () => void
}

/**
 * Shown on 409: someone else saved the product since it was loaded. The user sees what differs and
 * chooses: take the current version (dropping their edits), or save their version over it. The
 * overwrite is a deliberate action and is sent with the new version, so a third save in the
 * meantime would be caught again.
 */
export function ConflictDialog({ currentVersion, rows, saving, onReload, onOverwrite, onCancel }: Props) {
  return (
    <Modal opened onClose={onCancel} title={pl.product.conflict.title} size="xl">
      <Stack>
        <Text size="sm">{pl.product.conflict.intro(currentVersion)}</Text>
        {rows.length === 0 ? (
          <Text size="sm" c="dimmed">
            {pl.product.conflict.noDifferences}
          </Text>
        ) : (
          <Table.ScrollContainer minWidth={500}>
            <Table withTableBorder>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>{pl.product.conflict.field}</Table.Th>
                  <Table.Th>{pl.product.conflict.mine}</Table.Th>
                  <Table.Th>{pl.product.conflict.theirs}</Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {rows.map((row) => (
                  <Table.Tr key={row.field}>
                    <Table.Td fw={600}>{row.label}</Table.Td>
                    <Table.Td>{row.mine}</Table.Td>
                    <Table.Td>{row.theirs}</Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
        )}
        <Group justify="flex-end">
          <Button variant="default" onClick={onCancel}>
            {pl.product.conflict.cancel}
          </Button>
          <Button variant="light" onClick={onReload}>
            {pl.product.conflict.reload}
          </Button>
          <Button color="orange" onClick={onOverwrite} loading={saving}>
            {pl.product.conflict.overwrite}
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
