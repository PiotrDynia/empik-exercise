import { Alert, Button, Group, List, Modal, SegmentedControl, Select, Stack, Text } from '@mantine/core'
import { useNavigate } from '@tanstack/react-router'
import { useMemo, useState } from 'react'
import { submitBulkJob } from '../../api/bulk'
import { useAttributes, useCategoryAttributes } from '../../api/catalog'
import { ApiError } from '../../api/client'
import type { AttributeSummary, BulkOperation, BulkSelection, EffectiveAttribute, FieldViolation } from '../../api/types'
import { pl } from '../../i18n/pl'
import { formatNumber } from '../../lib/format'
import { AttributeField } from '../product/AttributeField'
import { serverErrors, toJsonValues, type FormValue, type Labels } from '../product/formModel'
import { errorMessage } from '../../lib/errors'

type Props = {
  selection: BulkSelection
  count: number
  /** The list's category filter: its attributes are offered first. */
  categoryId: number | undefined
  onClose: () => void
}

/**
 * Set or clear one attribute on the selected products. The value input is the product form's own
 * field component. Submitting starts a background job and opens its page.
 */
export function BulkChangeModal({ selection, count, categoryId, onClose }: Props) {
  const navigate = useNavigate()
  const attributes = useAttributes()
  const categoryAttributes = useCategoryAttributes(categoryId ?? null)

  const [attributeId, setAttributeId] = useState<number>()
  const [operation, setOperation] = useState<BulkOperation>('SET')
  const [value, setValue] = useState<FormValue>([])
  const [labels, setLabels] = useState<Labels>({})
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [failure, setFailure] = useState<string>()
  const [submitting, setSubmitting] = useState(false)

  const options = useMemo(() => {
    const all = attributes.data ?? []
    const inCategory = new Set((categoryAttributes.data?.attributes ?? []).map((a) => a.id))
    const toOption = (a: AttributeSummary) => ({ value: String(a.id), label: a.name })
    if (inCategory.size === 0) return all.map(toOption)
    return [
      { group: pl.bulk.categoryAttributes, items: all.filter((a) => inCategory.has(a.id)).map(toOption) },
      { group: pl.bulk.otherAttributes, items: all.filter((a) => !inCategory.has(a.id)).map(toOption) },
    ]
  }, [attributes.data, categoryAttributes.data])

  const attribute = attributes.data?.find((a) => a.id === attributeId)
  // AttributeField expects a category's view of the attribute; nothing is "required" in a bulk change.
  const field: EffectiveAttribute | undefined = attribute && {
    ...attribute,
    required: false,
    inherited: false,
    definedInCategoryId: 0,
    definedInCategoryName: '',
  }

  async function submit() {
    if (!attribute) {
      setErrors({ attributeId: pl.errors.REQUIRED })
      return
    }
    const values = operation === 'SET' ? toJsonValues(attribute, value) : []
    if (operation === 'SET' && values.length === 0) {
      setErrors({ values: attribute.type === 'NUMBER' && value.length > 0 ? pl.errors.INVALID_NUMBER : pl.bulk.valueRequired })
      return
    }
    setSubmitting(true)
    setFailure(undefined)
    try {
      const job = await submitBulkJob({ selection, attributeId: attribute.id, operation, values })
      onClose()
      await navigate({ to: '/jobs/$jobId', params: { jobId: job.id } })
    } catch (e) {
      if (e instanceof ApiError && e.status === 422) {
        const fieldErrors = serverErrors((e.body as { errors?: FieldViolation[] }).errors ?? [])
        setErrors(fieldErrors)
        setFailure(fieldErrors.selection)
      } else {
        setFailure(errorMessage(e, pl.bulk.submitError))
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal opened onClose={onClose} title={pl.bulk.title} size="lg">
      <Stack>
        {failure && <Alert color="red">{failure}</Alert>}
        <Select
          label={pl.bulk.attribute}
          placeholder={pl.bulk.attributePlaceholder}
          data={options}
          value={attributeId !== undefined ? String(attributeId) : null}
          onChange={(v) => {
            setAttributeId(v ? Number(v) : undefined)
            setValue([])
            setErrors({})
          }}
          searchable
          maxDropdownHeight={360}
          nothingFoundMessage={pl.filters.nothingFound}
          error={errors.attributeId}
          data-autofocus
        />
        <Stack gap={4}>
          <Text size="sm" fw={500}>
            {pl.bulk.operation}
          </Text>
          <SegmentedControl
            aria-label={pl.bulk.operation}
            value={operation}
            onChange={(v) => {
              setOperation(v as BulkOperation)
              setErrors({})
            }}
            data={[
              { value: 'SET', label: pl.bulk.SET },
              { value: 'CLEAR', label: pl.bulk.CLEAR },
            ]}
          />
        </Stack>
        {operation === 'SET' && field && (
          <AttributeField
            key={field.id}
            attribute={{ ...field, name: pl.bulk.value }}
            value={value}
            labels={labels}
            error={errors.values}
            onChange={(v, newLabels) => {
              setValue(v)
              if (newLabels) setLabels((l) => ({ ...l, ...newLabels }))
              setErrors({})
            }}
          />
        )}
        <Alert color="gray" variant="light" title={pl.bulk.rulesTitle}>
          <List size="sm">
            <List.Item>{pl.bulk.ruleNotApplicable}</List.Item>
            {operation === 'CLEAR' && <List.Item>{pl.bulk.ruleActive}</List.Item>}
          </List>
          <Text size="sm" mt={4}>
            {pl.bulk.ruleStatus}
          </Text>
        </Alert>
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>
            {pl.bulk.cancel}
          </Button>
          <Button onClick={() => void submit()} loading={submitting} color={operation === 'CLEAR' ? 'orange' : undefined}>
            {pl.bulk.submit(count, formatNumber(count))}
          </Button>
        </Group>
      </Stack>
    </Modal>
  )
}
