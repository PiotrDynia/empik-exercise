import { Button, Group, Modal, Stack, Text } from '@mantine/core'
import { pl } from '../../i18n/pl'

/** Asked when leaving the form (link, back button) with unsaved changes. */
export function UnsavedChangesDialog({ onStay, onLeave }: { onStay: () => void; onLeave: () => void }) {
  return (
    <Modal opened onClose={onStay} title={pl.unsaved.title}>
      <Stack>
        <Text size="sm">{pl.unsaved.text}</Text>
        <Group justify="flex-end">
          <Button variant="default" onClick={onStay} data-autofocus>
            {pl.unsaved.stay}
          </Button>
          <Button color="red" onClick={onLeave}>
            {pl.unsaved.leave}
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
