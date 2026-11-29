import { Alert, Center, Loader, Progress, Stack, Table, Text, Title } from '@mantine/core'
import { useRecentBulkJobs } from '../../api/bulk'
import { useAttributes } from '../../api/catalog'
import { AnchorLink } from '../../components/links'
import { pl } from '../../i18n/pl'
import { formatDateTime, formatNumber } from '../../lib/format'
import { JobStatusBadge } from './JobStatusBadge'
import { describeChange, percent } from './jobText'
import { errorMessage } from '../../lib/errors'

/** Recent bulk changes, newest first; refreshes while any of them runs. */
export function BulkJobsPage() {
  const jobs = useRecentBulkJobs()
  const attributes = useAttributes()

  return (
    <Stack>
      <Title order={2}>{pl.jobs.title}</Title>
      {jobs.isPending ? (
        <Center py="xl">
          <Loader />
        </Center>
      ) : jobs.isError ? (
        <Alert color="red">{errorMessage(jobs.error, pl.jobs.loadError)}</Alert>
      ) : jobs.data.length === 0 ? (
        <Text c="dimmed">{pl.jobs.empty}</Text>
      ) : (
        <Table.ScrollContainer minWidth={800}>
          <Table striped highlightOnHover>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{pl.jobs.columns.job}</Table.Th>
                <Table.Th>{pl.jobs.columns.change}</Table.Th>
                <Table.Th>{pl.jobs.columns.progress}</Table.Th>
                <Table.Th>{pl.jobs.columns.status}</Table.Th>
                <Table.Th>{pl.jobs.createdAt}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {jobs.data.map((job) => (
                <Table.Tr key={job.id}>
                  <Table.Td>
                    <AnchorLink to="/jobs/$jobId" params={{ jobId: job.id }} size="sm">
                      #{job.id}
                    </AnchorLink>
                  </Table.Td>
                  <Table.Td>{describeChange(job, attributes.data ?? [])}</Table.Td>
                  <Table.Td miw={180}>
                    <Progress value={percent(job)} size="sm" mb={2} />
                    <Text size="xs" c="dimmed">
                      {pl.jobs.progress(formatNumber(job.processed), formatNumber(job.total))}
                    </Text>
                  </Table.Td>
                  <Table.Td>
                    <JobStatusBadge status={job.status} />
                  </Table.Td>
                  <Table.Td>{formatDateTime(job.createdAt)}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
    </Stack>
  )
}
