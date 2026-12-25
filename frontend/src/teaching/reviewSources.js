import client from '../api/client'
import { isFullScore } from './reportNavigation'

import { modeName, trainModeMap } from './taskPresentation'

export const practiceModes = Object.fromEntries(Object.values(trainModeMap).map(mode => [mode, modeName(mode)]))
export async function loadReviewCenter(source = 'all') {
  const [tasksResult, practiceResult, materialsResult] = await Promise.allSettled([
    source === 'practice' ? null : client.get('/teaching/mistakes/review-center'),
    source === 'teaching' ? null : client.get('/teaching/practice/center'),
    client.get('/teaching/materials')
  ])
  const failed = [tasksResult, practiceResult].filter(result => result.status === 'rejected')
  if (failed.length === 2 || (failed.length && source !== 'all')) throw failed[0].reason
  const missing = tasksResult.status === 'rejected' ? '教学任务' : practiceResult.status === 'rejected' ? '自主练习' : ''
  const formal = tasksResult.value
  const practice = practiceResult.value
  const materials = materialsResult.status === 'fulfilled' && Array.isArray(materialsResult.value) ? materialsResult.value : []

  const matById = new Map()
  const matByCode = new Map()
  const matByTitle = new Map()
  for (const m of materials) {
    if (m.id != null) matById.set(String(m.id), m)
    if (m.seedCode) matByCode.set(String(m.seedCode), m)
    if (m.title) matByTitle.set(String(m.title).trim(), m)
  }
  const resolveTags = (item) => {
    if (Array.isArray(item.tags) && item.tags.length) return item.tags
    const hit = (item.materialId != null && matById.get(String(item.materialId)))
      || (item.caseCode && matByCode.get(String(item.caseCode)))
      || (item.caseTitle && matByTitle.get(String(item.caseTitle).trim()))
      || (item.title && matByTitle.get(String(item.title).trim()))
    return Array.isArray(hit?.tags) ? hit.tags : []
  }

  const cases = (formal?.cases || [])
    .filter(c => !(isFullScore(c.latestScore) && Number(c.latestVersion) === 1))
    .map(c => ({ ...c, tags: resolveTags(c) }))
  const reviews = { ...formal?.reviews }
  for (const p of practice?.cases || []) {
    if ((!p.issues?.length || isFullScore(p.totalScore)) && !p.previouslyIncorrect) continue
    const scopeKey = p.origin + ':' + p.id
    cases.push({
      scopeKey, assignmentId: scopeKey, assignmentCaseId: 0,
      assignmentTitle: '自主练习 · ' + (practiceModes[p.mode] || p.mode),
      caseTitle: p.title, latestVersion: p.version, latestScore: p.totalScore,
      latestSubmissionId: p.id, allowRetry: p.available, body: p.body, standard: p.standard,
      latestAnswer: p.answer, latestIssues: p.issues, previouslyIncorrect: p.previouslyIncorrect,
      mode: p.mode === 'ELEMENT_QUIZ' ? 'LABEL' : p.mode,
      tags: resolveTags(p),
      practice: { origin: p.origin, mode: p.mode, caseCode: p.caseCode, materialId: p.materialId }
    })
  }
  for (const record of practice?.reviews || []) {
    const key = [record.origin, record.attemptId, 0, record.diagnosticKey].join(':')
    reviews[key] = { ...record, submissionId: record.attemptId, lastPassed: Number(record.lastPassed) === 1 }
  }
  return { cases, reviews, missing }
}
