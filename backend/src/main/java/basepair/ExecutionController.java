package basepair;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

import static basepair.Models.*;

@RestController
@RequestMapping("/api")
public class ExecutionController {
    private final WorkflowService service;

    public ExecutionController(WorkflowService service) {
        this.service = service;
    }

    @PostMapping("/pipelines/{pipelineId}/executions")
    public ResponseEntity<Execution> queue(@PathVariable String pipelineId) {
        Execution execution = service.queueExecution(pipelineId);
        return ResponseEntity.accepted()
                .location(URI.create("/api/executions/" + execution.id)).body(execution);
    }

    @GetMapping("/pipelines/{pipelineId}/executions")
    public List<Execution> history(@PathVariable String pipelineId,
                                   @RequestParam(defaultValue = "50") int limit,
                                   @RequestParam(defaultValue = "0") int offset) {
        return service.executions(pipelineId, limit, offset);
    }

    @GetMapping("/executions/{id}")
    public Execution detail(@PathVariable String id) {
        return service.execution(id);
    }
}
