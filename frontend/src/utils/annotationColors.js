import { tagTone } from '../teaching/shared'

// Only annotation surfaces use this palette. Case keywords and status badges keep their own colors.
const inks = {
  'tone-purple': '#ad147f', 'tone-blue': '#095bc1', 'tone-green': '#00774b',
  'tone-amber': '#b34a00', 'tone-teal': '#007079', 'tone-berry': '#ae1858',
  'tone-neutral': '#56667b'
}

export function annotationLabels(guide) {
  return [...(guide?.primaryTags || []), ...(guide?.secondaryTags || [])]
    .map(t => ({ ...t, code: t.shortName || t.code }))
}

export function annotationColor(code, labels) {
  const label = labels?.find(item => item.code === code)
  const parent = label?.parentTag
  const primary = parent && labels.find(item => item.code === parent)
  return label?.color || primary?.color || inks[tagTone(parent || code)] || inks['tone-neutral']
}

export function annotationStyle(code, labels) {
  return {
    '--tone-fg': annotationColor(code, labels),
    '--tone-bg': 'color-mix(in srgb, var(--tone-fg) 17%, white)'
  }
}
