import {
  ACHIEVEMENT_COLLECTION,
  ACHIEVEMENT_TRACKS,
  DIMENSION_META,
  TRACK_THRESHOLDS,
  computeStageTitle,
  formatShortDate,
  modeLabel,
  normalizeEventId,
  parseSubmittedAtMs,
  resolveDocumentKey,
  resolveEventDimensions,
  resolvePracticeGroup,
  resolvePrimaryDimension,
  resolveRawId,
  scoreOf,
  shortenTitle
} from './literacyMetrics'

/**
 * 合并去重并按真实提交时间、来源、来源内 ID 进行确定性升序排序（从早到晚）
 */
export function normalizeAndSortEvents(rawEvents = [], assignmentMap = new Map()) {
  const dedup = new Map()
  for (let i = 0; i < rawEvents.length; i++) {
    const row = rawEvents[i]
    if (!row) continue
    const eventId = normalizeEventId(row, i)
    const source = row.source === 'TEACHING' ? 'TEACHING' : row.source === 'PRACTICE' ? 'PRACTICE' : 'TRAINING'
    const rawId = resolveRawId(row, i)
    const submittedAtMs = parseSubmittedAtMs(row.submittedAt, row.submittedAtMs)
    const groupInfo = resolvePracticeGroup(row, i)
    const dimensions = resolveEventDimensions(row)
    const primaryDimension = resolvePrimaryDimension(row)

    let allowRetry = source === 'TRAINING' ? Boolean(row.caseCode) : source === 'PRACTICE' ? Boolean(row.materialId != null) : Boolean(row.allowRetry)
    let archived = Boolean(row.archived)
    let overdue = Boolean(row.overdue)
    if (source === 'TEACHING' && row.assignmentId != null) {
      const assign = assignmentMap.get(String(row.assignmentId))
      if (assign) {
        allowRetry = Boolean(assign.allowRetry)
        archived = Boolean(assign.archived)
        overdue = Boolean(assign.overdue)
      }
    }

    const normalized = {
      ...row,
      eventId,
      source,
      rawId,
      submittedAtMs,
      shortDate: formatShortDate(row.submittedAt),
      groupId: groupInfo.groupId,
      canCompareGroup: groupInfo.canCompare,
      unresolvedCase: groupInfo.unresolvedCase,
      docKey: resolveDocumentKey(row, groupInfo.groupId),
      dimensions,
      primaryDimension,
      totalScore: scoreOf(row.totalScore),
      elementScore: scoreOf(row.elementScore),
      relationScore: scoreOf(row.relationScore),
      structureScore: scoreOf(row.structureScore),
      allowRetry,
      archived,
      overdue,
      canRevise:
        source === 'TEACHING'
          ? Boolean(allowRetry && !archived && !overdue && row.assignmentId != null)
          : source === 'PRACTICE'
            ? Boolean(row.materialId != null)
            : Boolean(row.caseCode)
    }

    // Prefer richer payload if same eventId appears in both dashboard & paginated events
    const prev = dedup.get(eventId)
    if (!prev || (normalized.submittedAtMs > prev.submittedAtMs) || (normalized.effectiveAssignmentCaseId != null && prev.effectiveAssignmentCaseId == null)) {
      dedup.set(eventId, normalized)
    }
  }

  return [...dedup.values()].sort((a, b) => {
    if (a.submittedAtMs !== b.submittedAtMs) return a.submittedAtMs - b.submittedAtMs
    if (a.source !== b.source) return a.source.localeCompare(b.source)
    return a.rawId - b.rawId
  })
}

/**
 * 严格按 asOfEventId 截断事件，不泄露任何未来提交
 */
export function sliceEventsAsOf(sortedEvents = [], asOfEventId = null) {
  if (!sortedEvents.length) return []
  if (!asOfEventId) return sortedEvents
  const idx = sortedEvents.findIndex((e) => e.eventId === asOfEventId)
  if (idx < 0) return sortedEvents
  return sortedEvents.slice(0, idx + 1)
}

/**
 * 基于可见事件（严格 <= asOfEventId）计算能力口径：
 * - element / relation / structure 仅按有实训依据的事件统计；区分真实 0 分与待评估
 * - evaluation（抗辩审视）严禁拿前三项均值充数，仅统计有反驳关系(A)证据的案例数
 */
