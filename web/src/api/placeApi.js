// The default request uses the same token key as the team's apiClient.js.
// Existing frontends may instead call createPlaceApi(apiRequest) to share their error handling.
async function request(path, { signal } = {}) {
  let token
  try { token = globalThis.localStorage?.getItem('npjourney.accessToken') } catch { /* no stored session */ }
  const response = await fetch(path, {
    headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    signal,
  })
  const result = await response.json()
  if (!response.ok || !result.success) {
    const error = new Error(result.error?.message || '장소 정보를 불러오지 못했습니다.')
    error.code = result.error?.code || `HTTP_${response.status}`
    error.status = response.status
    throw error
  }
  return result.data
}

function url(path, params) {
  const query = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') query.set(key, String(value))
  })
  return `${path}${query.size ? `?${query}` : ''}`
}

export function createPlaceApi(apiRequest = request) {
  return {
    searchNaverPlaces({ query, display = 5, sort = 'random', signal }) {
      return apiRequest(url('/api/v1/places/search', { query, display, sort }), { signal })
    },
    getMapPlaces({ region, category, query, minLat, minLng, maxLat, maxLng, page = 0, size = 100, signal }) {
      return apiRequest(url('/api/v1/places/map', {
        region, category, query, minLat, minLng, maxLat, maxLng, page, size,
      }), { signal })
    },
    // PLC-01 shape is an array, matching the existing local-content screen contract.
    getLocalContents({ journeyId, category, page = 0, size = 100, signal }) {
      if (!journeyId) return Promise.reject(new Error('여행 일정 ID가 필요합니다.'))
      return apiRequest(url('/api/v1/places/local', { journeyId, category, page, size }), { signal })
    },
    getPlaceDetail(placeType, placeRefId, { signal } = {}) {
      return apiRequest(`/api/v1/places/${encodeURIComponent(placeType)}/${encodeURIComponent(placeRefId)}`, { signal })
    },
    getPlaceEnrichment(poiId, { signal } = {}) {
      return apiRequest(`/api/v1/places/LOCAL_POI/${encodeURIComponent(poiId)}/enrichment`, { signal })
    },
  }
}

// Only verified coordinates become markers. External search results have no DB poiId.
export function toPlaceMarkers(items, { external = false } = {}) {
  return items.filter((item) => item.mapAvailable === true
    && typeof item.lat === 'number' && Number.isFinite(item.lat)
    && typeof item.lng === 'number' && Number.isFinite(item.lng)
    && item.lat >= -90 && item.lat <= 90 && item.lng >= -180 && item.lng <= 180
    && !(item.lat === 0 && item.lng === 0))
    .map((item) => ({
      ...(external ? {} : { placeType: 'LOCAL_POI', placeRefId: item.poiId }),
      name: item.name, category: item.category, address: item.roadAddress || item.address,
      lat: item.lat, lng: item.lng,
      ...(external ? { link: item.link, naverSearchUrl: item.naverSearchUrl } : {}),
    }))
}

export const placeApi = createPlaceApi()
