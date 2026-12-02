package basepair;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
public final class Models {
    private Models(){}
    public enum Status {QUEUED,PENDING,RUNNING,SUCCEEDED,FAILED,SKIPPED;
        public boolean terminal(){return this==SUCCEEDED||this==FAILED||this==SKIPPED;}
    }
    public enum TaskType { HTTP, DELAY }
    public record TaskSpec(@NotBlank @Size(max=80) String id,@NotBlank @Size(max=60) String name,
                           @NotNull @Size(max=50) List<@NotBlank String> deps,Double duration,boolean fail,
                           TaskType type,@Size(max=2048) String url,Integer timeoutSeconds,String expectedStatus){
        public TaskSpec {
            if(deps!=null)deps=List.copyOf(deps);
            if(type==null)type=TaskType.DELAY; // Definitions saved before HTTP tasks remain delay tasks.
            if(type==TaskType.HTTP){
                if(timeoutSeconds==null)timeoutSeconds=10;
                expectedStatus="200"; // Keep the field for stored definitions and older clients.
            }
        }
        public TaskSpec(String id,String name,List<String> deps,Double duration,boolean fail){this(id,name,deps,duration,fail,TaskType.DELAY,null,null,null);}
    }
    public record PipelineInput(@NotBlank @Size(max=80) String name,@Size(max=180) String description,
                                @NotNull @Size(min=1,max=50) List<@NotNull @Valid TaskSpec> tasks){}
    public record Pipeline(String id,String name,String description,String category,long createdAt,List<TaskSpec> tasks){
        public Pipeline{tasks=List.copyOf(tasks);}
    }
    public static class TaskExecution {
        public String id,name,error,output; public List<String> deps; public double duration; public boolean fail;
        public Status status; public Long startedAt,endedAt;
        public TaskType type; public String url,expectedStatus; public Integer timeoutSeconds,httpStatus; public Double durationMs;
        public TaskExecution(){}
        TaskExecution(TaskSpec t){id=t.id();name=t.name();deps=t.deps();duration=t.duration()==null?0:t.duration();fail=t.fail();status=Status.PENDING;type=t.type();url=t.url();timeoutSeconds=t.timeoutSeconds();expectedStatus=t.expectedStatus();}
    }
    public static class Execution {
        public String id,pipelineId,name; public Status status; public long queuedAt; public Long startedAt,endedAt; public List<TaskExecution> tasks;
        public Execution(){}
        public Execution(Pipeline p){id=UUID.randomUUID().toString();pipelineId=p.id();name=p.name();status=Status.QUEUED;queuedAt=System.currentTimeMillis();tasks=p.tasks().stream().map(TaskExecution::new).toList();}
    }
    public record State(List<Pipeline> pipelines,List<Execution> runs,long revision,int concurrency){}
}
