package basepair;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;

import static basepair.Models.*;

@Component
@ConditionalOnProperty(name = "basepair.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ExecutionScheduler {
    private final WorkflowRepository repository;
    private final int concurrency;
    private final HttpTaskRunner http;
    private final Map<HttpTaskKey, CompletableFuture<HttpTaskRunner.Result>> requests = new HashMap<>();

    public ExecutionScheduler(WorkflowRepository repository, @Value("${basepair.concurrency:3}") int concurrency,
                              HttpTaskRunner http) {
        if (concurrency < 1) {
            throw new IllegalArgumentException("basepair.concurrency must be at least 1");
        }
        this.repository = repository;
        this.concurrency = concurrency;
        this.http = http;
    }

    @PostConstruct
    void recoverOnStartup() {
        recoverInterruptedTasks(System.currentTimeMillis());
    }

    void recoverInterruptedTasks(long now) {
        for (Execution run : repository.active()) {
            boolean interrupted = false;
            for (TaskExecution task : run.tasks) {
                if (task.status == Status.RUNNING) {
                    task.status = Status.FAILED;
                    task.endedAt = task.startedAt == null ? now : Math.max(task.startedAt, now);
                    task.durationMs = null; // The actual stop time is unknown.
                    task.error = "Task interrupted by application restart";
                    interrupted = true;
                }
            }
            if (interrupted) {
                persistTaskChanges(run, now);
            }
        }
    }

    @Scheduled(fixedDelay = 100)
    void tick() {
        advance(System.currentTimeMillis());
    }

    // A single scheduler advances all runs in this application. Delays occupy slots without blocking threads.
    void advance(long now) {
        var active = repository.active();
        long slots = concurrency;
        for (Execution run : active) {
            finishTasks(run, now);
            slots -= run.tasks.stream().filter(task -> task.status == Status.RUNNING).count();
        }
        for (Execution run : active) {
            if (slots <= 0) {
                break;
            }
            if (!run.status.terminal()) {
                slots -= startReadyTasks(run, now, slots);
            }
        }
    }

    private void finishTasks(Execution run, long now) {
        boolean changed = false;
        for (TaskExecution task : run.tasks) {
            if (task.status != Status.RUNNING) {
                continue;
            }
            if (task.type == TaskType.HTTP) {
                var key = new HttpTaskKey(run.id, task.id);
                var result = requests.computeIfAbsent(key, ignored -> http.start(task)).getNow(null);
                if (result != null) {
                    task.httpStatus = result.status();
                    finish(task, now, result.durationMs(), result.error());
                    changed = true;
                }
                continue;
            }
            String error = taskError(task);
            long elapsed = Math.max(0, now - task.startedAt);
            if (error == null && elapsed < task.duration * 1000) {
                continue;
            }
            finish(task, now, elapsed, error != null ? error : task.fail ? "Simulated task failure" : null);
            changed = true;
        }
        if (!changed) {
            return;
        }
        persistTaskChanges(run, now);
        for (TaskExecution task : run.tasks) {
            if (task.type == TaskType.HTTP && task.status.terminal()) {
                requests.remove(new HttpTaskKey(run.id, task.id));
            }
        }
    }

    private void finish(TaskExecution task, long now, double durationMs, String error) {
        task.endedAt = Math.max(task.startedAt, now);
        task.durationMs = durationMs;
        task.error = error;
        task.status = error == null ? Status.SUCCEEDED : Status.FAILED;
    }

    private record HttpTaskKey(String executionId, String taskId) {}

    private void persistTaskChanges(Execution run, long now) {
        skipBlockedTasks(run);
        if (run.tasks.stream().allMatch(task -> task.status.terminal())) {
            run.status = run.tasks.stream().allMatch(task -> task.status == Status.SUCCEEDED)
                    ? Status.SUCCEEDED : Status.FAILED;
            run.endedAt = run.tasks.stream().map(task -> task.endedAt).filter(Objects::nonNull)
                    .max(Long::compareTo).orElse(now);
        }
        repository.save(run);
    }

    private int startReadyTasks(Execution run, long now, long slots) {
        Map<String, TaskExecution> tasks = tasksById(run);
        var ready = run.tasks.stream()
                .filter(task -> task.status == Status.PENDING)
                .filter(task -> task.deps.stream().allMatch(id -> tasks.get(id).status == Status.SUCCEEDED))
                .limit(slots)
                .toList();
        if (ready.isEmpty()) {
            return 0;
        }
        run.status = Status.RUNNING;
        if (run.startedAt == null) {
            run.startedAt = now;
        }
        for (TaskExecution task : ready) {
            task.status = Status.RUNNING;
            task.startedAt = Math.max(run.startedAt, now);
            for (String dependency : task.deps) {
                task.startedAt = Math.max(task.startedAt, tasks.get(dependency).endedAt);
            }
        }
        repository.save(run);
        return ready.size();
    }

    private String taskError(TaskExecution task) {
        if (!Double.isFinite(task.duration) || task.duration < 0) {
            return "Delay must be a finite, non-negative number of seconds";
        }
        return null;
    }

    private void skipBlockedTasks(Execution run) {
        Map<String, TaskExecution> tasks = tasksById(run);
        boolean changed;
        do {
            changed = false;
            for (TaskExecution task : run.tasks) {
                if (task.status != Status.PENDING) {
                    continue;
                }
                for (String dependency : task.deps) {
                    Status status = tasks.get(dependency).status;
                    if (status == Status.FAILED || status == Status.SKIPPED) {
                        task.status = Status.SKIPPED;
                        task.error = "Dependency did not succeed: " + dependency;
                        changed = true;
                        break;
                    }
                }
            }
        } while (changed);
    }

    private Map<String, TaskExecution> tasksById(Execution run) {
        return run.tasks.stream().collect(Collectors.toMap(task -> task.id, Function.identity()));
    }
}
