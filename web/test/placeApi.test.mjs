import test from 'node:test'
import assert from 'node:assert/strict'
import { createPlaceApi, toPlaceMarkers } from '../src/api/placeApi.js'

test('search parameters preserve Korean and ampersands; cancellation is passed on', async () => {
  const calls = []
  const api = createPlaceApi(async (...args) => { calls.push(args); return { status: 'EMPTY', items: [] } })
  const signal = new AbortController().signal
  await api.searchNaverPlaces({ query: '정읍 & 음식점', signal })
  const parsed = new URL(calls[0][0], 'https://example.com')
  assert.equal(parsed.searchParams.get('query'), '정읍 & 음식점')
  assert.equal(parsed.searchParams.get('display'), '5')
  assert.equal(calls[0][1].signal, signal)
})

test('map pagination and bounds reach the server without invented defaults', async () => {
  let path
  const api = createPlaceApi(async (value) => { path = value; return { items: [], hasNext: false } })
  await api.getMapPlaces({ minLat: 35.5, minLng: 126.8, maxLat: 35.6, maxLng: 126.9, page: 2 })
  const params = new URL(path, 'https://example.com').searchParams
  assert.equal(params.get('minLat'), '35.5')
  assert.equal(params.get('page'), '2')
  assert.equal(params.has('region'), false)
})

test('nearby needs the actual journey and detail paths match the contract', async () => {
  const calls = []
  const api = createPlaceApi(async (path) => { calls.push(path); return [] })
  await assert.rejects(api.getLocalContents({}), /일정 ID/)
  await api.getLocalContents({ journeyId: 'journey-id', category: 'FOOD' })
  await api.getPlaceDetail('LOCAL_POI', 4784)
  await api.getPlaceEnrichment(4784)
  assert.match(calls[0], /journeyId=journey-id/)
  assert.equal(calls[1], '/api/v1/places/LOCAL_POI/4784')
  assert.equal(calls[2], '/api/v1/places/LOCAL_POI/4784/enrichment')
})

test('only coordinate-bearing records become markers and external results get no DB id', () => {
  const good = { poiId: 7, name: '가게', category: 'FOOD', lat: 35.5, lng: 126.9, mapAvailable: true }
  const items = [good, { ...good, lat: null }, { ...good, lat: NaN }, { ...good, mapAvailable: false }]
  assert.equal(toPlaceMarkers(items).length, 1)
  assert.equal(toPlaceMarkers(items)[0].placeRefId, 7)
  assert.equal('placeRefId' in toPlaceMarkers([good], { external: true })[0], false)
})
