package com.npjourney.journey.integration;

import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 전 API 권한 표 테스트(common.security)가 쓰는 시나리오 빌더. 세션 행·Journey 삽입 픽스처가 이 패키지의 비공개 멤버
 * ({@code SessionRow.full()} 등)라 여기서 감싸 {@link World} 로 내보낸다. 기존 클래스는 수정하지 않고 위임만 한다.
 *
 * <p>World 는 호출마다 새 사용자·세션·Journey 라서 테스트끼리 상태를 공유하지 않는다(Handoff 6.3: 행 정리 없음).
 */
public abstract class PermissionScenarioSupport extends ManageIntegrationSupport {

	@Autowired
	private AppUserRepository appUserRepository;
	@Autowired
	private PasswordEncoder passwordEncoder;

	/** 모든 테스트가 같은 비밀번호 해시를 쓰도록 한 번만 계산한다. */
	private static String memberPasswordHash;

	/**
	 * 한 시나리오에 필요한 사람·대상 모음.
	 *
	 * @param ownerUserId 소유자(게스트)와 그 토큰
	 * @param strangerUserId 타인(게스트)과 토큰
	 * @param strangerMemberToken 타인(회원)의 토큰. loginId/비밀번호는 {@code memberLoginId} 와 {@link #PASSWORD}
	 * @param ghostToken 서명은 유효하지만 sub 가 DB 에 없는 토큰
	 * @param sessionId 소유자의 세션(조회·보완 대상)
	 * @param createSessionId 소유자의 또 다른 세션(JRN-01 생성 입력)
	 * @param journeyId 소유자의 계획중 Journey(항목 5개, 항목 3번 id 는 itemId)
	 * @param photoId 소유자 Journey 의 사진(UNMATCHED, 메모 없음). PHO-03·04 대상
	 * @param poiId 참조 데이터의 공개 장소(LOCAL_POI) id. 장소 상세·보강(PLC) 대상(읽기만 한다)
	 * @param foreignJourneyId 타인이 소유한 Journey, {@code foreignItemId} 는 그 Journey 의 첫 항목 id(소유자의 경로에 끼워 넣는 용)
	 * @param secrets 타인에게 보이면 안 되는 문자열(소유자 userId·토큰·세션 id·title·장소명)
	 */
	public record World(String ownerUserId, String ownerToken, String strangerUserId, String strangerToken,
			String strangerMemberUserId, String strangerMemberToken, String ghostToken, String memberLoginId,
			String sessionId, String createSessionId, long themeId, String journeyId, String itemId,
			String photoId, long poiId, String foreignJourneyId, String foreignItemId, List<String> secrets) {
	}

	protected World newWorld() throws Exception {
		EditCase editCase = newFullCase();
		Caller owner = editCase.owner();
		Caller stranger = newGuest();
		String memberLoginId = "m" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
		AppUser member = appUserRepository
				.save(AppUser.createMember(UUID.randomUUID().toString(), memberLoginId, memberPasswordHash()));
		String createSessionId = insertSessionRow(owner.userId(), SessionRow.full());
		String itemId = Long.toString(editCase.journey().itemId(3));
		String photoId = insertPhotoRow(editCase.journey().id());
		UUID foreignJourney = insertJourney(stranger.userId(), null, LABEL_PLANNING);
		String foreignItemId = Long.toString(itemRows(foreignJourney.toString()).get(0).itemId());
		List<String> secrets = new ArrayList<>(List.of(owner.userId(), owner.token(), editCase.sessionId(),
				createSessionId, "내장산 국립공원 당일여행"));
		EditFixtures.spots().forEach(spot -> secrets.add(spot.name()));
		return new World(owner.userId(), owner.token(), stranger.userId(), stranger.token(), member.getUserId(),
				JwtTestSupport.validToken(member.getUserId(), false), JwtTestSupport.validToken(
						UUID.randomUUID().toString(), true), memberLoginId, editCase.sessionId(), createSessionId,
				newTheme(), editCase.journey().id(), itemId, photoId, existingPoiId(), foreignJourney.toString(),
				foreignItemId,
				List.copyOf(secrets));
	}

	/**
	 * 장소 상세·보강 대상 LOCAL_POI(마이그레이션이 넣은 참조 데이터 중 가장 작은 poi_id). 행을 새로 넣지 않는다:
	 * 커밋되는 장소 행이 생기면 후보 검색 테스트(현재 시드 기준)의 결과가 달라진다.
	 */
	private long existingPoiId() {
		Long poiId = jdbc.queryForObject("select min(poi_id) from local_poi", Long.class);
		if (poiId == null) {
			throw new IllegalStateException("local_poi 참조 데이터가 없다(마이그레이션 시드 확인)");
		}
		return poiId;
	}

	/** journeyId 에 UNMATCHED 사진 한 행을 넣고 photo_id 를 돌려준다(PHO-01 을 거치지 않는다). */
	private String insertPhotoRow(String journeyId) {
		Long photoId = jdbc.queryForObject("insert into photo (journey_id, file_url) values (cast(? as uuid), ?) "
				+ "returning photo_id", Long.class, journeyId, "/uploads/photos/" + UUID.randomUUID() + ".jpg");
		return String.valueOf(photoId);
	}

	/** BCrypt 는 느려서 한 번만 해시하고 모든 회원이 같은 비밀번호 해시를 쓴다. */
	private synchronized String memberPasswordHash() {
		if (memberPasswordHash == null) {
			memberPasswordHash = passwordEncoder.encode(PASSWORD);
		}
		return memberPasswordHash;
	}

	/**
	 * 요청이 DB 를 바꾸지 않았음을 비교하기 위한 지문: Journey(헤더·항목·편집 이력·이벤트 id)·세션 행·소유자의
	 * 프로필·계정 행과 소유자 기준 행 수. 다른 사용자의 비동기 작업이 섞이지 않도록 소유자·대상 한정으로만 센다.
	 */
	protected String fingerprint(World world) {
		StringBuilder state = new StringBuilder(stateOf(world.journeyId()));
		state.append(jdbc.queryForList("select * from session_condition where user_id = ? order by session_id",
				world.ownerUserId()));
		state.append(jdbc.queryForList("select * from user_profile where user_id = ?", world.ownerUserId()));
		state.append(jdbc.queryForList("select user_id, is_guest, login_id from app_user where user_id = ?",
				world.ownerUserId()));
		state.append(jdbc.queryForList("select journey_id from journey where user_id = ? order by journey_id",
				world.ownerUserId()));
		state.append(eventRowsOfUser(world.ownerUserId()));
		state.append(jdbc.queryForList("select * from photo where journey_id = cast(? as uuid) order by photo_id",
				world.journeyId()));
		return state.toString();
	}
}
