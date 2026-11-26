package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Step A'(interpretReplan) 스텁(Handoff 6.0 (a)). 결과·예외·호출 횟수·호출 시점의 트랜잭션 여부를 기록한다.
 * Spring 없는 단위 테스트와, 2차 통합 테스트(@Primary 로 Fake 를 가리는 ReplanPortStubs 설정)가 함께 쓴다.
 * 기본 결과는 빈 목록(Fake 와 같다)이다.
 */
public final class ScriptableConditionExtraction implements ConditionExtraction {

	/** interpretReplan 호출 기록. */
	public record Call(String reasonText, boolean transactionActive) {
	}

	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private final List<String> extractTexts = new CopyOnWriteArrayList<>();
	private volatile List<ReplanReason> result = List.of();
	private volatile RuntimeException failure;
	private volatile ReplanPortStubs.Sequence sequence;

	/** 결과 목록을 그대로 돌려준다(null 원소·중복·UNAVAILABLE 도 그대로, 서버가 걸러야 한다). */
	public ScriptableConditionExtraction respondWith(ReplanReason... codes) {
		this.result = Arrays.asList(codes);
		this.failure = null;
		return this;
	}

	public ScriptableConditionExtraction respondWith(List<ReplanReason> codes) {
		this.result = codes;
		this.failure = null;
		return this;
	}

	public ScriptableConditionExtraction failWith(RuntimeException exception) {
		this.failure = Objects.requireNonNull(exception);
		return this;
	}

	/** 호출 순서 기록에 "interpret" 를 남긴다. */
	public ScriptableConditionExtraction recordInto(ReplanPortStubs.Sequence newSequence) {
		this.sequence = newSequence;
		return this;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public int callCount() {
		return calls.size();
	}

	/** Step A(extract) 호출 횟수. 재계획 경로에서는 0 이어야 한다. */
	public int extractCallCount() {
		return extractTexts.size();
	}

	@Override
	public ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput) {
		extractTexts.add(userText);
		return ExtractedConditionDto.empty();
	}

	@Override
	public List<ReplanReason> interpretReplan(String reasonText) {
		calls.add(new Call(reasonText, TransactionSynchronizationManager.isActualTransactionActive()));
		ReplanPortStubs.Sequence current = sequence;
		if (current != null) {
			current.add("interpret");
		}
		RuntimeException currentFailure = failure;
		if (currentFailure != null) {
			throw currentFailure;
		}
		return result;
	}
}
