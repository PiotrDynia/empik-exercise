import { Anchor, Stack, Title } from '@mantine/core'
import { Link } from '@tanstack/react-router'
import { pl } from '../i18n/pl'

export function NotFoundPage() {
  return (
    <Stack>
      <Title order={2}>{pl.notFound.title}</Title>
      <Anchor component={Link} to="/products">
        {pl.notFound.backToList}
      </Anchor>
    </Stack>
  )
}
