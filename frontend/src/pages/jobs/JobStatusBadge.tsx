import { Badge } from '@mantine/core'
import type { BulkJobStatus } from '../../api/types'
import { pl } from '../../i18n/pl'

const COLORS: Record<BulkJobStatus, string> = { QUEUED: 'gray', RUNNING: 'blue', DONE: 'green', FAILED: 'red' }

export function JobStatusBadge({ status }: { status: BulkJobStatus }) {
  return (
    <Badge color={COLORS[status]} variant="light">
      {pl.jobs.status[status]}
    </Badge>
  )
}
