package jobs;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class ConcurrentJobChecks {
    private static final int JOBS = 128;
    private static final int CLIENTS = 8;
    private static final int WORKERS = 4;

    private record Job(String id, String text) {}
    private record Accepted(String id, String expected) {}

    // Stand-ins for SQS and DynamoDB, never AWS SDK clients.
    private static class MemoryBackend implements JobApi.Backend {
        private final AtomicInteger nextId = new AtomicInteger();
        private final LinkedBlockingQueue<Job> pending = new LinkedBlockingQueue<>();
        private final ConcurrentHashMap<String, JobApi.Result> results = new ConcurrentHashMap<>();

        public String enqueue(String text) {
            String id = "job-" + nextId.incrementAndGet();
            pending.add(new Job(id, text));
            return id;
        }

        public JobApi.Result lookup(String id) {
            return results.get(id);
        }

        void processOne() throws InterruptedException {
            Job job = pending.poll(10, TimeUnit.SECONDS);
            assert job != null : "Worker timed out waiting for a job";
            JobApi.Result result = new JobApi.Result(
                    WordCount.count(job.text()), WordCount.characters(job.text()));
            JobApi.Result prior = results.putIfAbsent(job.id(), result);
            assert prior == null : "Unexpected duplicate job " + job.id();
        }
    }

    private static Accepted submit(MemoryBackend backend, int index) {
        // Different lengths catch crossed results; repeated text must still get separate IDs.
        int words = index % 8 == 0 ? 3 : index + 1;
        String text = "a\u00a0".repeat(words - 1) + "\ud83d\ude00";
        Map<String, Object> event = index % 2 == 0
                ? Map.of("httpMethod", "POST", "body",
                        Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)),
                        "isBase64Encoded", true)
                : Map.of("httpMethod", "POST", "body", text);
        var response = JobApi.route(event, backend);
        assert response.get("statusCode").equals(202) : response;
        String id = (String) response.get("body");
        assert id != null && !id.isBlank() : response;

        // Derive expected counts from the input's construction, not WordCount itself.
        return new Accepted(id, "DONE words=" + words + " chars=" + (2 * words - 1));
    }

    private static Map<String, Object> lookup(MemoryBackend backend, String id) {
        return JobApi.route(Map.of("httpMethod", "GET", "pathParameters", Map.of("id", id)), backend);
    }

    private static void checkLookup(MemoryBackend backend, Accepted job, boolean allowPending) {
        var response = lookup(backend, job.id());
        if (allowPending && response.get("statusCode").equals(404)) {
            assert response.get("body").equals("No result yet") : response;
            return;
        }
        assert response.get("statusCode").equals(200) : job.id() + ": " + response;
        assert response.get("body").equals(job.expected()) : job.id() + ": " + response;
    }

    private static <T> List<T> runAll(ExecutorService pool, List<Callable<T>> tasks) throws Exception {
        var values = new ArrayList<T>();
        for (Future<T> future : pool.invokeAll(tasks, 15, TimeUnit.SECONDS)) {
            values.add(future.get()); // Also surfaces failures inside the worker threads.
        }
        return values;
    }

    public static void main(String[] args) throws Exception {
        var backend = new MemoryBackend();
        var first = submit(backend, 0);
        var pending = lookup(backend, first.id());
        assert pending.get("statusCode").equals(404) : pending;
        assert pending.get("body").equals("No result yet") : pending;

        try (var clients = Executors.newFixedThreadPool(CLIENTS);
             var workers = Executors.newFixedThreadPool(WORKERS)) {
            var started = new CountDownLatch(WORKERS);
            var processing = new ArrayList<Future<?>>();
            for (int i = 0; i < WORKERS; i++) {
                processing.add(workers.submit(() -> {
                    started.countDown();
                    for (int j = 0; j < JOBS / WORKERS; j++) backend.processOne();
                    return null;
                }));
            }
            boolean ready = started.await(5, TimeUnit.SECONDS);
            assert ready : "Workers did not start";

            var submissions = new ArrayList<Callable<Accepted>>();
            for (int i = 1; i < JOBS; i++) {
                int index = i;
                submissions.add(() -> {
                    Accepted job = submit(backend, index);
                    checkLookup(backend, job, true); // May be pending or already complete.
                    return job;
                });
            }
            var accepted = new ArrayList<Accepted>();
            accepted.add(first);
            accepted.addAll(runAll(clients, submissions));

            var ids = new HashSet<String>();
            for (Accepted job : accepted) ids.add(job.id());
            assert ids.size() == JOBS : "Job IDs must be unique";

            for (Future<?> worker : processing) worker.get(15, TimeUnit.SECONDS);
            assert backend.pending.isEmpty() : "Jobs left in the queue";
            assert backend.results.size() == JOBS : "Missing or extra results";

            var lookups = new ArrayList<Callable<Void>>();
            for (Accepted job : accepted) {
                lookups.add(() -> {
                    checkLookup(backend, job, false);
                    return null;
                });
            }
            runAll(clients, lookups);
        }
        System.out.printf("Concurrent job checks passed (%d jobs, %d client threads, %d worker threads)%n",
                JOBS, CLIENTS, WORKERS);
    }
}
