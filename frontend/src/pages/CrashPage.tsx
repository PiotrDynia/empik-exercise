import { Alert, Button, Group, Stack, Text } from '@mantine/core'
import type { ErrorComponentProps } from '@tanstack/react-router'
import { AnchorLink } from '../components/links'
import { pl } from '../i18n/pl'

/**
 * Shown instead of a blank page when rendering throws (a bug, or data the UI didn't expect).
 * The header stays usable; the technical message is shown small, for a bug report.
 */
export function CrashPage({ error }: ErrorComponentProps) {
  return (
    <Stack maw={640}>
      <Alert color="red" title={pl.crash.title}>
        <Stack gap="xs">
          <Text size="sm">{pl.crash.text}</Text>
          <Text size="xs" c="dimmed" ff="monospace">
            {error instanceof Error ? error.message : String(error)}
          </Text>
          <Group>
            <Button size="xs" variant="light" color="red" onClick={() => window.location.reload()}>
              {pl.crash.reload}
            </Button>
            <AnchorLink to="/products" size="sm">
              {pl.notFound.backToList}
            </AnchorLink>
          </Group>
        </Stack>
      </Alert>
    </Stack>
  )
}
