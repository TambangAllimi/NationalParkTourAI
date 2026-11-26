package com.npjourney.journey.integration;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/**
 * Hibernate Statistics 로 한 호출이 만든 SQL 수·엔티티 로드·컬렉션 지연 로딩을 센다(N+1 방지 단언용).
 * 통계는 런타임에 켠다(설정 파일을 바꾸지 않는다). 비교하려는 호출 사이마다 {@link #clear()} 를 부른다.
 *
 * <p>통계는 SessionFactory 전역이므로 비동기 Step E 작업이 남아 있으면 값이 섞인다. 통합 테스트 지원 클래스가
 * 매 테스트 전후로 Step E 실행기를 비운다(JourneyPortStubs.ScriptableReasonGeneration#reset).
 */
public final class QueryCounter {

	private final Statistics statistics;

	public QueryCounter(EntityManagerFactory entityManagerFactory) {
		this.statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		this.statistics.setStatisticsEnabled(true);
	}

	public void clear() {
		statistics.clear();
	}

	/** Hibernate 가 준비(prepare)한 JDBC 문장 수. */
	public long preparedStatementCount() {
		return statistics.getPrepareStatementCount();
	}

	public long entityLoadCount() {
		return statistics.getEntityLoadCount();
	}

	/** 지연 로딩으로 컬렉션을 가져온 횟수(fetch join·EntityGraph 로 함께 읽은 컬렉션은 세지 않는다). */
	public long collectionFetchCount() {
		return statistics.getCollectionFetchCount();
	}
}
