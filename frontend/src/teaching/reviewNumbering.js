import { remapPropositionReferences } from '../utils/annotationEdits'
import { relationMemberIds } from '../utils/reviewHelpers'
import { buildPropIdMap, spanIoU } from './diagnosticEngine'

function normalizeRelationMembers(rel, ref) {
  return relationMemberIds(rel).map(ref)
}

function relationSignature(rel, ref) {
  const type = String(rel?.type || rel?.relationType || '').toUpperCase()
  const members = normalizeRelationMembers(rel, ref)
  const ordered = ['J', 'I'].includes(type) ? [...members].sort() : members
  return `${type}(${ordered.join(',')})`
}

function relationMemberSetKey(rel, ref) {
  return [...new Set(normalizeRelationMembers(rel, ref))].sort().join('|')
}

function mapRelationIds(relations, standardRelations, propIds) {
  const relIds = new Map()
  if (!relations.length) return relIds

  const stdRels = standardRelations || []
  const reserved = new Set(stdRels.map(r => r.relId).filter(Boolean))
  const used = new Set()
  let last = 0
  const trackMax = id => {
    if (/^R\d+$/.test(id)) last = Math.max(last, Number(id.slice(1)))
  }
  for (const id of reserved) trackMax(id)

  for (const r of relations) {
    if (!r?.relId || /^T\d+$/.test(r.relId)) continue
    relIds.set(r.relId, r.relId)
    used.add(r.relId)
    trackMax(r.relId)
  }

  const ref = id => relIds.get(id) || propIds.get(id) || id
  const stdRef = id => id

  // Map T-prefixed relations in dependency order so nested references resolve before parent relations.
  const pending = relations.filter(r => r?.relId && !relIds.has(r.relId))
  const pendingIds = new Set(pending.map(r => r.relId))
  const ordered = []
  const remaining = [...pending]
  while (remaining.length) {
    const idx = remaining.findIndex(r => relationMemberIds(r).every(m => !pendingIds.has(m)))
    const [next] = remaining.splice(idx >= 0 ? idx : 0, 1)
    ordered.push(next)
    pendingIds.delete(next.relId)
  }

  for (const r of ordered) {
    const sig = relationSignature(r, ref)
    const setKey = relationMemberSetKey(r, ref)
    let matched = stdRels.find(s => s?.relId && !used.has(s.relId) && relationSignature(s, stdRef) === sig)
    if (!matched && setKey) {
      matched = stdRels.find(s => s?.relId && !used.has(s.relId) && relationMemberSetKey(s, stdRef) === setKey)
    }
    let id = matched?.relId
    if (!id) {
      const candidate = r.relId.replace(/^T(?=\d+$)/, 'R')
      id = used.has(candidate) || reserved.has(candidate) ? 'R' + ++last : candidate
    }
    used.add(id)
    trackMax(id)
    relIds.set(r.relId, id)
  }
  return relIds
}

// Reserve missed IDs and match by span, since S36 need not correspond to P36,
// and unify legacy T-prefixed student relation IDs to R-prefixed IDs.
export function reviewNumbering(answer, standard = [], hints = [], standardRelations = []) {
  const props = answer?.propositions || []
  const rels = answer?.relations || []
  const ids = new Map()
  if (!props.length && !rels.length) return { answer, ids }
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

  const relIds = mapRelationIds(rels, standardRelations, ids)
  const allIds = new Map([...ids, ...relIds])
  const propsUnchanged = props.every(p => (allIds.get(p.propId) || p.propId) === p.propId)
  const relsUnchanged = rels.every(r => (allIds.get(r.relId) || r.relId) === r.relId)
  if (propsUnchanged && relsUnchanged) return { answer, ids: allIds }

  const copy = {
    ...answer,
    propositions: props.map(p => ({ ...p, propId: allIds.get(p.propId) || p.propId })),
    relations: rels.map(r => ({ ...r }))
  }
  remapPropositionReferences(copy, allIds)
  return { answer: copy, ids: allIds }
}

export function reviewDisplay(item, snapshot, standard, answered, standardRelations = []) {
  const { answer, ids } = reviewNumbering(snapshot, standard, item.segmentHints, standardRelations)
  const ref = id => ids.get(id) || id
  const rewrite = text => typeof text === 'string' ? text.replace(/\b[ST]\d+\b/g, token => ref(token)) : text
  const extra = item.sourceKind === 'answer'
  const propId = extra ? ref(item.targetPropId) : item.targetPropId
  const relId = item.relId ? ref(item.relId) : item.relId
  let headline = item.headline
  if (item.category === 'extra' && item.targetPropId) {
    headline = item.headline.replace(item.targetPropId, propId)
  } else if (item.isRel && item.isExtra && item.relId) {
    headline = item.headline.replace(item.relId, relId)
  } else {
    headline = rewrite(item.headline)
  }
  let miniGraph = item.miniGraph
  if (miniGraph) {
    const rel = miniGraph.studentRel
    miniGraph = {
      ...miniGraph,
      members: extra
        ? (miniGraph.members || []).map(m => ({ ...m, propId: ref(m.propId) }))
        : miniGraph.members,
      studentRel: rel && {
        ...rel,
        relId: ref(rel.relId),
        members: (rel.members || []).map(ref)
      }
    }
  }
  const advice = rewrite(item.advice)
  const explanation = rewrite(item.drill?.explanation)
  const preview = rewrite(item.preview)
  const props = answer?.propositions || []
  const missed = item.stdProp
  if (answered && answer && item.category === 'missed' && missed?.endPos > missed?.startPos &&
      !props.some(p => p.propId === propId || spanIoU(p, missed) > 0)) {
    return {
      answer: { ...answer, propositions: [...props, missed].sort((a, b) => a.startPos - b.startPos) },
      target: propId, headline, miniGraph, advice, explanation, preview
    }
  }
  const target = miniGraph?.studentRel?.relId ||
    props.find(p => p.propId === propId)?.propId ||
    miniGraph?.members?.find(m => props.some(p => p.propId === m.propId))?.propId || ''
  return { answer, target, headline, miniGraph, advice, explanation, preview }
}
