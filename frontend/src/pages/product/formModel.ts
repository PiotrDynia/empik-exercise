import type {
  AttributeJsonValue,
  AttributeSummary,
  EffectiveAttribute,
  FieldViolation,
  ProductDetails,
  ProductRequest,
  ProductStatus,
} from '../../api/types'
import { pl } from '../../i18n/pl'
import { isValidEan13 } from '../../lib/ean'

/**
 * The product form's state and rules, kept out of the components so they can be unit-tested.
 *
 * Values per attribute, always as a list (single-valued attributes hold 0 or 1 item):
 * - TEXT: strings
 * - NUMBER: strings as typed, with a Polish decimal comma allowed ("12,5"); parsed on submit
 * - BOOLEAN: [] (not set), [true] or [false]
 * - DICTIONARY: entry ids
 */
export type FormValue = string[] | boolean[] | number[]

export type FormState = {
  name: string
  ean: string
  categoryId: number | null
  status: ProductStatus
  values: Record<number, FormValue>
}

/** Dictionary entry id → label, for entries shown in the form. */
export type Labels = Record<number, string>

/** Field errors: `name`, `ean`, `categoryId`, `status` or `attributes.<id>` → Polish message. */
export type FormErrors = Record<string, string>

export const attributeField = (attributeId: number) => `attributes.${attributeId}`

export function emptyForm(): FormState {
  return { name: '', ean: '', categoryId: null, status: 'DRAFT', values: {} }
}

/** @param attributes all attributes (for their types: numbers become editable strings) */
export function fromDetails(product: ProductDetails, attributes: AttributeSummary[]): { form: FormState; labels: Labels } {
  const types = new Map(attributes.map((a) => [a.id, a.type]))
  const values: Record<number, FormValue> = {}
  for (const { attributeId, values: raw } of product.attributes) {
    values[attributeId] = (
      types.get(attributeId) === 'NUMBER' ? raw.map((v) => formatNumberInput(v as number)) : raw
    ) as FormValue
  }
  const labels: Labels = Object.fromEntries(product.dictionaryEntries.map((e) => [e.id, e.value]))
  return {
    form: { name: product.name, ean: product.ean, categoryId: product.categoryId, status: product.status, values },
    labels,
  }
}

/** 12.5 → "12,5" (as a Polish user types it). */
export function formatNumberInput(n: number): string {
  return String(n).replace('.', ',')
}

/** "12,5" / "12.5" / "1 000" → 12.5 / 1000; null when not a number. */
export function parseNumberInput(raw: string): number | null {
  const normalized = raw.replace(/[\s\u00a0]/g, '').replace(',', '.')
  return /^-?\d+(\.\d+)?$/.test(normalized) ? Number(normalized) : null
}

function hasValue(value: FormValue | undefined): boolean {
  return (value ?? []).some((v) => (typeof v === 'string' ? v.trim() !== '' : true))
}

/**
 * A comparable fingerprint of the form, for "unsaved changes": attributes without a value don't
 * count (typing a value and deleting it again leaves the form clean), and text is compared trimmed,
 * the way it would be saved.
 */
export function formSnapshot(form: FormState): string {
  const values = Object.entries(form.values)
    .filter(([, v]) => hasValue(v))
    .map(([id, v]) => [Number(id), (v as unknown[]).map((x) => (typeof x === 'string' ? x.trim() : x))] as const)
    .sort(([a], [b]) => a - b)
  return JSON.stringify([form.name.trim(), form.ean.trim(), form.categoryId, form.status, values])
}

export type Completeness = { total: number; filled: number; missing: EffectiveAttribute[] }

/** Required attributes (own and inherited) with and without a value; mirrors the server's counter. */
export function completeness(attributes: EffectiveAttribute[], values: FormState['values']): Completeness {
  const required = attributes.filter((a) => a.required)
  const missing = required.filter((a) => !hasValue(values[a.id]))
  return { total: required.length, filled: required.length - missing.length, missing }
}

/** Client-side checks for fast feedback; the server re-validates everything (422). */
export function validate(form: FormState, attributes: EffectiveAttribute[]): FormErrors {
  const errors: FormErrors = {}
  if (!form.name.trim()) errors.name = pl.errors.REQUIRED
  const ean = form.ean.trim()
  if (!ean) errors.ean = pl.errors.REQUIRED
  else if (!isValidEan13(ean)) errors.ean = pl.errors.INVALID_EAN
  if (form.categoryId === null) errors.categoryId = pl.errors.REQUIRED

  for (const attribute of attributes) {
    if (attribute.type !== 'NUMBER') continue
    const raw = (form.values[attribute.id] ?? []) as string[]
    if (raw.some((v) => v.trim() !== '' && parseNumberInput(v) === null)) {
      errors[attributeField(attribute.id)] = pl.errors.INVALID_NUMBER
    }
  }
  if (form.status === 'ACTIVE') {
    const { missing } = completeness(attributes, form.values)
    if (missing.length > 0) {
      errors.status = pl.errors.INCOMPLETE_FOR_ACTIVE
      for (const a of missing) errors[attributeField(a.id)] ??= pl.errors.REQUIRED_FOR_ACTIVE
    }
  }
  return errors
}

