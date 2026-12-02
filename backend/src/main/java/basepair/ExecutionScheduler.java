package basepair;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static basepair.Models.*;

@Component
@ConditionalOnProperty(name = "basepair.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ExecutionScheduler {
    private final WorkflowRepository repository;

    public ExecutionScheduler(WorkflowRepository repository) {
        this.repository = repository;
    }

    @Scheduled(fixedDelay = 100)
    void tick() {
        advance(System.currentTimeMillis());
    }

    // One task at a time across the application. The delay does not block the scheduler thread.
    void advance(long now) {
        var active = repository.active();
        if (active.isEmpty()) {
            return;
        }
        Execution run = active.stream().filter(execution -> execution.status == Status.RUNNING)
                .findFirst().orElse(active.getFirst());

        var current = run.tasks.stream().filter(task -> task.status == Status.RUNNING).findFirst();
        if (current.isPresent()) {
            TaskExecution task = current.get();
            String error = taskError(task);
            long elapsed = Math.max(0, now - task.startedAt);
            if (error == null && elapsed < task.duration * 1000) {
                return;
            }
            task.endedAt = Math.max(task.startedAt, now);
            task.durationMs = (double) elapsed;
            task.error = error != null ? error : task.fail ? "Simulated task failure" : null;
            task.status = task.error == null ? Status.SUCCEEDED : Status.FAILED;
            skipBlockedTasks(run);
            if (run.tasks.stream().allMatch(t -> t.status.terminal())) {
                run.status = run.tasks.stream().allMatch(t -> t.status == Status.SUCCEEDED)
                        ? Status.SUCCEEDED : Status.FAILED;
                run.endedAt = task.endedAt;
            }
            repository.save(run);
            return;
        }

        Map<String, TaskExecution> tasks = tasksById(run);
        run.tasks.stream()
                .filter(task -> task.status == Status.PENDING)
                .filter(task -> task.deps.stream().allMatch(id -> tasks.get(id).status == Status.SUCCEEDED))
                .findFirst().ifPresent(task -> {
                    run.status = Status.RUNNING;
                    if (run.startedAt == null) {
                        run.startedAt = now;
                    }
                    task.status = Status.RUNNING;
                    task.startedAt = Math.max(run.startedAt, now);
                    repository.save(run);
                });
    }

    private String taskError(TaskExecution task) {
        if (task.type == TaskType.HTTP) {
            return "HTTP tasks are not supported yet";
        }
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
