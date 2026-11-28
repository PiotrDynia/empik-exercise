import { Badge } from '@mantine/core'
import { useBackendHealth } from '../api/health'
import { pl } from '../i18n/pl'

export function HealthBadge() {
  const { data, isPending } = useBackendHealth()

  if (isPending) return <Badge color="gray" variant="light">{pl.health.checking}</Badge>
  if (data?.status === 'UP') return <Badge color="green" variant="light">{pl.health.up}</Badge>
  return <Badge color="red" variant="light">{pl.health.down}</Badge>
}
