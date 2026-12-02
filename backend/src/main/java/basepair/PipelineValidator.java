package basepair;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static basepair.Models.*;

/** Validates input fields and the dependency graph before a pipeline is saved. */
@Component
public class PipelineValidator {
    private final Validator validator;

    public PipelineValidator(Validator validator) {
        this.validator = validator;
    }

    public void validate(PipelineInput input) {
        if (input == null) {
            throw new IllegalArgumentException("Pipeline is required");
        }
        var violations = validator.validate(input);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        Map<String, TaskSpec> tasks = new HashMap<>();
        for (TaskSpec task : input.tasks()) {
            if (tasks.putIfAbsent(task.id(), task) != null) {
                throw new IllegalArgumentException("Duplicate task ID: " + task.id());
            }
        }
        for (TaskSpec task : input.tasks()) {
            if (task.type() == TaskType.HTTP) {
                HttpTaskRunner.validate(task.url(), task.timeoutSeconds());
            }
            Set<String> dependencies = new HashSet<>();
            for (String dependency : task.deps()) {
                if (dependency.equals(task.id())) {
                    throw new IllegalArgumentException("Task '" + task.id() + "' cannot depend on itself");
                }
                if (!tasks.containsKey(dependency)) {
                    throw new IllegalArgumentException("Task '" + task.id() + "' depends on unknown task '" + dependency + "'");
                }
                if (!dependencies.add(dependency)) {
                    throw new IllegalArgumentException("Task '" + task.id() + "' repeats dependency '" + dependency + "'");
                }
            }
        }

        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (TaskSpec task : input.tasks()) {
            visit(task.id(), tasks, visiting, visited);
        }
    }

    private void visit(String id, Map<String, TaskSpec> tasks, Set<String> visiting, Set<String> visited) {
        if (visited.contains(id)) {
            return;
        }
        if (!visiting.add(id)) {
            throw new IllegalArgumentException("Dependency cycle detected involving task '" + id + "'");
        }
        for (String dependency : tasks.get(id).deps()) {
            visit(dependency, tasks, visiting, visited);
        }
        visiting.remove(id);
        visited.add(id);
    }
}