export function computeDimensionsAsOf(visibleEvents = [], { profile = null, isLatest = true, hasMoreHistory = false } = {}) {
  const sums = { element: 0, relation: 0, structure: 0 }
  const counts = { element: 0, relation: 0, structure: 0 }
  const caseSets = { element: new Set(), relation: new Set(), structure: new Set(), evaluation: new Set() }

  for (const ev of visibleEvents) {
    for (const d of ev.dimensions) {
      caseSets[d]?.add(ev.groupId)
    }
    const mode = String(ev.trainingMode || '').toUpperCase()
    const isTraining = ev.source === 'TRAINING'
    if (ev.elementScore != null && (mode === 'LABEL' || mode === 'ELEMENT_QUIZ' || mode === 'FULL_GRAPH' || (isTraining && ev.dimensions.includes('element')))) {
      sums.element += ev.elementScore
      counts.element += 1
    }
    if (ev.relationScore != null && (mode === 'RELATION' || mode === 'RELATION_PUZZLE' || mode === 'FULL_GRAPH' || (isTraining && ev.dimensions.includes('relation')))) {
      sums.relation += ev.relationScore
      counts.relation += 1
    }
    if (ev.structureScore != null && (mode === 'SEGMENTATION' || mode === 'FULL_GRAPH' || (isTraining && ev.dimensions.includes('structure')))) {
      sums.structure += ev.structureScore
      counts.structure += 1
    }
  }

  return DIMENSION_META.map((meta) => {
    const caseCount = caseSets[meta.key].size
    if (meta.key === 'evaluation') {
      // 第四支「抗辩审视」严禁伪造均分，仅展示反驳关系证据状态
      return {
        ...meta,
        assessed: false,
        hasEvidence: caseCount > 0,
        value: null,
        caseCount,
        isCurrentProfileValue: false
      }
    }

    const fromEvents = counts[meta.key] > 0 ? Math.round(sums[meta.key] / counts[meta.key]) : null
    // 若在最新截面且历史未完全加载，优先使用后端全量统计的 profile 分值，避免近期窗口误导
    const profileKey = `${meta.key}Capability`
    const profileVal = isLatest && hasMoreHistory && profile && profile[profileKey] != null && Number(profile[profileKey]) > 0
      ? scoreOf(profile[profileKey])
      : null

    const value = profileVal != null ? profileVal : fromEvents
    const assessed = value != null
    return {
      ...meta,
      assessed,
      hasEvidence: assessed || caseCount > 0,
      value,
      caseCount,
      isCurrentProfileValue: profileVal != null
    }
  })
}

/**
 * 统一派生流水线：
 * 截断事件 → 聚合案例练习组 → 计算可比版本对与成就 → 计算维度统计 → 校正当前选中案例与版本
 */
