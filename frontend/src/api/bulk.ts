import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { apiGet, apiSend } from './client'
import type { BulkItemStatus, BulkJob, BulkJobItem, BulkJobRequest, PageResponse } from './types'

export async function submitBulkJob(request: BulkJobRequest): Promise<BulkJob> {
  return (await apiSend<BulkJob>('POST', '/api/bulk-jobs', request)).data
}

export const isRunning = (job: Pick<BulkJob, 'status'>) => job.status === 'QUEUED' || job.status === 'RUNNING'

/** Polls every second while the job is queued or running, then stops. */
export function useBulkJob(id: number) {
  return useQuery({
    queryKey: ['bulk-jobs', id],
    queryFn: ({ signal }) => apiGet<BulkJob>(`/api/bulk-jobs/${id}`, undefined, signal),
    refetchInterval: (query) => (query.state.data && !isRunning(query.state.data) ? false : 1000),
  })
}

/** @param progress changes while the job runs, so the report refreshes with it */
export function useBulkJobItems(id: number, status: BulkItemStatus, page: number, progress: number) {
  return useQuery({
    queryKey: ['bulk-jobs', id, 'items', status, page, progress],
    queryFn: ({ signal }) =>
      apiGet<PageResponse<BulkJobItem>>(`/api/bulk-jobs/${id}/items`, { status, page, size: 25 }, signal),
    placeholderData: keepPreviousData,
  })
}

export function useRecentBulkJobs() {
  return useQuery({
    queryKey: ['bulk-jobs', 'recent'],
    queryFn: ({ signal }) => apiGet<BulkJob[]>('/api/bulk-jobs', { limit: 20 }, signal),
    refetchInterval: (query) => (query.state.data?.some(isRunning) ? 2000 : false),
  })
}
