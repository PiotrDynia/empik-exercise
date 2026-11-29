import { AppShell, Group, Title, Anchor } from '@mantine/core'
import { Link, Outlet } from '@tanstack/react-router'
import { HealthBadge } from '../components/HealthBadge'
import { pl } from '../i18n/pl'

export function RootLayout() {
  return (
    <AppShell header={{ height: 56 }} padding="md">
      <AppShell.Header>
        <Group h="100%" px="md" justify="space-between">
          <Group gap="lg">
            <Title order={3}>{pl.app.title}</Title>
            <Anchor component={Link} to="/products">
              {pl.nav.products}
            </Anchor>
            <Anchor component={Link} to="/jobs">
              {pl.nav.jobs}
            </Anchor>
          </Group>
          <HealthBadge />
        </Group>
      </AppShell.Header>
      <AppShell.Main>
        <Outlet />
      </AppShell.Main>
    </AppShell>
  )
}
