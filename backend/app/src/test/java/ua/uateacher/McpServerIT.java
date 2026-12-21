package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import ua.uateacher.support.IntegrationTest;

/** D-96: the parent console is an MCP server with read-only tools at /api/parent/mcp. */
@IntegrationTest
class McpServerIT {
    @Autowired
    MockMvcTester mvc;

    @Test
    void listsAndCallsReadOnlyTools() throws Exception {
        MvcTestResult init = rpc(null, """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                 "capabilities":{},"clientInfo":{"name":"it","version":"1"}}}""");
        assertThat(init.getResponse().getStatus()).isEqualTo(200);
        String session = init.getResponse().getHeader("Mcp-Session-Id");
        assertThat(body(init)).contains("uateacher-parent-console");

        rpc(session, """
                {"jsonrpc":"2.0","method":"notifications/initialized"}""");

        String tools = body(rpc(session, """
                {"jsonrpc":"2.0","id":2,"method":"tools/list"}"""));
        assertThat(tools).contains("list_subjects", "list_documents", "get_material", "list_proposals");

        String subjects = body(rpc(session, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_subjects","arguments":{}}}"""));
        assertThat(subjects).contains("MATH").doesNotContain("\"isError\":true");
    }

    private MvcTestResult rpc(String session, String json) {
        var req = mvc.post()
                .uri("/api/parent/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content(json);
        if (session != null) req = req.header("Mcp-Session-Id", session);
        MvcTestResult r = req.exchange();
        if (r.getMvcResult().getRequest().isAsyncStarted()) r = mvc.perform(asyncDispatch(r));
        return r;
    }

    private static org.springframework.test.web.servlet.RequestBuilder asyncDispatch(MvcTestResult r) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(r.getMvcResult());
    }

    private static String body(MvcTestResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
