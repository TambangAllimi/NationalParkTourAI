package com.npjourney.journey.integration;

import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.port.WeatherClient;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** empty/예외/값을 지정하고 호출(좌표·트랜잭션 여부)을 기록하는 WeatherClient 스텁(Handoff 6.0 (d)). 기본은 empty. */
public final class ScriptableWeatherClient implements WeatherClient {

	/** 호출 기록. */
	public record Call(double lat, double lng, boolean transactionActive) {
	}

	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private volatile Optional<WeatherForecastDto> result = Optional.empty();
	private volatile RuntimeException failure;

	public void respondWith(WeatherForecastDto forecast) {
		this.failure = null;
		this.result = Optional.ofNullable(forecast);
	}

	public void failWith(RuntimeException exception) {
		this.failure = exception;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public int callCount() {
		return calls.size();
	}

	public void reset() {
		calls.clear();
		result = Optional.empty();
		failure = null;
	}

	@Override
	public Optional<WeatherForecastDto> forecast(double lat, double lng) {
		calls.add(new Call(lat, lng, TransactionSynchronizationManager.isActualTransactionActive()));
		RuntimeException current = failure;
		if (current != null) {
			throw current;
		}
		return result;
	}
}
