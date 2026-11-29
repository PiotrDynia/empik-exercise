import {
  Alert,
  Center,
  Group,
  Loader,
  Pagination,
  Paper,
  Progress,
  SegmentedControl,
  SimpleGrid,
  Stack,
  Table,
  Text,
  Title,
} from '@mantine/core'
import { getRouteApi } from '@tanstack/react-router'
import { useState } from 'react'
import { isRunning, useBulkJob, useBulkJobItems } from '../../api/bulk'
import { useAttributes } from '../../api/catalog'
import { ApiError } from '../../api/client'
import type { BulkJob } from '../../api/types'
import { AnchorLink } from '../../components/links'
import { pl } from '../../i18n/pl'
import { formatDateTime, formatNumber } from '../../lib/format'
import { JobSelection } from './JobSelection'
import { JobStatusBadge } from './JobStatusBadge'
import { describeChange, percent } from './jobText'
import { errorMessage } from '../../lib/errors'

const route = getRouteApi('/jobs/$jobId')

/** Progress while the job runs (polled every second), then the report. */
export function BulkJobPage() {
  const { jobId } = route.useParams()
  const job = useBulkJob(jobId)
  const attributes = useAttributes()

  if (job.isPending) {
    return (
      <Center py="xl">
        <Loader />
      </Center>
    )
  }
  if (job.isError) {
    const notFound = job.error instanceof ApiError && job.error.status === 404
    return <Alert color="red">{notFound ? pl.jobs.notFound : errorMessage(job.error, pl.jobs.loadError)}</Alert>
  }

  const data = job.data
  const running = isRunning(data)
  return (
    <Stack>
      <AnchorLink to="/jobs" size="sm">
        {pl.jobs.back}
      </AnchorLink>
      <Group justify="space-between" align="baseline">
        <Group gap="sm">
          <Title order={2}>{pl.jobs.jobTitle(data.id)}</Title>
          <JobStatusBadge status={data.status} />
        </Group>
        <Text size="sm" c="dimmed">
          {pl.jobs.createdAt} {formatDateTime(data.createdAt)}
          {data.finishedAt && ` · ${pl.jobs.finishedAt} ${formatDateTime(data.finishedAt)}`}
        </Text>
      </Group>

      <Paper withBorder p="md">
        <Stack gap="xs">
          <Text fw={600}>{describeChange(data, attributes.data ?? [])}</Text>
          <JobSelection selection={data.selection} />
          <Progress
            value={percent(data)}
            animated={running}
            striped={running}
            size="lg"
            color={data.status === 'FAILED' ? 'red' : undefined}
            aria-label={pl.jobs.columns.progress}
          />
          <Text size="sm" c="dimmed">
            {pl.jobs.progress(formatNumber(data.processed), formatNumber(data.total))} ({percent(data)}%)
          </Text>
          {data.error && (
            <Alert color="red" title={pl.jobs.error}>
              {data.error}
            </Alert>
          )}
        </Stack>
      </Paper>

      <SimpleGrid cols={{ base: 2, sm: 4 }}>
        <Counter label={pl.jobs.counters.updated} value={data.updated} color="green" />
        <Counter label={pl.jobs.counters.unchanged} value={data.unchanged} color="gray" />
        <Counter label={pl.jobs.counters.skipped} value={data.skipped} color="orange" />
        <Counter label={pl.jobs.counters.failed} value={data.failed} color="red" />
      </SimpleGrid>

      {Object.keys(data.reasons).length > 0 && (
        <Paper withBorder p="md">
          <Stack gap={4}>
            {Object.entries(data.reasons).map(([reason, count]) => (
              <Text key={reason} size="sm">
                <Text span fw={600}>
                  {formatNumber(count)}
                </Text>{' '}
                — {pl.jobs.reasons[reason] ?? reason}
              </Text>
            ))}
          </Stack>
        </Paper>
      )}

      <JobItems job={data} />
    </Stack>
  )
}

function Counter({ label, value, color }: { label: string; value: number; color: string }) {
  return (
    <Paper withBorder p="sm">
      <Text size="xs" c="dimmed" tt="uppercase" fw={600}>
        {label}
      </Text>
      <Text size="xl" fw={700} c={value > 0 ? color : 'dimmed'}>
        {formatNumber(value)}
      </Text>
    </Paper>
  )
}

type ItemGroup = 'SKIPPED' | 'FAILED' | 'UPDATED' | 'UNCHANGED'

/** The report's product list, by result; skipped products (with the reason) are the interesting ones. */
function JobItems({ job }: { job: BulkJob }) {
  const [group, setGroup] = useState<ItemGroup>(job.failed > 0 && job.skipped === 0 ? 'FAILED' : 'SKIPPED')
  const [page, setPage] = useState(1)
  const items = useBulkJobItems(job.id, group, page - 1, job.processed)
  const counts: Record<ItemGroup, number> = {
    SKIPPED: job.skipped,
    FAILED: job.failed,
    UPDATED: job.updated,
    UNCHANGED: job.unchanged,
  }

  return (
    <Paper withBorder p="md">
      <Stack>
        <SegmentedControl
          value={group}
          onChange={(v) => {
            setGroup(v as ItemGroup)
            setPage(1)
          }}
          data={(Object.keys(counts) as ItemGroup[]).map((g) => ({
            value: g,
            label: `${pl.jobs.items[g]} (${formatNumber(counts[g])})`,
          }))}
        />
        {items.data && items.data.items.length === 0 ? (
          <Text c="dimmed" size="sm">
            {pl.jobs.noItems}
          </Text>
        ) : (
          <Table.ScrollContainer minWidth={700}>
            <Table striped style={{ opacity: items.isPlaceholderData ? 0.6 : 1 }}>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>{pl.products.columns.name}</Table.Th>
                  <Table.Th>{pl.products.columns.ean}</Table.Th>
                  <Table.Th>{pl.products.columns.category}</Table.Th>
                  {(group === 'SKIPPED' || group === 'FAILED') && <Table.Th>{pl.jobs.reason}</Table.Th>}
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {(items.data?.items ?? []).map((item) => (
                  <Table.Tr key={item.productId}>
                    <Table.Td>
                      <AnchorLink to="/products/$productId" params={{ productId: item.productId }} size="sm">
                        {item.name}
                      </AnchorLink>
                    </Table.Td>
                    <Table.Td ff="monospace">{item.ean}</Table.Td>
                    <Table.Td>
                      <Text size="sm" c="dimmed">
                        {item.categoryPath}
                      </Text>
                    </Table.Td>
                    {(group === 'SKIPPED' || group === 'FAILED') && (
                      <Table.Td>{item.reason ? (pl.jobs.reasons[item.reason] ?? item.reason) : ''}</Table.Td>
                    )}
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
        )}
        {items.data && items.data.totalPages > 1 && (
          <Pagination total={items.data.totalPages} value={page} onChange={setPage} siblings={1} boundaries={1} />
        )}
      </Stack>
    </Paper>
  )
}
