package basepair;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static basepair.Models.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:execution-api-tests;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "basepair.scheduler.enabled=false"
})
@AutoConfigureMockMvc
class ExecutionApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired WorkflowService service;
    @Autowired WorkflowRepository repository;
    private Pipeline pipeline;

    @BeforeEach
    void setup() {
        db.update("DELETE FROM executions");
        db.update("DELETE FROM pipelines");
        pipeline = service.createPipeline(new PipelineInput("Build", null, List.of(
                new TaskSpec("build", "Build", List.of(), 1.0, false),
                new TaskSpec("test", "Test", List.of("build"), 2.0, true))));
    }

    @Test
    void queuesAndPersistsInitialTaskSnapshot() throws Exception {
        Execution run = queue();
        Execution persisted = repository.execution(run.id).orElseThrow();
        assertEquals(Status.QUEUED, persisted.status);
        assertEquals(pipeline.id(), persisted.pipelineId);
        assertTrue(persisted.queuedAt > 0);
        assertNull(persisted.startedAt);
        assertNull(persisted.endedAt);
        assertEquals(2, persisted.tasks.size());
        for (TaskExecution task : persisted.tasks) {
            assertEquals(Status.PENDING, task.status);
            assertNull(task.startedAt);
            assertNull(task.endedAt);
            assertNull(task.error);
        }
        assertEquals(List.of("build"), persisted.tasks.get(1).deps);
        assertEquals(2.0, persisted.tasks.get(1).duration);
        assertTrue(persisted.tasks.get(1).fail);
        mvc.perform(get("/api/executions/{id}", run.id))
                .andExpect(status().isOk())
                .andExpect(content().json(json.writeValueAsString(persisted)));
        assertTrue(repository.active().stream().anyMatch(r -> r.id.equals(run.id)));
    }

    @Test
    void repeatedQueueRequestsCreateIndependentRuns() throws Exception {
        Execution first = queue();
        Execution second = queue();
        assertNotEquals(first.id, second.id);
        first.tasks.getFirst().status = Status.FAILED;
        repository.save(first);
        assertEquals(Status.PENDING, repository.execution(second.id).orElseThrow().tasks.getFirst().status);
        assertEquals(2, repository.executions(pipeline.id(), 50, 0).size());
    }

    @Test
    void historyFiltersOrdersAndPaginatesRuns() throws Exception {
        Execution older = queue();
        Execution newer = queue();
        // Explicit times avoid relying on wall-clock resolution for ordering.
        db.update("UPDATE executions SET queued_at=1 WHERE id=?", older.id);
        db.update("UPDATE executions SET queued_at=2 WHERE id=?", newer.id);
        Pipeline other = service.createPipeline(new PipelineInput("Other", null, pipeline.tasks()));
        service.queueExecution(other.id());
        mvc.perform(get("/api/pipelines/{id}/executions", pipeline.id()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(newer.id));
        mvc.perform(get("/api/pipelines/{id}/executions?limit=1&offset=1", pipeline.id()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(older.id));
    }

    @Test
    void existingPipelineWithoutRunsHasEmptyHistory() throws Exception {
        mvc.perform(get("/api/pipelines/{id}/executions", pipeline.id()))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void schedulerPersistsProgressAndRunsDependenciesFirst() throws Exception {
        Pipeline ordered = service.createPipeline(new PipelineInput("Ordered", null, List.of(
                new TaskSpec("test", "Test", List.of("build"), 0.5, false),
                new TaskSpec("build", "Build", List.of(), 1.0, false))));
        Execution run = service.queueExecution(ordered.id());
        ExecutionScheduler scheduler = new ExecutionScheduler(repository, 2);
        long start = run.queuedAt;

        scheduler.advance(start);
        scheduler.advance(start + 500);
        mvc.perform(get("/api/executions/{id}", run.id))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.tasks[0].status").value("PENDING"))
                .andExpect(jsonPath("$.tasks[1].status").value("RUNNING"));

        scheduler.advance(start + 1000);
        scheduler.advance(start + 1500);
        mvc.perform(get("/api/executions/{id}", run.id))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.endedAt").value(start + 1500))
                .andExpect(jsonPath("$.tasks[0].startedAt").value(start + 1000))
                .andExpect(jsonPath("$.tasks[0].durationMs").value(500.0))
                .andExpect(jsonPath("$.tasks[1].endedAt").value(start + 1000));
        assertTrue(repository.active().isEmpty());
    }

    @Test
    void schedulerSkipsTransitiveDependentsAndFinishesIndependentWork() {
        Pipeline branching = service.createPipeline(new PipelineInput("Branching", null, List.of(
                new TaskSpec("last", "Last", List.of("middle"), 0.0, false),
                new TaskSpec("middle", "Middle", List.of("first"), 0.0, false),
                new TaskSpec("first", "First", List.of(), 0.0, true),
                new TaskSpec("independent", "Independent", List.of(), 0.0, false))));
        Execution run = service.queueExecution(branching.id());
        ExecutionScheduler scheduler = new ExecutionScheduler(repository, 2);
        long start = run.queuedAt;
        scheduler.advance(start);
        scheduler.advance(start + 100);
        scheduler.advance(start + 200);
        scheduler.advance(start + 300);

        Execution saved = repository.execution(run.id).orElseThrow();
        assertEquals(Status.FAILED, saved.status);
        assertEquals(List.of(Status.SKIPPED, Status.SKIPPED, Status.FAILED, Status.SUCCEEDED),
                saved.tasks.stream().map(task -> task.status).toList());
        assertEquals("Simulated task failure", saved.tasks.get(2).error);
        assertNull(saved.tasks.getFirst().startedAt);
    }

    @Test
    void concurrencyLimitAppliesAcrossRunsAndFreedSlotsAreReused() {
        Pipeline parallel = service.createPipeline(new PipelineInput("Parallel", null, List.of(
                new TaskSpec("short", "Short", List.of(), 0.5, false),
                new TaskSpec("long", "Long", List.of(), 1.0, false))));
        Execution first = service.queueExecution(parallel.id());
        Execution second = service.queueExecution(parallel.id());
        db.update("UPDATE executions SET queued_at=1 WHERE id=?", first.id);
        db.update("UPDATE executions SET queued_at=2 WHERE id=?", second.id);
        ExecutionScheduler scheduler = new ExecutionScheduler(repository, 2);
        long start = second.queuedAt;

        scheduler.advance(start);
        Execution firstSnapshot = repository.execution(first.id).orElseThrow();
        assertEquals(List.of(Status.RUNNING, Status.RUNNING), taskStatuses(firstSnapshot));
        assertEquals(start, firstSnapshot.tasks.get(0).startedAt);
        assertEquals(start, firstSnapshot.tasks.get(1).startedAt);
        assertEquals(Status.QUEUED, repository.execution(second.id).orElseThrow().status);

        scheduler.advance(start + 500);
        assertEquals(List.of(Status.SUCCEEDED, Status.RUNNING),
                taskStatuses(repository.execution(first.id).orElseThrow()));
        assertEquals(List.of(Status.RUNNING, Status.PENDING),
                taskStatuses(repository.execution(second.id).orElseThrow()));

        scheduler.advance(start + 1000);
        assertEquals(Status.SUCCEEDED, repository.execution(first.id).orElseThrow().status);
        assertEquals(List.of(Status.SUCCEEDED, Status.RUNNING),
                taskStatuses(repository.execution(second.id).orElseThrow()));
    }

    @Test
    void restartFailsInterruptedTasksAndPreservesWorkThatCanStillRun() {
        Pipeline branching = service.createPipeline(new PipelineInput("Recover", null, List.of(
                new TaskSpec("complete", "Complete", List.of(), 0.0, false),
                new TaskSpec("interrupted", "Interrupted", List.of("complete"), 10.0, false),
                new TaskSpec("independent", "Independent", List.of("complete"), 0.0, false),
                new TaskSpec("blocked", "Blocked", List.of("interrupted"), 0.0, false))));
        Execution run = service.queueExecution(branching.id());
        ExecutionScheduler beforeRestart = new ExecutionScheduler(repository, 1);
        long start = run.queuedAt;
        beforeRestart.advance(start);
        beforeRestart.advance(start + 100);
        Pipeline standalone = service.createPipeline(new PipelineInput("Queued", null, List.of(
                new TaskSpec("queued", "Queued", List.of(), 0.0, false))));
        Execution queued = service.queueExecution(standalone.id());

        ExecutionScheduler afterRestart = new ExecutionScheduler(repository, 2);
        long recoveredAt = start + 1000;
        afterRestart.recoverInterruptedTasks(recoveredAt);
        afterRestart.recoverInterruptedTasks(recoveredAt + 100);
        Execution recovered = repository.execution(run.id).orElseThrow();
        assertEquals(Status.RUNNING, recovered.status);
        assertEquals(List.of(Status.SUCCEEDED, Status.FAILED, Status.PENDING, Status.SKIPPED),
                taskStatuses(recovered));
        assertEquals(recoveredAt, recovered.tasks.get(1).endedAt);
        assertNull(recovered.tasks.get(1).durationMs);
        assertEquals("Task interrupted by application restart", recovered.tasks.get(1).error);
        assertEquals(Status.QUEUED, repository.execution(queued.id).orElseThrow().status);

        afterRestart.advance(recoveredAt + 200);
        afterRestart.advance(recoveredAt + 300);
        Execution finished = repository.execution(run.id).orElseThrow();
        assertEquals(Status.FAILED, finished.status);
        assertEquals(Status.SUCCEEDED, finished.tasks.get(2).status);
        assertEquals(Status.SUCCEEDED, repository.execution(queued.id).orElseThrow().status);
        assertTrue(repository.active().isEmpty());
    }

    private List<Status> taskStatuses(Execution run) {
        return run.tasks.stream().map(task -> task.status).toList();
    }

    @Test
    void unknownResourcesReturn404WithoutCreatingRuns() throws Exception {
        mvc.perform(post("/api/pipelines/missing/executions"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("Pipeline not found: missing"));
        mvc.perform(get("/api/pipelines/missing/executions")).andExpect(status().isNotFound());
        mvc.perform(get("/api/executions/missing"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("Execution not found: missing"));
        assertTrue(repository.active().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"limit=0", "limit=201", "offset=-1", "limit=abc", "offset=2147483648"})
    void rejectsInvalidPagination(String query) throws Exception {
        mvc.perform(get("/api/pipelines/" + pipeline.id() + "/executions?" + query))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").isNotEmpty());
    }

    private Execution queue() throws Exception {
        var result = mvc.perform(post("/api/pipelines/{id}/executions", pipeline.id()))
                .andExpect(status().isAccepted()).andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();
        Execution run = json.readValue(result.getResponse().getContentAsString(), Execution.class);
        assertEquals("/api/executions/" + run.id, result.getResponse().getHeader("Location"));
        return run;
    }
}
