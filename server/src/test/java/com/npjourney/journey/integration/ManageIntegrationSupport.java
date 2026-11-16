package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * manage 슬라이스(진행중 1개 제한·종료 이벤트·PENDING 정리·앵커) 통합 테스트 공통 설정. 편집·재계획 통합 지원을 그대로
 * 물려받아 한 Spring 컨텍스트를 공유하고, Journey 직접 삽입·종료 이벤트 조회·사용자 행 잠금 도우미를 더한다.
 *
 * <p>테스트 클래스에는 @Transactional 을 붙이지 않는다. 모든 테스트가 새 사용자·세션을 쓰므로 행 정리는 하지 않고
 * {@code journey_id} 필터로 센다.
 */
public abstract class ManageIntegrationSupport extends ReplanIntegrationSupport {

	protected static final String LABEL_PLANNING = JourneyDbFixtures.STATUS_PLANNING;
	protected static final String LABEL_IN_PROGRESS = JourneyDbFixtures.STATUS_IN_PROGRESS;
	protected static final String LABEL_COMPLETED = JourneyDbFixtures.STATUS_COMPLETED;
	protected static final String JOURNEY_COMPLETED = "journey_completed";
	/** 잠금이 풀리지 않은 동안 요청이 끝나지 않는지 확인하는 대기 시간(초). */
	private static final long BLOCKED_PROBE_SECONDS = 1;
	private static final long RESULT_WAIT_SECONDS = 20;

	@Autowired
	private DataSource dataSource;

	// ---- Journey 직접 삽입 ----

	/** 항목 itemCount 개 중 앞의 completedCount 개를 완료 표시한 Journey. sessionIdOrNull 이 null 이면 세션 없는 Journey. */
	protected UUID insertJourney(String ownerUserIdOrNull, String sessionIdOrNull, String statusLabel, int itemCount,
			int completedCount) {
		JourneySpec spec = JourneySpec.of(ownerUserIdOrNull).withSessionId(sessionIdOrNull).withStatus(statusLabel);
		List<ItemSpec> items = IntStream.rangeClosed(1, itemCount)
				.mapToObj(seqNo -> ItemSpec.standard(seqNo, seqNo == itemCount).withCompleted(seqNo <= completedCount))
				.toList();
		return fixtures.insertJourneyWithItems(spec, items);
	}

	/** 항목 3개, 완료 0개. */
	protected UUID insertJourney(String ownerUserIdOrNull, String sessionIdOrNull, String statusLabel) {
		return insertJourney(ownerUserIdOrNull, sessionIdOrNull, statusLabel, 3, 0);
	}

	// ---- DB 읽기 ----

	protected String statusLabelOf(UUID journeyId) {
		return journeyRow(journeyId.toString()).status();
	}

	protected long countJourneysWithStatus(String userId, String statusLabel) {
		Long count = jdbc.queryForObject("select count(*) from journey where user_id = ? and status = ?", Long.class,
				userId, statusLabel);
		return count == null ? 0 : count;
	}

	protected List<EventRow> completedEvents(UUID journeyId) {
		return eventRows(journeyId.toString(), JOURNEY_COMPLETED);
	}

	protected int completedEventCount(UUID journeyId) {
		return completedEvents(journeyId).size();
	}

	protected static int httpStatusOf(MvcResult result) {
		return result.getResponse().getStatus();
	}

	/** journey 행의 (status, updated_at). 불변 확인용. */
	protected record StatusSnapshot(String status, OffsetDateTime updatedAt) {
	}

	protected StatusSnapshot snapshotOf(UUID journeyId) {
		return new StatusSnapshot(statusLabelOf(journeyId), updatedAtOf(journeyId.toString()));
	}

	// ---- 사용자 행 잠금 (동시성 테스트) ----

	/**
	 * 별도 커넥션이 {@code app_user} 한 행을 {@code FOR UPDATE} 로 쥐고 있는 트랜잭션. commit 하거나 close 하면 풀린다.
	 * 진행중 제한 로직이 "사용자 행 잠금을 얻은 뒤에 읽고 확인한다"는 순서를 결정적으로 보이기 위해 쓴다.
	 */
	protected final class UserRowLock implements AutoCloseable {

		private final Connection connection;
		private boolean finished;

		private UserRowLock(String userId) throws SQLException {
			connection = dataSource.getConnection();
			try {
				connection.setAutoCommit(false);
				try (PreparedStatement statement = connection
						.prepareStatement("select user_id from app_user where user_id = ? for update")) {
					statement.setString(1, userId);
					try (ResultSet found = statement.executeQuery()) {
						assertThat(found.next()).as("잠글 사용자 행 %s", userId).isTrue();
					}
				}
			}
			catch (SQLException | RuntimeException | Error e) {
				connection.close();
				throw e;
			}
		}

		/** 잠금을 쥔 같은 트랜잭션에서 SQL 을 실행한다. */
		protected void execute(String sql, Object... arguments) throws SQLException {
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				for (int index = 0; index < arguments.length; index++) {
					statement.setObject(index + 1, arguments[index]);
				}
				statement.executeUpdate();
			}
		}

		protected void commit() throws SQLException {
			connection.commit();
			finished = true;
		}

		@Override
		public void close() throws SQLException {
			try {
				if (!finished) {
					connection.rollback();
				}
			}
			finally {
				connection.close();
			}
		}
	}

	protected UserRowLock lockUserRow(String userId) throws SQLException {
		return new UserRowLock(userId);
	}

	/** 요청이 {@link #BLOCKED_PROBE_SECONDS}초가 지나도 끝나지 않는다(잠금 대기 중). */
	protected static void assertBlocked(Future<?> request, String what) {
		assertThatThrownBy(() -> request.get(BLOCKED_PROBE_SECONDS, TimeUnit.SECONDS))
				.as("%s 은(는) 사용자 행 잠금이 풀릴 때까지 끝나지 않아야 한다", what).isInstanceOf(TimeoutException.class);
	}

	protected static <T> T resultOf(Future<T> request) throws Exception {
		return request.get(RESULT_WAIT_SECONDS, TimeUnit.SECONDS);
	}
}
