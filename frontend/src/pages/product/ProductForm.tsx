import {
  Alert,
  Badge,
  Button,
  Center,
  Divider,
  Group,
  Loader,
  Paper,
  SegmentedControl,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Title,
  Tooltip,
} from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { useMemo, useRef, useState } from 'react'
import { categoryAttributesQuery, useAttributes, useCategoryAttributes, useCategoryOptions } from '../../api/catalog'
import { ApiError } from '../../api/client'
import { createProduct, updateProduct } from '../../api/products'
import type { EffectiveAttribute, FieldViolation, ProductDetails, ProductRequest } from '../../api/types'
import { pl } from '../../i18n/pl'
import { errorMessage } from '../../lib/errors'
import { AttributeField } from './AttributeField'
import { CategoryChangeDialog } from './CategoryChangeDialog'
import { ConflictDialog } from './ConflictDialog'
import { UnsavedChangesDialog } from './UnsavedChangesDialog'
import {
  attributeField,
  completeness,
  diff,
  droppedOnCategoryChange,
  formSnapshot,
  fromDetails,
  retainValues,
  serverErrors,
  toRequest,
  validate,
  type FormErrors,
  type FormState,
  type Labels,
} from './formModel'

type Props = {
  initial: { form: FormState; labels: Labels }
  /** The product being edited; absent when creating. */
  product?: ProductDetails
  onSaved: (product: ProductDetails, created: boolean) => void
  /** e.g. "Produkt został utworzony." after the redirect from the create page */
  initialNotice?: string
}

type PendingCategory = { id: number; path: string; attributes: EffectiveAttribute[]; dropped: EffectiveAttribute[] }
type Conflict = { current: ProductDetails; request: ProductRequest }

/**
 * Create/edit form, rendered from the category's effective attributes (own and inherited).
 * Client-side checks give fast feedback; the server is the source of truth and its 422 field errors
 * are shown next to the same fields. 409 opens the conflict dialog.
 */