export function deriveAtlasState({
  allEvents = [],
  asOfEventId = null,
  focusDimension = null,
  selectedJourneyId = null,
  selectedVersionId = null,
  compareMode = 'previous', // 'previous' | 'first'
  profile = null,
  demoMode = false,
  hasMoreHistory = false
} = {}) {
  const isHistoricalSlice = Boolean(asOfEventId && allEvents.length && allEvents.at(-1)?.eventId !== asOfEventId)
  const visibleEvents = sliceEventsAsOf(allEvents, asOfEventId)
  const cutoffIndex = visibleEvents.length - 1
  const currentEvent = cutoffIndex >= 0 ? visibleEvents[cutoffIndex] : null

  // Group visible events into journeys & compute as-of achievements
  const groupMap = new Map()
  const earned = new Set()
  const dates = new Set()
  const totals = ACHIEVEMENT_TRACKS.map(() => 0)
  const upgrades = ACHIEVEMENT_TRACKS.map(() => [])
  const marks = []

  visibleEvents.forEach((ev, idx) => {
    if (!groupMap.has(ev.groupId)) {
      groupMap.set(ev.groupId, {
        id: ev.groupId,
        index: groupMap.size,
        title: ev.caseTitle || '未命名案例',
        shortTitle: shortenTitle(ev.caseTitle, 8),
        sourceType: ev.source === 'TEACHING' ? 'teaching' : ev.source === 'PRACTICE' ? 'practice' : 'training',
        sourceLabel: ev.source === 'TEACHING' ? '课堂作业' : '自主练习',
        docKey: ev.docKey,
        canCompareGroup: ev.canCompareGroup,
        unresolvedCase: ev.unresolvedCase,
        primaryDimension: ev.primaryDimension,
        dimensionsSet: new Set(ev.dimensions),
        versions: [],
        marks: []
      })
    }

    const group = groupMap.get(ev.groupId)
    for (const d of ev.dimensions) group.dimensionsSet.add(d)

    // Find previous comparable version strictly inside this group (same trainingMode)
    const prevComparable = group.canCompareGroup
      ? [...group.versions].reverse().find((v) => v.trainingMode === ev.trainingMode)
      : null
    const comparable = Boolean(prevComparable)
    const gain = comparable && ev.totalScore != null && prevComparable.totalScore != null
      ? ev.totalScore - prevComparable.totalScore
      : 0

    const evidence = {
      id: group.id,
      eventId: ev.eventId,
      title: group.title,
      before: comparable ? prevComparable.totalScore : null,
      score: ev.totalScore,
      date: String(ev.submittedAt || '').slice(0, 10)
    }
    const newDay = Boolean(evidence.date && !dates.has(evidence.date))
    if (newDay) dates.add(evidence.date)

    const achieved = [
      idx === 0 && !hasMoreHistory,
      ev.dimensions.includes('element'),
      ev.dimensions.includes('relation'),
      ev.trainingMode === 'FULL_GRAPH',
      comparable,
      gain >= 10,
      gain >= 20,
      ev.totalScore != null && ev.totalScore >= 85,
      ev.totalScore === 100,
      !hasMoreHistory && groupMap.size >= 5,
      !hasMoreHistory && groupMap.size >= 10,
      false // resolved after dimensions computed
    ]

    ACHIEVEMENT_COLLECTION.forEach((badge, i) => {
      if (!achieved[i] || earned.has(i)) return
      earned.add(i)
      const mark = { ...badge, ...evidence }
      marks.push(mark)
      group.marks.push(mark)
    })

    const advances = [comparable && gain > 0, ev.totalScore != null && ev.totalScore >= 85, group.versions.length === 0, gain >= 10, newDay]
    ACHIEVEMENT_TRACKS.forEach((track, i) => {
      if (!advances[i]) return
      totals[i]++
      const level = TRACK_THRESHOLDS.indexOf(totals[i]) + 1
      if (!level) return
      upgrades[i].push({ ...track, ...evidence, level, count: totals[i] })
    })

    group.versions.push({
      ...ev,
      gainFromPrev: comparable ? gain : null,
      prevComparableId: prevComparable?.eventId || null
    })
  })

  const dimensions = computeDimensionsAsOf(visibleEvents, {
    profile,
    isLatest: !isHistoricalSlice,
    hasMoreHistory
  })

  const coreDims = dimensions.filter((d) => d.key !== 'evaluation' && d.assessed && d.value != null)
  const coreAverage = coreDims.length
    ? Math.round(coreDims.reduce((sum, d) => sum + d.value, 0) / coreDims.length)
    : null

  if (visibleEvents.length && !earned.has(11) && coreDims.length === 3 && coreDims.every((d) => d.value >= 85)) {
    marks.push({ ...ACHIEVEMENT_COLLECTION[11], title: '要素、涵摄与结构均达 85%+', date: '' })
  }

  // Finalize visible journeys
  const journeys = [...groupMap.values()].map((g) => {
    const latest = g.versions.at(-1)
    const comparableVersions = g.canCompareGroup
      ? g.versions.filter((v) => v.trainingMode === latest.trainingMode)
      : []
    const hasComparableRevision = comparableVersions.length >= 2
    const prevComparable = hasComparableRevision ? comparableVersions.at(-2) : null
    const firstComparable = hasComparableRevision ? comparableVersions[0] : null

    const deltaPrev =
      prevComparable && latest.totalScore != null && prevComparable.totalScore != null
        ? latest.totalScore - prevComparable.totalScore
        : null
    const deltaFirst =
      firstComparable && latest.totalScore != null && firstComparable.totalScore != null
        ? latest.totalScore - firstComparable.totalScore
        : null

    return {
      ...g,
      dimensions: [...g.dimensionsSet],
      latestVersion: latest,
      submissionCount: g.versions.length,
      trainingMode: latest.trainingMode,
      modeLabel: modeLabel(latest.trainingMode),
      latestScore: latest.totalScore,
      latestSubmittedAt: latest.submittedAt,
      latestShortDate: latest.shortDate,
      caseCode: latest.caseCode,
      assignmentId: latest.assignmentId,
      assignmentCaseId: latest.effectiveAssignmentCaseId ?? latest.assignmentCaseId,
      canRevise: !demoMode && latest.canRevise,
      hasComparableRevision,
      comparableVersions,
      prevComparable,
      firstComparable,
      deltaPrev,
      deltaFirst,
      hasImprovement: (deltaPrev != null && deltaPrev > 0) || (deltaFirst != null && deltaFirst > 0)
    }
  })

  // Filter matching journeys for active focusDimension
  const matchingJourneys = focusDimension
    ? journeys.filter((j) => j.dimensions.includes(focusDimension))
    : journeys

  // Reconcile selectedJourney strictly within valid visible scope
  let selectedJourney = null
  if (focusDimension) {
    selectedJourney =
      matchingJourneys.find((j) => j.id === selectedJourneyId) ||
      [...matchingJourneys].sort((a, b) => b.latestVersion.submittedAtMs - a.latestVersion.submittedAtMs)[0] ||
      null
  } else {
    selectedJourney =
      journeys.find((j) => j.id === selectedJourneyId) ||
      (currentEvent ? journeys.find((j) => j.id === currentEvent.groupId) : null) ||
      journeys.at(-1) ||
      null
  }

  // Reconcile selectedVersion strictly <= asOfEventId within selectedJourney
  let selectedVersion = null
  if (selectedJourney) {
    selectedVersion =
      selectedJourney.versions.find((v) => v.eventId === selectedVersionId) ||
      selectedJourney.latestVersion
  }

  // Build active comparable pair for selectedVersion
  let comparePair = null
  let canSwitchToFirstCompare = false
  if (selectedJourney && selectedVersion && selectedJourney.canCompareGroup) {
    const compList = selectedJourney.versions.filter(
      (v) => v.trainingMode === selectedVersion.trainingMode && v.submittedAtMs <= selectedVersion.submittedAtMs
    )
    const curIdx = compList.findIndex((v) => v.eventId === selectedVersion.eventId)
    if (curIdx >= 1) {
      const prevVer = compList[curIdx - 1]
      const firstVer = compList[0]
      canSwitchToFirstCompare = curIdx >= 2 && !hasMoreHistory
      const beforeVer = compareMode === 'first' && canSwitchToFirstCompare ? firstVer : prevVer
      const scoreDelta =
        selectedVersion.totalScore != null && beforeVer.totalScore != null
          ? selectedVersion.totalScore - beforeVer.totalScore
          : null
      comparePair = {
        before: beforeVer,
        after: selectedVersion,
        mode: compareMode === 'first' && canSwitchToFirstCompare ? 'first' : 'previous',
        scoreDelta
      }
    }
  }

  // Find a fallback recent revision case if selected case has only 1 version
  const recentRevisionJourney =
    [...journeys]
      .filter((j) => j.hasComparableRevision && j.id !== selectedJourney?.id)
      .sort((a, b) => b.latestVersion.submittedAtMs - a.latestVersion.submittedAtMs)[0] || null

  // Badges & Tracks
  const badges = ACHIEVEMENT_COLLECTION.map((b) => {
    const ev = marks.find((m) => m.badgeIndex === b.badgeIndex)
    return { ...b, ...ev, earned: Boolean(ev) }
  })
  const achievements = ACHIEVEMENT_TRACKS.map((t, i) => {
    const count = totals[i]
    const records = upgrades[i]
    const level = records.length
    return { ...t, ...records.at(-1), records, count, level, earned: level > 0, next: TRACK_THRESHOLDS[level] }
  })
  const nextAward =
    achievements.filter((a) => a.next).sort((a, b) => (a.next - a.count) - (b.next - b.count))[0] || null

  // Distinct documents count
  const distinctDocCount = new Set(journeys.map((j) => j.docKey)).size

  return {
    isHistoricalSlice,
    cutoffIndex,
    currentEvent,
    visibleEvents,
    journeys,
    matchingJourneys,
    distinctDocCount,
    dimensions,
    coreAverage,
    selectedJourney,
    selectedVersion,
    comparePair,
    canSwitchToFirstCompare,
    recentRevisionJourney,
    honors: marks,
    badges,
    achievements,
    nextAward,
    stageTitle: computeStageTitle(marks.length, journeys.length)
  }
}
