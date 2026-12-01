package basepair;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import static basepair.Models.*;
@Repository
public class WorkflowRepository {
    private final JdbcTemplate db;private final ObjectMapper json;private final TransactionTemplate tx;
    public WorkflowRepository(JdbcTemplate db,ObjectMapper json,TransactionTemplate tx){this.db=db;this.json=json;this.tx=tx;}
    private String encode(Object o){try{return json.writeValueAsString(o);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private <T>T decode(String s,Class<T> c){try{return json.readValue(s,c);}catch(JsonProcessingException e){throw new IllegalStateException("Stored workflow is invalid",e);}}
    public List<Pipeline> pipelines(){return db.query("SELECT definition FROM pipelines ORDER BY created_at DESC,id",(r,n)->decode(r.getString(1),Pipeline.class));}
    public Optional<Pipeline> pipeline(String id){return db.query("SELECT definition FROM pipelines WHERE id=?",(r,n)->decode(r.getString(1),Pipeline.class),id).stream().findFirst();}
    public void insert(Pipeline p){db.update("INSERT INTO pipelines(id,created_at,definition) VALUES(?,?,?)",p.id(),p.createdAt(),encode(p));}
    public void insert(Execution r){db.update("INSERT INTO executions(id,pipeline_id,status,queued_at,snapshot) VALUES(?,?,?,?,?)",r.id,r.pipelineId,r.status.name(),r.queuedAt,encode(r));}
    // Updating one snapshot transactionally keeps all task states consistent after a crash.
    public void save(Execution r){tx.executeWithoutResult(s->{if(db.update("UPDATE executions SET status=?,snapshot=? WHERE id=?",r.status.name(),encode(r),r.id)!=1)throw new IllegalStateException("Execution disappeared");});}
    public Optional<Execution> execution(String id){return db.query("SELECT snapshot FROM executions WHERE id=?",(r,n)->decode(r.getString(1),Execution.class),id).stream().findFirst();}
    public List<Execution> active(){return db.query("SELECT snapshot FROM executions WHERE status IN ('QUEUED','RUNNING') ORDER BY queued_at,id",(r,n)->decode(r.getString(1),Execution.class));}
    public List<Execution> executions(String p,int limit,int offset){
        if(p==null)return db.query("SELECT snapshot FROM executions ORDER BY queued_at DESC,id LIMIT ? OFFSET ?",(r,n)->decode(r.getString(1),Execution.class),limit,offset);
        return db.query("SELECT snapshot FROM executions WHERE pipeline_id=? ORDER BY queued_at DESC,id LIMIT ? OFFSET ?",(r,n)->decode(r.getString(1),Execution.class),p,limit,offset);
    }
    public List<Execution> workspaceRuns(){
        Map<String,Execution> result=new HashMap<>();executions(null,200,0).forEach(r->result.put(r.id,r));active().forEach(r->result.put(r.id,r));
        for(Pipeline p:pipelines())executions(p.id(),1,0).forEach(r->result.put(r.id,r));
        return result.values().stream().sorted(Comparator.comparingLong((Execution r)->r.queuedAt).reversed()).toList();
    }
}