export function ProductForm({ initial, product, onSaved, initialNotice }: Props) {
  const queryClient = useQueryClient()
  const categories = useCategoryOptions()
  const allAttributes = useAttributes()

  const [form, setForm] = useState(initial.form)
  const [labels, setLabels] = useState(initial.labels)
  const [version, setVersion] = useState(product?.version)
  const [errors, setErrors] = useState<FormErrors>({})
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState(initialNotice)
  const [failure, setFailure] = useState<string>()
  const [pendingCategory, setPendingCategory] = useState<PendingCategory>()
  const [conflict, setConflict] = useState<Conflict>()

  // "Unsaved changes": the form differs from what was last loaded or saved. A ref, because the
  // blocker is consulted during navigation, possibly before React re-renders (e.g. the redirect
  // right after creating a product).
  const [savedSnapshot, setSavedSnapshot] = useState(() => formSnapshot(initial.form))
  const dirty = formSnapshot(form) !== savedSnapshot
  const dirtyRef = useRef(dirty)
  dirtyRef.current = dirty
  const blocker = useBlocker({
    shouldBlockFn: () => dirtyRef.current,
    enableBeforeUnload: () => dirtyRef.current, // the browser's own prompt on reload / tab close
    withResolver: true,
  })

  const categoryAttributes = useCategoryAttributes(form.categoryId)
  const attributes = useMemo(() => categoryAttributes.data?.attributes ?? [], [categoryAttributes.data])
  const status = completeness(attributes, form.values)

  const categoryOptions = useMemo(
    () => categories.options.map((c) => ({ value: String(c.id), label: c.path })),
    [categories.options],
  )
  const categoryPath = (id: number | null) => categories.options.find((c) => c.id === id)?.path ?? ''

  function update(patch: Partial<FormState>, clearedField?: string) {
    setForm((f) => ({ ...f, ...patch }))
    setNotice(undefined)
    if (clearedField) setErrors((e) => withoutKey(e, clearedField))
  }

  async function changeCategory(id: number | null) {
    if (id === null || id === form.categoryId) return
    const next = await queryClient.fetchQuery(categoryAttributesQuery(id))
    const dropped = droppedOnCategoryChange(form.values, attributes, next.attributes)
    if (dropped.length > 0) {
      setPendingCategory({ id, path: next.path, attributes: next.attributes, dropped })
    } else {
      applyCategory(id, next.attributes)
    }
  }

  function applyCategory(id: number, next: EffectiveAttribute[]) {
    setForm((f) => ({ ...f, categoryId: id, values: retainValues(f.values, next) }))
    setErrors({})
    setNotice(undefined)
    setPendingCategory(undefined)
  }

  async function save(request: ProductRequest, baseVersion: number | undefined) {
    setSaving(true)
    setFailure(undefined)
    try {
      const saved = product ? await updateProduct(product.id, baseVersion!, request) : await createProduct(request)
      const next = fromDetails(saved, allAttributes.data ?? [])
      dirtyRef.current = false
      setSavedSnapshot(formSnapshot(next.form))
      setForm(next.form)
      setLabels(next.labels)
      setVersion(saved.version)
      setErrors({})
      setConflict(undefined)
      setNotice(pl.product.saved)
      queryClient.setQueryData(['products', 'detail', saved.id], saved)
      await queryClient.invalidateQueries({ queryKey: ['products', 'list'] })
      onSaved(saved, !product)
    } catch (e) {
      if (e instanceof ApiError && e.status === 422) {
        setErrors(serverErrors((e.body as { errors?: FieldViolation[] }).errors ?? []))
        setFailure(pl.product.fixErrors)
      } else if (e instanceof ApiError && e.status === 409) {
        setConflict({ current: (e.body as { current: ProductDetails }).current, request })
      } else {
        setFailure(errorMessage(e, pl.product.saveError))
      }
    } finally {
      setSaving(false)
    }
  }

  function submit(event: React.FormEvent) {
    event.preventDefault()
    const clientErrors = validate(form, attributes)
    setErrors(clientErrors)
    if (Object.keys(clientErrors).length > 0) {
      setFailure(pl.product.fixErrors)
      return
    }
    void save(toRequest(form, attributes), version)
  }

  function reloadCurrent(current: ProductDetails) {
    const next = fromDetails(current, allAttributes.data ?? [])
    setSavedSnapshot(formSnapshot(next.form))
    setForm(next.form)
    setLabels(next.labels)
    setVersion(current.version)
    setErrors({})
    setFailure(undefined)
    setConflict(undefined)
    queryClient.setQueryData(['products', 'detail', current.id], current)
  }

  const groups = groupByDefiningCategory(attributes)
  const activeDisabled = form.status !== 'ACTIVE' && status.missing.length > 0

  return (
    <form onSubmit={submit} noValidate>
      <Stack>
        {notice && (
          <Alert color="green" withCloseButton onClose={() => setNotice(undefined)}>
            {notice}
          </Alert>
        )}
        {failure && (
          <Alert color="red" withCloseButton onClose={() => setFailure(undefined)}>
            {failure}
          </Alert>
        )}

        <Paper withBorder p="md">
          <Title order={4} mb="sm">
            {pl.product.sections.basic}
          </Title>
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <TextInput
              label={pl.product.fields.name}
              withAsterisk
              value={form.name}
              error={errors.name}
              onChange={(e) => update({ name: e.currentTarget.value }, 'name')}
            />
            <TextInput
              label={pl.product.fields.ean}
              withAsterisk
              description={pl.product.eanHint}
              value={form.ean}
              error={errors.ean}
              inputMode="numeric"
              maxLength={13}
              ff="monospace"
              onChange={(e) => update({ ean: e.currentTarget.value }, 'ean')}
            />
            <Select
              label={pl.product.fields.category}
              withAsterisk
              placeholder={pl.product.categoryPlaceholder}
              data={categoryOptions}
              value={form.categoryId !== null ? String(form.categoryId) : null}
              onChange={(v) => void changeCategory(v ? Number(v) : null)}
              searchable
              allowDeselect={false}
              nothingFoundMessage={pl.filters.nothingFound}
              error={errors.categoryId}
              limit={100}
            />
            <Stack gap={4}>
              <Text size="sm" fw={500}>
                {pl.product.fields.status}
              </Text>
              <Group gap="sm">
                <Tooltip label={pl.product.activeNeedsComplete} disabled={!activeDisabled}>
                  <div>
                    <SegmentedControl
                      aria-label={pl.product.fields.status}
                      value={form.status}
                      onChange={(v) => update({ status: v as FormState['status'] }, 'status')}
                      data={[
                        { value: 'DRAFT', label: pl.status.DRAFT },
                        { value: 'ACTIVE', label: pl.status.ACTIVE, disabled: activeDisabled },
                      ]}
                    />
                  </div>
                </Tooltip>
                {form.categoryId !== null && categoryAttributes.data && (
                  <Badge color={status.missing.length === 0 ? 'green' : 'orange'} variant="outline">
                    {pl.product.completeness} {status.filled}/{status.total}
                  </Badge>
                )}
              </Group>
              {errors.status && (
                <Text size="xs" c="red">
                  {errors.status}
                </Text>
              )}
              {status.missing.length > 0 && (
                <Text size="xs" c="dimmed">
                  {pl.product.missing}: {status.missing.map((a) => a.name).join(', ')}
                </Text>
              )}
            </Stack>
          </SimpleGrid>
        </Paper>

        <Paper withBorder p="md">
          <Group justify="space-between" mb="sm">
            <Title order={4}>{pl.product.sections.attributes}</Title>
            <Text size="xs" c="dimmed">
              {pl.product.requiredLegend}
            </Text>
          </Group>
          {form.categoryId === null ? (
            <Text c="dimmed">{pl.product.chooseCategoryFirst}</Text>
          ) : categoryAttributes.isPending ? (
            <Center py="md">
              <Loader size="sm" />
            </Center>
          ) : categoryAttributes.isError ? (
            <Alert color="red">{pl.product.attributesLoadError}</Alert>
          ) : attributes.length === 0 ? (
            <Text c="dimmed">{pl.product.noAttributes}</Text>
          ) : (
            <Stack>
              {groups.map((group) => (
                <div key={group.categoryId}>
                  <Divider
                    label={group.inherited ? `${pl.product.inheritedFrom}: ${group.categoryName}` : pl.product.ownAttributes}
                    labelPosition="left"
                    mb="xs"
                  />
                  <SimpleGrid cols={{ base: 1, sm: 2 }}>
                    {group.attributes.map((a) => (
                      <AttributeField
                        key={a.id}
                        attribute={a}
                        value={form.values[a.id]}
                        labels={labels}
                        error={errors[attributeField(a.id)]}
                        onChange={(value, newLabels) => {
                          if (newLabels) setLabels((l) => ({ ...l, ...newLabels }))
                          setForm((f) => ({ ...f, values: { ...f.values, [a.id]: value } }))
                          setNotice(undefined)
                          setErrors((e) => withoutKey(e, attributeField(a.id)))
                        }}
                      />
                    ))}
                  </SimpleGrid>
                </div>
              ))}
            </Stack>
          )}
        </Paper>

        <Group justify="flex-end">
          <Button type="submit" loading={saving}>
            {product ? pl.product.save : pl.product.create}
          </Button>
        </Group>
      </Stack>

      {pendingCategory && (
        <CategoryChangeDialog
          nextPath={pendingCategory.path}
          dropped={pendingCategory.dropped}
          values={form.values}
          labels={labels}
          onConfirm={() => applyCategory(pendingCategory.id, pendingCategory.attributes)}
          onCancel={() => setPendingCategory(undefined)}
        />
      )}

      {blocker.status === 'blocked' && <UnsavedChangesDialog onStay={blocker.reset} onLeave={blocker.proceed} />}

      {conflict && (
        <ConflictDialog
          currentVersion={conflict.current.version}
          rows={diff(conflict.request, labels, conflict.current, allAttributes.data ?? [], categoryPath)}
          saving={saving}
          onReload={() => reloadCurrent(conflict.current)}
          onOverwrite={() => void save(conflict.request, conflict.current.version)}
          onCancel={() => setConflict(undefined)}
        />
      )}
    </form>
  )
}

function withoutKey(errors: FormErrors, key: string): FormErrors {
  if (!(key in errors)) return errors
  const next = { ...errors }
  delete next[key]
  return next
}

type Group = { categoryId: number; categoryName: string; inherited: boolean; attributes: EffectiveAttribute[] }

/** Attributes grouped by the category that defines them, in the API's order (ancestors first). */
function groupByDefiningCategory(attributes: EffectiveAttribute[]): Group[] {
  const groups: Group[] = []
  for (const a of attributes) {
    let group = groups.find((g) => g.categoryId === a.definedInCategoryId)
    if (!group) {
      group = { categoryId: a.definedInCategoryId, categoryName: a.definedInCategoryName, inherited: a.inherited, attributes: [] }
      groups.push(group)
    }
    group.attributes.push(a)
  }
  return groups
}
