import { Stack, Text, Title } from '@mantine/core'
import { pl } from '../i18n/pl'

/** Placeholder: the real list (filters in URL, table, bulk selection) arrives in phase 2. */
export function ProductListPage() {
  return (
    <Stack>
      <Title order={2}>{pl.products.title}</Title>
      <Text c="dimmed">{pl.products.placeholder}</Text>
    </Stack>
  )
}
