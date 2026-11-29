import { Input, SegmentedControl, TagsInput, TextInput } from '@mantine/core'
import type { EffectiveAttribute } from '../../api/types'
import { pl } from '../../i18n/pl'
import { DictionaryInput } from './DictionaryInput'
import type { FormValue, Labels } from './formModel'

type Props = {
  attribute: EffectiveAttribute
  value: FormValue | undefined
  labels: Labels
  error?: string
  onChange: (value: FormValue, newLabels?: Labels) => void
}

/**
 * The input for one attribute, chosen by type and multiplicity:
 *
 * | type       | single               | multi       |
 * |------------|----------------------|-------------|
 * | TEXT       | TextInput            | TagsInput   |
 * | NUMBER     | TextInput (decimal)  | TagsInput   |
 * | BOOLEAN    | — / Tak / Nie        | (n/a)       |
 * | DICTIONARY | Select + "Dodaj"     | MultiSelect |
 *
 * Yes/no has an explicit "not set" option: for a required attribute "Nie" is a value, an empty
 * field is not, and a plain checkbox can't tell the two apart.
 */
export function AttributeField({ attribute, value, labels, error, onChange }: Props) {
  const label = attribute.name
  const required = attribute.required
  const list = value ?? []

  switch (attribute.type) {
    case 'DICTIONARY':
      return (
        <DictionaryInput
          attribute={attribute}
          value={list as number[]}
          labels={labels}
          label={label}
          error={error}
          onChange={(ids, newLabels) => onChange(ids, newLabels)}
        />
      )
    case 'BOOLEAN': {
      const current = list.length === 0 ? '' : String(list[0])
      return (
        <Input.Wrapper label={label} withAsterisk={required} error={error}>
          <div>
            <SegmentedControl
              aria-label={label}
              value={current}
              onChange={(v) => onChange(v === '' ? [] : [v === 'true'])}
              data={[
                { value: '', label: pl.product.unset },
                { value: 'true', label: pl.product.yes },
                { value: 'false', label: pl.product.no },
              ]}
            />
          </div>
        </Input.Wrapper>
      )
    }
    case 'TEXT':
    case 'NUMBER': {
      const strings = list as string[]
      if (attribute.multiValued) {
        return (
          <TagsInput
            label={label}
            withAsterisk={required}
            error={error}
            value={strings}
            onChange={onChange}
            description={pl.product.multiHint}
            splitChars={[]} // Enter only: "12,5" and "Kowalski, Jan" are single values
            clearable
          />
        )
      }
      return (
        <TextInput
          label={label}
          withAsterisk={required}
          error={error}
          value={strings[0] ?? ''}
          onChange={(e) => onChange(e.currentTarget.value === '' ? [] : [e.currentTarget.value])}
          inputMode={attribute.type === 'NUMBER' ? 'decimal' : undefined}
        />
      )
    }
  }
}
