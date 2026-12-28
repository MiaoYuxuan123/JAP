export function usesDecodedReviewOffsets(original, decoded, standard = [], answer = []) {
  if (original === decoded || !answer.length) return false

  // Only use the alternate coordinate system when the stored standard text
  // confirms it and most of the submitted boundaries match that standard.
  const shiftedRanges = new Set()
  for (const { startPos, endPos, text } of standard) {
    if (text && decoded.slice(startPos, endPos) === text && original.slice(startPos, endPos) !== text) {
      shiftedRanges.add(`${startPos}:${endPos}`)
    }
  }
  const matches = answer.filter(({ startPos, endPos }) => shiftedRanges.has(`${startPos}:${endPos}`)).length
  return matches >= 2 && matches > answer.length / 2
}
