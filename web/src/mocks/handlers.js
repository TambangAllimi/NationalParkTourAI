import { http, HttpResponse } from 'msw'

export const handlers = [
  http.get('/api/test', () => {
    return HttpResponse.json({
      message: 'MSW is working!',
    })
  }),

  http.post('/api/v1/journeys', () => {
    return HttpResponse.json({
      journeyId: 101,
      title: '내장산 가을 단풍 힐링 여행',
      summary: '자연을 온전히 느끼며 걷는 여유로운 당일 코스입니다.',
      items: [
        {
          itemId: 1,
          itemOrder: 1,
          itemType: 'COURSE',
          name: '내장산 우화정 단풍길',
          category: '탐방',
          lat: 35.4921,
          lng: 126.8923,
          startTime: '10:00',
          durationMinutes: 60,
          source: '국립공원공단 공식자료',
        },
        {
          itemId: 2,
          itemOrder: 2,
          itemType: 'LOCAL_POI',
          name: '정읍 산채정식 명가',
          category: '식음',
          lat: 35.5011,
          lng: 126.885,
          startTime: '11:20',
          durationMinutes: 70,
          travelTimeMinutes: 20,
          transport: 'CAR',
          source: '지역조사자료',
        },
      ],
    })
  }),
]