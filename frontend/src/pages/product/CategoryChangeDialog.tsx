import { Button, Group, List, Modal, Stack, Text } from '@mantine/core'
import type { EffectiveAttribute } from '../../api/types'
import { pl } from '../../i18n/pl'
import { formatValues, type FormState, type Labels } from './formModel'

type Props = {
  nextPath: string
  dropped: EffectiveAttribute[]
  values: FormState['values']
  labels: Labels
  onConfirm: () => void
  onCancel: () => void
}

/** Lists the values that a category change will remove, before anything is changed. */
export function CategoryChangeDialog({ nextPath, dropped, values, labels, onConfirm, onCancel }: Props) {
  return (
    <Modal opened onClose={onCancel} title={pl.product.categoryChange.title} size="lg">
      <Stack>
        <Text size="sm">{pl.product.categoryChange.intro(nextPath)}</Text>
        <List size="sm" spacing={4}>
          {dropped.map((a) => (
            <List.Item key={a.id}>
              <Text span fw={600}>
                {a.name}
              </Text>
              : {formatValues(a, values[a.id], labels)}
            </List.Item>
          ))}
        </List>
        <Group justify="flex-end">
          <Button variant="default" onClick={onCancel}>
            {pl.product.categoryChange.cancel}
          </Button>
          <Button color="orange" onClick={onConfirm}>
            {pl.product.categoryChange.confirm}
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
