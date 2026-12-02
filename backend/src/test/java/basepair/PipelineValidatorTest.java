package basepair;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static basepair.Models.*;
import static org.junit.jupiter.api.Assertions.*;

class PipelineValidatorTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final PipelineValidator validator = new PipelineValidator(FACTORY.getValidator());

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @Test
    void acceptsIndependentTasksAndDiamondInAnyInputOrder() {
        assertDoesNotThrow(() -> validator.validate(pipeline(
                task("finish", "left", "right"), task("right", "start"),
                task("independent"), task("start"), task("left", "start"))));
    }

    @Test
    void rejectsDuplicateTaskIds() {
        rejects("Duplicate task ID: a", task("a"), task("a"));
    }

    @Test
    void rejectsUnknownDependency() {
        rejects("unknown task 'missing'", task("a", "missing"));
    }

    @Test
    void rejectsSelfDependency() {
        rejects("cannot depend on itself", task("a", "a"));
    }

    @Test
    void rejectsRepeatedDependency() {
        rejects("repeats dependency 'a'", task("a"), task("b", "a", "a"));
    }

    @Test
    void rejectsTwoTaskCycle() {
        rejects("Dependency cycle", task("a", "b"), task("b", "a"));
    }

    @Test
    void rejectsLongCycleInDisconnectedComponent() {
        rejects("Dependency cycle", task("independent"), task("a", "b"),
                task("b", "c"), task("c", "a"));
    }

    @Test
    void rejectsMissingPipeline() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(null));
    }

    @Test
    void rejectsEmptyOrMissingTasks() {
        assertThrows(ConstraintViolationException.class, () -> validator.validate(pipeline()));
        assertThrows(ConstraintViolationException.class,
                () -> validator.validate(new PipelineInput("Pipeline", null, null)));
    }

    @Test
    void rejectsBlankPipelineName() {
        assertThrows(ConstraintViolationException.class,
                () -> validator.validate(new PipelineInput(" ", null, List.of(task("a")))));
    }

    @Test
    void rejectsInvalidNestedTaskFields() {
        for (TaskSpec invalid : List.of(task(" "),
                new TaskSpec("a", " ", List.of(), 1.0, false),
                new TaskSpec("a", "A", null, 1.0, false), task("a", " "))) {
            assertThrows(ConstraintViolationException.class, () -> validator.validate(pipeline(invalid)));
        }
    }

    @Test
    void rejectsNullTask() {
        assertThrows(ConstraintViolationException.class,
                () -> validator.validate(new PipelineInput("Pipeline", null, Arrays.asList(task("a"), null))));
    }

    private void rejects(String message, TaskSpec... tasks) {
        var error = assertThrows(IllegalArgumentException.class, () -> validator.validate(pipeline(tasks)));
        assertTrue(error.getMessage().contains(message), error.getMessage());
    }

    private static PipelineInput pipeline(TaskSpec... tasks) {
        return new PipelineInput("Pipeline", null, List.of(tasks));
    }

    private static TaskSpec task(String id, String... dependencies) {
        return new TaskSpec(id, id, List.of(dependencies), 1.0, false);
    }
}
