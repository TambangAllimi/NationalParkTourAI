package com.npjourney.journey.integration;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 장소 표·PLACE_NOT_FOUND·호출 기록·예외를 지정하는 PlaceResolver 스텁(Handoff 6.0 (c)). 기본 장소는
 * {@link EditFixtures#spots()} 9곳이고, 표에 없으면 위임 대상(통합: FakePlaceResolver)이나 PLACE_NOT_FOUND 다.
 * Fake 장소가 6곳뿐이라 일정에 쓸 추가 장소는 이 스텁으로 만든다.
 */
public final class ScriptablePlaceResolver implements PlaceResolver {

	/** 호출 기록(호출 시점의 트랜잭션 여부 포함). */
	public record Call(PlaceType placeType, Long placeRefId, boolean transactionActive) {
	}

	private record Key(PlaceType placeType, Long placeRefId) {
	}

	private final PlaceResolver delegate;
	private final Map<Key, PlaceCandidateDto> places = new ConcurrentHashMap<>();
	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private volatile RuntimeException failure;
	private volatile Runnable beforeResolve;

	private ScriptablePlaceResolver(PlaceResolver delegateOrNull) {
		this.delegate = delegateOrNull;
		reset();
	}

	/** 장소 9곳만 아는 스텁. 그 밖은 PLACE_NOT_FOUND. */
	public static ScriptablePlaceResolver withSpots() {
		return new ScriptablePlaceResolver(null);
	}

	/** 장소 9곳 + 표에 없으면 delegate 로 위임한다(통합 컨텍스트에서 Fake 장소 6곳을 유지). */
	public static ScriptablePlaceResolver withDelegate(PlaceResolver delegate) {
		return new ScriptablePlaceResolver(delegate);
	}

	public ScriptablePlaceResolver put(PlaceCandidateDto place) {
		places.put(new Key(place.placeType(), place.placeRefId()), place);
		return this;
	}

	public void failWith(RuntimeException exception) {
		this.failure = exception;
	}

	/** 조회 직전에 실행할 동작(동시 요청을 같은 지점에서 만나게 하는 동기화용). reset() 이 지운다. */
	public void beforeResolve(Runnable hook) {
		this.beforeResolve = hook;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public int callCount() {
		return calls.size();
	}

	/** 기록·예외를 지우고 장소 표를 기본 9곳으로 되돌린다. */
	public void reset() {
		calls.clear();
		failure = null;
		beforeResolve = null;
		places.clear();
		EditFixtures.spots().forEach(spot -> put(spot.candidate()));
	}

	@Override
	public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
		calls.add(new Call(placeType, placeRefId, TransactionSynchronizationManager.isActualTransactionActive()));
		Runnable hook = beforeResolve;
		if (hook != null) {
			hook.run();
		}
		RuntimeException current = failure;
		if (current != null) {
			throw current;
		}
		PlaceCandidateDto found = places.get(new Key(placeType, placeRefId));
		if (found != null) {
			return found;
		}
		if (delegate != null) {
			return delegate.resolve(placeType, placeRefId);
		}
		throw new BusinessException(ErrorCode.PLACE_NOT_FOUND);
	}
}
