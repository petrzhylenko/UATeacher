package ua.uateacher.api.mcp;

import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.security.AuthMode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.service.config.properties.AuthProperties;

/**
 * Runs an MCP tool in a parent's request context. The MCP SDK may call tools off the HTTP request thread, where
 * the filter's scoped context is not bound; then only DEV_STUB may supply the configured dev parent (with real
 * sessions such a call is refused until the session is propagated to the MCP thread).
 */
@Component
@RequiredArgsConstructor
@Slf4j
class McpContext {
    private final AuthProperties auth;

    <T> T call(String tool, Supplier<T> body) {
        log.info("MCP tool {} called", tool);
        if (RequestContext.current().isPresent()) return body.get();
        if (auth.mode() != AuthMode.DEV_STUB)
            throw new IllegalStateException("MCP tool " + tool + " called without an authenticated parent");
        var dev = auth.dev();
        var ctx = new RequestContext.Context(Actor.parent(dev.parentId()), dev.householdId(), Ids.next());
        return RequestContext.callAs(ctx, body::get);
    }
}
