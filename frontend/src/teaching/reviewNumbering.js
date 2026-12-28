import { remapPropositionReferences } from '../utils/annotationEdits'
import { buildPropIdMap, spanIoU } from './diagnosticEngine'

// Reserve missed IDs and match by span, since S36 need not correspond to P36.
export function reviewNumbering(answer, standard = [], hints = []) {
  const props = answer?.propositions || []
  const ids = new Map()
  if (!props.length) return { answer, ids }
  const reserved = new Set(standard.map(p => p.propId))
  const excluded = new Set()
  for (const { student, standard: reference } of hints) {
    if (reference) {
      reserved.add(reference)
      excluded.add(reference)
    }
    if (student) ids.set(student, reference)
  }
  const matches = buildPropIdMap(standard.filter(p => !excluded.has(p.propId)),
    props.filter(p => !ids.has(p.propId)), false)
  for (const [student, reference] of matches) ids.set(student, reference)

  const used = new Set(ids.values())
  const byId = new Map(standard.map(p => [p.propId, p]))
  let last = 0
  for (const id of reserved) if (/^P\d+$/.test(id)) last = Math.max(last, Number(id.slice(1)))
  for (const p of props) {
    const { propId } = p
    if (ids.get(propId)) continue
    const candidate = propId.replace(/^S(?=\d+$)/, 'P')
    const reference = byId.get(candidate)
    const sameText = reference && p.text && p.text === reference.text && !excluded.has(candidate) && !ids.has(propId)
    const id = used.has(candidate) || (reserved.has(candidate) && !sameText) ? 'P' + ++last : candidate
    used.add(id)
    if (/^P\d+$/.test(id)) last = Math.max(last, Number(id.slice(1)))
    ids.set(propId, id)
  }
  if (props.every(p => ids.get(p.propId) === p.propId)) return { answer, ids }
  const copy = { ...answer, relations: answer.relations || [],
    propositions: props.map(p => ({ ...p, propId: ids.get(p.propId) })) }
  remapPropositionReferences(copy, ids)
  return { answer: copy, ids }
}

export function reviewDisplay(item, snapshot, standard, answered) {
  const { answer, ids } = reviewNumbering(snapshot, standard, item.segmentHints)
  const ref = id => ids.get(id) || id
  const extra = item.sourceKind === 'answer'
  const propId = extra ? ref(item.targetPropId) : item.targetPropId
  const headline = item.category === 'extra' ? item.headline.replace(item.targetPropId, propId) : item.headline
  let miniGraph = item.miniGraph
  if (extra && miniGraph) {
    const rel = miniGraph.studentRel
    miniGraph = { ...miniGraph,
      members: miniGraph.members.map(m => ({ ...m, propId: ref(m.propId) })),
      studentRel: rel && { ...rel, members: rel.members.map(ref) } }
  }
  const props = answer?.propositions || []
  const missed = item.stdProp
  if (answered && answer && item.category === 'missed' && missed?.endPos > missed?.startPos &&
      !props.some(p => p.propId === propId || spanIoU(p, missed) > 0)) {
    return { answer: { ...answer, propositions: [...props, missed].sort((a, b) => a.startPos - b.startPos) },
      target: propId, headline, miniGraph }
  }
  const target = miniGraph?.studentRel?.relId ||
    props.find(p => p.propId === propId)?.propId ||
    miniGraph?.members.find(m => props.some(p => p.propId === m.propId))?.propId || ''
  return { answer, target, headline, miniGraph }
}
