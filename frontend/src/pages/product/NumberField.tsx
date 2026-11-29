import { TagsInput, Text, TextInput } from '@mantine/core'
import { useState } from 'react'
import type { EffectiveAttribute } from '../../api/types'
import { pl } from '../../i18n/pl'
import { parseNumberInput } from './formModel'

type Props = {
  attribute: EffectiveAttribute
  value: string[]
  error?: string
  onChange: (value: string[]) => void
}

/** Characters a number can be typed with: digits, a decimal comma or dot, minus, (thousands) spaces. */
const NOT_NUMERIC = /[^0-9,.\-\s\u00a0]/g

/**
 * A number input that looks like one even when the attribute's name doesn't say so ("Klasa 9"):
 * a format placeholder and a "123" marker; keystrokes that can't be part of a number are dropped
 * (with a hint saying why); and a value that still isn't a number ("1,2,3") is flagged when the user
 * leaves the field, not only on save.
 *
 * Kept as text, not a numeric input: Polish users type "12,5", which type="number" fields handle
 * inconsistently across browsers.
 */
export function NumberField({ attribute, value, error, onChange }: Props) {
  const [hint, setHint] = useState<string>()
  const [localError, setLocalError] = useState<string>()
  const [search, setSearch] = useState('')

  /** Drops non-numeric characters; shows the hint only when something was actually dropped. */
  function clean(raw: string): string {
    const cleaned = raw.replace(NOT_NUMERIC, '')
    setHint(cleaned !== raw ? pl.product.number.onlyDigits : undefined)
    return cleaned
  }

  const common = {
    label: attribute.name,
    withAsterisk: attribute.required,
    error: error ?? localError,
    rightSection: (
      <Text size="xs" c="dimmed" ff="monospace" aria-hidden>
        {pl.product.number.marker}
      </Text>
    ),
    inputMode: 'decimal',
  } as const

  if (attribute.multiValued) {
    return (
      <TagsInput
        {...common}
        placeholder={value.length === 0 ? pl.product.number.multiPlaceholder : undefined}
        description={hint ?? pl.product.multiHint}
        value={value}
        searchValue={search}
        onSearchChange={(raw) => setSearch(clean(raw))}
        onChange={(tags) => {
          const invalid = tags.find((t) => parseNumberInput(t) === null)
          if (invalid !== undefined) {
            setLocalError(pl.product.number.invalidTag(invalid))
            return
          }
          setLocalError(undefined)
          onChange(tags)
        }}
        splitChars={[]} // Enter only: "12,5" is one value
        clearable
      />
    )
  }

  const current = value[0] ?? ''
  return (
    <TextInput
      {...common}
      placeholder={pl.product.number.placeholder}
      description={hint}
      value={current}
      onChange={(e) => {
        const cleaned = clean(e.currentTarget.value)
        setLocalError(undefined)
        onChange(cleaned === '' ? [] : [cleaned])
      }}
      onBlur={() => {
        setHint(undefined)
        if (current.trim() !== '' && parseNumberInput(current) === null) setLocalError(pl.errors.INVALID_NUMBER)
      }}
    />
  )
}
