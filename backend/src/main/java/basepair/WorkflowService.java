package basepair;

import org.springframework.stereotype.Service;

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
}
