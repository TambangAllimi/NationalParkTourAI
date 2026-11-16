package com.npjourney.pipeline.llm;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ollama /api/chat 을 흉내 내는 JDK HttpServer 스텁(127.0.0.1, 임의 포트). 실제 Ollama 를 부르지 않는다.
 * 요청(메서드·경로·본문)을 기록하고, 응답 상태·본문·지연은 시나리오별로 지정한다.
 */
final class OllamaStubServer implements AutoCloseable {

	record RecordedRequest(String method, String path, String body) {
	}

	private static final String LOOPBACK = "127.0.0.1";
	private static final String CONTENT_TYPE = "application/json";

	private final HttpServer server;
	private final ExecutorService executor;
	private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
	private volatile int status = 200;
	private volatile String responseBody = chatBody("{}");
	private volatile Duration delay = Duration.ZERO;

	private OllamaStubServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getByName(LOOPBACK), 0), 0);
		executor = Executors.newCachedThreadPool(runnable -> {
			Thread thread = new Thread(runnable, "ollama-stub");
			thread.setDaemon(true);
			return thread;
		});
		server.setExecutor(executor);
		server.createContext("/", this::handle);
		server.start();
	}

	static OllamaStubServer start() throws IOException {
		return new OllamaStubServer();
	}

	/** Ollama 비스트리밍 응답 본문(수치 필드 포함, 가정 7.3 A10). content 는 JSON 문자열로 이스케이프된다. */
	static String chatBody(String content) {
		return "{\"model\":\"" + LlmFixtures.MODEL + "\",\"created_at\":\"2026-10-16T00:00:00Z\","
				+ "\"message\":{\"role\":\"assistant\",\"content\":" + LlmFixtures.jsonString(content) + "},"
				+ "\"done\":true,\"done_reason\":\"stop\",\"total_duration\":1,\"load_duration\":1,"
				+ "\"prompt_eval_count\":1,\"prompt_eval_duration\":1,\"eval_count\":1,\"eval_duration\":1}";
	}

	String baseUrl() {
		return "http://" + LOOPBACK + ":" + server.getAddress().getPort();
	}

	/** 200 + 정상 채팅 응답(message.content = content). */
	void replyContent(String content) {
		reply(200, chatBody(content));
	}

	void reply(int status, String body) {
		this.status = status;
		this.responseBody = body;
	}

	void delay(Duration delay) {
		this.delay = delay;
	}

	List<RecordedRequest> requests() {
		return List.copyOf(requests);
	}

	List<String> requestBodies() {
		return requests().stream().map(RecordedRequest::body).toList();
	}

	int requestCount() {
		return requests.size();
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange; InputStream in = exchange.getRequestBody()) {
			String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			requests.add(new RecordedRequest(exchange.getRequestMethod(), exchange.getRequestURI().getPath(), body));
			sleepQuietly(delay);
			byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
			exchange.sendResponseHeaders(status, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		}
		catch (IOException clientGone) {
			// 읽기 타임아웃 시나리오에서는 클라이언트가 먼저 연결을 끊는다. 스텁 쪽 쓰기 실패는 무시한다.
		}
	}

	private static void sleepQuietly(Duration duration) {
		if (duration.isZero()) {
			return;
		}
		try {
			Thread.sleep(duration);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@Override
	public void close() {
		server.stop(0);
		executor.shutdownNow();
	}
}