/** The request body: only the current category's attributes, cleaned and typed. */
export function toRequest(form: FormState, attributes: EffectiveAttribute[]): ProductRequest {
  const result: ProductRequest['attributes'] = []
  for (const attribute of attributes) {
    const values = toJsonValues(attribute, form.values[attribute.id])
    if (values.length > 0) result.push({ attributeId: attribute.id, values })
  }
  return { name: form.name.trim(), ean: form.ean.trim(), categoryId: form.categoryId, status: form.status, attributes: result }
}

/** One attribute's form value → API JSON values (trimmed text, parsed numbers); shared with bulk change. */
export function toJsonValues(attribute: Pick<AttributeSummary, 'type'>, raw: FormValue | undefined): AttributeJsonValue[] {
  const list = raw ?? []
  if (attribute.type === 'TEXT') return (list as string[]).map((v) => v.trim()).filter((v) => v !== '')
  if (attribute.type === 'NUMBER') {
    return (list as string[]).map(parseNumberInput).filter((v): v is number => v !== null)
  }
  return list as AttributeJsonValue[]
}

/** Server 422 errors → Polish messages per field (the first error per field wins). */
export function serverErrors(violations: FieldViolation[]): FormErrors {
  const errors: FormErrors = {}
  for (const v of violations) errors[v.field] ??= (pl.errors as Record<string, string | undefined>)[v.code] ?? v.message
  return errors
}

/** Attributes that have values now but don't exist in the new category: their values will be dropped. */
export function droppedOnCategoryChange(
  values: FormState['values'],
  current: EffectiveAttribute[],
  next: EffectiveAttribute[],
): EffectiveAttribute[] {
  const kept = new Set(next.map((a) => a.id))
  return current.filter((a) => hasValue(values[a.id]) && !kept.has(a.id))
}

/** Keeps only values of attributes the new category has (shared, e.g. inherited ones, stay). */
export function retainValues(values: FormState['values'], next: EffectiveAttribute[]): FormState['values'] {
  const kept = new Set(next.map((a) => a.id))
  return Object.fromEntries(Object.entries(values).filter(([id]) => kept.has(Number(id))))
}

/** Human-readable values of one attribute, e.g. for the category-change and conflict dialogs. */
export function formatValues(
  attribute: Pick<AttributeSummary, 'type'> | undefined,
  values: readonly AttributeJsonValue[] | FormValue | undefined,
  labels: Labels,
): string {
  const list = (values ?? []) as AttributeJsonValue[]
  if (list.length === 0) return '—'
  return list
    .map((v) => {
      if (attribute?.type === 'DICTIONARY') return labels[v as number] ?? `#${v}`
      if (typeof v === 'boolean') return v ? pl.product.yes : pl.product.no
      if (typeof v === 'number') return formatNumberInput(v)
      return v
    })
    .join(', ')
}

export type DiffRow = { field: string; label: string; mine: string; theirs: string }

/**
 * Field-by-field differences between what the user tried to save and the version that is now on
 * the server, for the conflict dialog.
 */
export function diff(
  mine: ProductRequest,
  myLabels: Labels,
  current: ProductDetails,
  attributes: AttributeSummary[],
  categoryPath: (id: number | null) => string,
): DiffRow[] {
  const rows: DiffRow[] = []
  const add = (field: string, label: string, a: string, b: string) => {
    if (a !== b) rows.push({ field, label, mine: a, theirs: b })
  }
  add('name', pl.product.fields.name, mine.name, current.name)
  add('ean', pl.product.fields.ean, mine.ean, current.ean)
  add('categoryId', pl.product.fields.category, categoryPath(mine.categoryId), current.categoryPath)
  add('status', pl.product.fields.status, pl.status[mine.status], pl.status[current.status])

  const byId = new Map(attributes.map((a) => [a.id, a]))
  const labels: Labels = { ...myLabels, ...Object.fromEntries(current.dictionaryEntries.map((e) => [e.id, e.value])) }
  const myValues = new Map(mine.attributes.map((a) => [a.attributeId, a.values]))
  const theirValues = new Map(current.attributes.map((a) => [a.attributeId, a.values]))
  const ids = [...new Set([...myValues.keys(), ...theirValues.keys()])]
  for (const id of ids) {
    const attribute = byId.get(id)
    add(attributeField(id), attribute?.name ?? `#${id}`, formatValues(attribute, myValues.get(id), labels),
      formatValues(attribute, theirValues.get(id), labels))
  }
  return rows
}
