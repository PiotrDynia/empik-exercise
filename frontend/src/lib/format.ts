const dateTime = new Intl.DateTimeFormat('pl-PL', { dateStyle: 'short', timeStyle: 'short' })
const number = new Intl.NumberFormat('pl-PL')
const plural = new Intl.PluralRules('pl-PL')

/** E.g. "28.11.2026, 21:33". */
export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso))
}

/** Polish grouping: "5121", but "48 213" (no separator for 4-digit numbers). */
export function formatNumber(value: number): string {
  return number.format(value)
}

export type PluralForms = { one: string; few: string; many: string }

/** Polish plural form: 1 produkt, 2-4 produkty, 5-21 produktów, 22-24 produkty... */
export function pluralize(count: number, forms: PluralForms): string {
  const rule = plural.select(count)
  return rule === 'one' ? forms.one : rule === 'few' ? forms.few : forms.many
}
