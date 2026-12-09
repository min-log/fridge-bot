package com.fridgebot.receipt;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 지금 영수증을 읽고 있는 AI 스레드. 사용자가 읽는 화면을 나가면 그 스레드를 인터럽트해 AI 호출을 끊는다.
 * HTTP 연결이 끊기면 Ollama도 생성을 멈춘다. 끝난 스레드는 인터럽트하지 않고, 끝날 때 남은 인터럽트 표시를 지운다
 * (뒤이은 DB 저장이 인터럽트로 실패하지 않게).
 */
@Component
public class ReceiptParseRunning {

	private final Map<Long, Running> running = new ConcurrentHashMap<>();

	public void start(Long receiptId) {
		running.put(receiptId, new Running(Thread.currentThread()));
	}

	public void finish(Long receiptId) {
		Running current = running.remove(receiptId);
		if (current != null) {
			current.finish();
		}
	}

	/** 읽는 중이면 멈추게 한다. 아직 시작 전이거나 이미 끝났으면 아무것도 하지 않는다 */
	public void cancel(Long receiptId) {
		Running current = running.get(receiptId);
		if (current != null) {
			current.interrupt();
		}
	}

	private static final class Running {

		private final Thread thread;

		private boolean done;

		Running(Thread thread) {
			this.thread = thread;
		}

		synchronized void interrupt() {
			if (!done) {
				thread.interrupt();
			}
		}

		synchronized void finish() {
			done = true;
			Thread.interrupted();
		}

	}

}
