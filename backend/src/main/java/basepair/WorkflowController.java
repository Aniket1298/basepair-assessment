package basepair;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static basepair.Models.*;

@RestController
@RequestMapping("/api/pipelines")
public class WorkflowController {
    private final WorkflowService service;

    public WorkflowController(WorkflowService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Pipeline create(@RequestBody PipelineInput input) {
        return service.createPipeline(input);
    }

    @GetMapping
    public List<Pipeline> list() {
        return service.pipelines();
    }
}
