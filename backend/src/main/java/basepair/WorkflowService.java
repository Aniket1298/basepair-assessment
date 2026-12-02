package basepair;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static basepair.Models.*;

@Service
public class WorkflowService {
    private final WorkflowRepository repository;
    private final PipelineValidator validator;

    public WorkflowService(WorkflowRepository repository, PipelineValidator validator) {
        this.repository = repository;
        this.validator = validator;
    }

    public Pipeline createPipeline(PipelineInput input) {
        validator.validate(input);
        Pipeline pipeline = new Pipeline(UUID.randomUUID().toString(), input.name(),
                input.description(), "custom", System.currentTimeMillis(), input.tasks());
        repository.insert(pipeline);
        return pipeline;
    }

    public List<Pipeline> pipelines() {
        return repository.pipelines();
    }

    public Execution queueExecution(String pipelineId) {
        Pipeline pipeline = requirePipeline(pipelineId);
        Execution execution = new Execution(pipeline);
        repository.insert(execution);
        return execution;
    }

    public List<Execution> executions(String pipelineId, int limit, int offset) {
        if (limit < 1 || limit > 200 || offset < 0) {
            throw new IllegalArgumentException("limit must be between 1 and 200; offset must be non-negative");
        }
        requirePipeline(pipelineId);
        return repository.executions(pipelineId, limit, offset);
    }

    public Execution execution(String id) {
        return repository.execution(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Execution not found: " + id));
    }

    private Pipeline requirePipeline(String id) {
        return repository.pipeline(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Pipeline not found: " + id));
    }
}
