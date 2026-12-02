package basepair;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:pipeline-api-tests;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class WorkflowApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired WorkflowRepository repository;

    @BeforeEach
    void clearDatabase() {
        db.update("DELETE FROM executions");
        db.update("DELETE FROM pipelines");
    }

    @Test
    void listsEmptyDatabase() throws Exception {
        mvc.perform(get("/api/pipelines"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void createsPersistsAndListsPipelineWithDependencies() throws Exception {
        String body = """
                {"name":"Build","description":"Build and test","tasks":[
                  {"id":"build","name":"Build","deps":[],"duration":1},
                  {"id":"test","name":"Test","deps":["build"],"duration":2}
                ]}
                """;
        String response = mvc.perform(post("/api/pipelines")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Build"))
                .andExpect(jsonPath("$.tasks[1].deps[0]").value("build"))
                .andExpect(jsonPath("$.tasks[0].type").value("DELAY"))
                .andReturn().getResponse().getContentAsString();
        var created = json.readTree(response);
        String id = created.get("id").asText();
        assertDoesNotThrow(() -> java.util.UUID.fromString(id));
        assertTrue(created.get("createdAt").asLong() > 0);
        assertEquals("Build and test", repository.pipeline(id).orElseThrow().description());
        mvc.perform(get("/api/pipelines"))
                .andExpect(status().isOk()).andExpect(content().json("[" + response + "]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\"P\",\"tasks\":[{\"id\":\"a\",\"name\":\"A\",\"deps\":[\"missing\"]}]}",
            "{\"name\":\"P\",\"tasks\":[{\"id\":\"a\",\"name\":\"A\",\"deps\":[]},{\"id\":\"a\",\"name\":\"B\",\"deps\":[]}]}",
            "{\"name\":\"P\",\"tasks\":[{\"id\":\"a\",\"name\":\"A\",\"deps\":[\"b\"]},{\"id\":\"b\",\"name\":\"B\",\"deps\":[\"a\"]}]}",
            "{\"name\":\" \",\"tasks\":[]}",
            "{\"name\":\"P\",\"tasks\":[null]}",
            "{\"name\":\"P\",\"tasks\":[{\"id\":\"a\",\"name\":\"A\",\"deps\":[null]}]}",
            "{\"name\":\"P\",\"unexpected\":true,\"tasks\":[]}",
            "{", "null", ""
    })
    void rejectsInvalidRequestsWithoutPersisting(String body) throws Exception {
        mvc.perform(post("/api/pipelines").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").isNotEmpty());
        assertTrue(repository.pipelines().isEmpty());
    }

    @Test
    void explainsUnknownDependency() throws Exception {
        mvc.perform(post("/api/pipelines").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"P","tasks":[{"id":"a","name":"A","deps":["missing"]}]}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("unknown task 'missing'")));
    }
}
