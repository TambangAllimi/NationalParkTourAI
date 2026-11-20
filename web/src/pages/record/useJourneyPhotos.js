import { useCallback, useEffect, useState } from 'react'

import { listJourneyPhotos } from '../../api/journeyRecordApi.js'

/*
  실제 모드 사진 목록 불러오기 (R-1 · M-1 · R-2 공통, PHO-05 GET)
  mock 모드 화면은 이 훅을 쓰지 않고 기존 임시 보관함(peekJourneyRecord · getJourneyRecord)을 그대로 써요.

  돌려주는 값
    status: 'idle' | 'loading' | 'ready' | 'error'
    photos: 서버 사진 목록 (toPhotoView 모양). 불러오기 전 · 실패하면 []
    error, retry()
    replacePhotos(updater): 업로드 · 연결 · 메모 성공 응답으로 목록을 고쳐요(같은 여행일 때만)

  다른 여행으로 바뀌면 이전 여행의 늦은 응답은 버려요(AbortController + 여행 id로 결과를 구분).
*/
export function useJourneyPhotos(journeyId, { enabled = true } = {}) {
  const [reloadCount, setReloadCount] = useState(0)
  const [result, setResult] = useState({ key: null, journeyId: null, photos: [], error: null })
  const requestKey = `${journeyId}|${reloadCount}`
  const active = Boolean(enabled && journeyId)

  useEffect(() => {
    if (!active) return undefined
    const controller = new AbortController()
    listJourneyPhotos(journeyId, { signal: controller.signal })
      .then((photos) => {
        if (!controller.signal.aborted) setResult({ key: requestKey, journeyId, photos, error: null })
      })
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ key: requestKey, journeyId, photos: [], error })
      })
    return () => controller.abort()
  }, [active, journeyId, requestKey])

  const retry = useCallback(() => setReloadCount((count) => count + 1), [])

  // 다른 여행의 결과가 섞이지 않게 journeyId를 확인하고 고쳐요
  const replacePhotos = useCallback(
    (targetJourneyId, updater) =>
      setResult((prev) =>
        prev.journeyId === targetJourneyId && !prev.error ? { ...prev, photos: updater(prev.photos) } : prev,
      ),
    [],
  )

  if (!active) return { status: 'idle', photos: [], error: null, retry, replacePhotos }
  const loaded = result.key === requestKey ? result : null
  if (!loaded) return { status: 'loading', photos: [], error: null, retry, replacePhotos }
  if (loaded.error) return { status: 'error', photos: [], error: loaded.error, retry, replacePhotos }
  return { status: 'ready', photos: loaded.photos, error: null, retry, replacePhotos }
}

// 같은 photoId는 새 값으로 바꾸고, 없던 사진은 뒤에 붙여요 (서버 순서: 촬영 시각 → photoId)
export function upsertPhotos(list, incoming) {
  const byId = new Map(list.map((photo) => [photo.photoId, photo]))
  for (const photo of incoming) byId.set(photo.photoId, photo)
  return [...byId.values()].sort(comparePhotos)
}

function comparePhotos(a, b) {
  if (a.takenAt && b.takenAt && a.takenAt !== b.takenAt) return Date.parse(a.takenAt) - Date.parse(b.takenAt)
  if (a.takenAt && !b.takenAt) return -1
  if (!a.takenAt && b.takenAt) return 1
  return a.photoId - b.photoId
}
