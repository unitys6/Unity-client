package unity.core;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import unity.UnityClient;

/**
 * Background threads. {@link #analysis} does the heavy lifting (chunk analysis, map tiles) on a couple
 * of low-priority threads; {@link #io} runs disk work one job at a time, in order; {@link #land} makes land
 * from a seed. None may touch the world: jobs get copies.
 */
public final class Workers {
    private final ThreadPoolExecutor analysis = pool("Analysis", Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 4)));
    private final ThreadPoolExecutor io = pool("IO", 1);
    private final ThreadPoolExecutor land = pool("Land", 1);

    private static ThreadPoolExecutor pool(String name, int threads) {
        AtomicInteger number = new AtomicInteger();
        return new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
            Thread thread = new Thread(task, "Unity " + name + " " + number.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        });
    }

    public void analysis(Runnable job) {
        submit(analysis, job);
    }

    public void io(Runnable job) {
        submit(io, job);
    }

    /** For what's made from a seed. One job at a time, as those share what they've made. */
    public void land(Runnable job) {
        submit(land, job);
    }

    private static void submit(ExecutorService pool, Runnable job) {
        if (pool.isShutdown()) return;
        pool.execute(() -> {
            try {
                job.run();
            } catch (Throwable error) {
                UnityClient.LOG.error("A background job failed", error);
            }
        });
    }

    /** Analysis jobs waiting or running. */
    public int backlog() {
        return analysis.getQueue().size() + analysis.getActiveCount();
    }

    /** Drops waiting analysis and lets pending disk writes finish. */
    void close() {
        analysis.shutdownNow();
        land.shutdownNow();
        io.shutdown();
        try {
            if (!io.awaitTermination(5, TimeUnit.SECONDS)) UnityClient.LOG.warn("Some files were still being written at exit");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
