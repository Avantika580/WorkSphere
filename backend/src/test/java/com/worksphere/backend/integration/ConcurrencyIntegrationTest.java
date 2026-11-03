package com.worksphere.backend.integration;

import com.worksphere.backend.event.DomainEventRepository;
import com.worksphere.backend.event.EventPublisher;
import com.worksphere.backend.event.EventProcessingService;
import com.worksphere.backend.event.EventStatus;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** Race-condition and retry tests. These are the scenarios single-threaded tests can never catch. */
class ConcurrencyIntegrationTest extends IntegrationTestBase {

    @Autowired private EventProcessingService eventProcessing;
    @Autowired private EventPublisher publisher;
    @Autowired private DomainEventRepository events;
    @Autowired private TransactionTemplate tx;

    private <T> List<T> runInParallel(int threads, Callable<T> job) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return job.call();
                }));
            }
            ready.await();
            go.countDown(); // release all threads at once
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void parallelRetriesWithSameIdempotencyKeyCreateExactlyOneTask() throws Exception {
        Account owner = register("idem");
        long org = createOrg(owner, "Idem Org");
        long project = createProject(owner, org, "Proj");
        String key = "retry-" + System.nanoTime();
        String json = "{\"projectId\":" + project + ",\"title\":\"Created once\"}";

        List<MvcResult> results = runInParallel(8, () -> mvc.perform(post("/api/orgs/" + org + "/tasks")
                .header("Authorization", "Bearer " + owner.token())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json)).andReturn());

        Set<Long> ids = results.stream()
                .peek(r -> assertEquals(201, r.getResponse().getStatus()))
                .map(r -> {
                    try {
                        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.id")).longValue();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                })
                .collect(Collectors.toSet());
        assertEquals(1, ids.size(), "every retry must return the same task");

        get(owner, "/api/orgs/" + org + "/tasks?projectId=" + project)
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void concurrentUpdatesWithSameVersionExactlyOneWins() throws Exception {
        Account owner = register("lock");
        long org = createOrg(owner, "Lock Org");
        long project = createProject(owner, org, "Proj");
        long task = createTask(owner, org, project, "Contended", "");
        String url = "/api/orgs/" + org + "/tasks/" + task;
        // Both writers loaded version 0 and now submit conflicting edits.
        List<MvcResult> results = runInParallel(2, () -> mvc.perform(put(url)
                .header("Authorization", "Bearer " + owner.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"edit by " + Thread.currentThread().getName() + "\",\"priority\":\"HIGH\",\"version\":0}"))
                .andReturn());

        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).sorted().toList();
        assertEquals(List.of(200, 409), statuses, "one writer wins, the other gets a clean 409 (no lost update)");
    }

    @Test
    void parallelOutboxWorkersProcessEachEventExactlyOnce() throws Exception {
        Account owner = register("outbox");
        Account dev = register("outbox-dev");
        long org = createOrg(owner, "Outbox Org");
        addMember(owner, org, dev, "MEMBER");
        while (eventProcessing.processBatch() > 0) {
            // drain leftovers from other tests and the setup above
        }
        int eventCount = 120;
        tx.executeWithoutResult(status -> {
            for (int i = 0; i < eventCount; i++) {
                publisher.publish(EventPublisher.TASK_ASSIGNED, org, owner.id(), dev.id(), 1L, "event " + i);
            }
        });

        // Four workers race for the same pending rows; FOR UPDATE SKIP LOCKED partitions them.
        runInParallel(4, () -> {
            while (eventProcessing.processBatch() > 0) {
                // keep draining
            }
            return null;
        });

        get(dev, "/api/notifications/unread-count")
                // +1: the MEMBER_ADDED notification created during setup
                .andExpect(jsonPath("$.count").value(eventCount + 1));
        assertEquals(0, events.countByStatus(EventStatus.PENDING));
    }
}
