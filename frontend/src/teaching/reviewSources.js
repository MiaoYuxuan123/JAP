import client from '../api/client'
import { isFullScore } from './reportNavigation'

export const practiceModes = {
  SEGMENTATION: '文本切割', ELEMENT_QUIZ: '要素定性', RELATION_PUZZLE: '关系拼图', FULL_GRAPH: '综合解构'
}
export async function loadReviewCenter(source = 'all') {
  const [tasksResult, practiceResult] = await Promise.allSettled([
    source === 'practice' ? null : client.get('/teaching/mistakes/review-center'),
    source === 'teaching' ? null : client.get('/teaching/practice/center')
  ])
  const failed = [tasksResult, practiceResult].filter(result => result.status === 'rejected')
  if (failed.length === 2 || (failed.length && source !== 'all')) throw failed[0].reason
  const missing = tasksResult.status === 'rejected' ? '教学任务' : practiceResult.status === 'rejected' ? '自主练习' : ''
  const formal = tasksResult.value
  const practice = practiceResult.value
  const cases = (formal?.cases || []).filter(c => !(isFullScore(c.latestScore) && Number(c.latestVersion) === 1))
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
      practice: { origin: p.origin, mode: p.mode, caseCode: p.caseCode, materialId: p.materialId }
    })
  }
  for (const record of practice?.reviews || []) {
    const key = [record.origin, record.attemptId, 0, record.diagnosticKey].join(':')
    reviews[key] = { ...record, submissionId: record.attemptId, lastPassed: Number(record.lastPassed) === 1 }
  }
  return { cases, reviews, missing }
}
