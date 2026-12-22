package com.salect.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 여러 요청을 같은 순간에 시작시킨다. 던져진 예외도 결과로 돌려준다. */
public final class Concurrently {

    private Concurrently() {}

    @SafeVarargs
    public static List<Object> run(Callable<Object>... tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.length)) {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        return task.call();
                                    } catch (Exception e) {
                                        return e;
                                    }
                                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }
            return results;
        }
    }
}
