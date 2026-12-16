package com.scorenow.scorenow_api.domain.push.service;

import java.util.List;
import java.util.stream.IntStream;

import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 같은 경기의 점수·종료 알림 순서를 유지하면서 다른 경기의 발송도 진행한다. */
public class FavoriteMatchPushExecutor implements AutoCloseable {
	private static final int WORKERS = 4;
	private final List<ThreadPoolTaskExecutor> workers = IntStream.range(0, WORKERS)
		.mapToObj(this::createWorker).toList();

	private ThreadPoolTaskExecutor createWorker(int index) {
		var worker = new ThreadPoolTaskExecutor();
		worker.setMaxPoolSize(1);
		worker.setQueueCapacity(1000 / WORKERS);
		worker.setThreadNamePrefix("favorite-push-" + index + "-");
		worker.setWaitForTasksToCompleteOnShutdown(true);
		worker.setAwaitTerminationSeconds(10);
		worker.initialize();
		return worker;
	}

	public TaskExecutor forMatch(long matchId) {
		return workers.get(Math.floorMod(matchId, WORKERS));
	}

	@Override
	public void close() {
		workers.forEach(ThreadPoolTaskExecutor::shutdown);
	}
}
