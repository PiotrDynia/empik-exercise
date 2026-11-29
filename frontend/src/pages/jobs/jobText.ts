import type { AttributeSummary, BulkJob } from '../../api/types'
import { pl } from '../../i18n/pl'
import { formatValues } from '../product/formModel'

/** "Ustaw „Wydawnictwo” = Znak" / "Wyczyść „Wydawnictwo”". */
export function describeChange(job: BulkJob, attributes: AttributeSummary[]): string {
  const attribute = attributes.find((a) => a.id === job.attributeId)
  const name = job.attributeName ?? `#${job.attributeId}`
  if (job.operation === 'CLEAR') return pl.jobs.describe.CLEAR(name)
  const labels = Object.fromEntries(job.dictionaryEntries.map((e) => [e.id, e.value]))
  return pl.jobs.describe.SET(name, formatValues(attribute, job.values, labels))
}

export function percent(job: Pick<BulkJob, 'processed' | 'total'>): number {
  return job.total === 0 ? 100 : Math.floor((job.processed / job.total) * 100)
}
