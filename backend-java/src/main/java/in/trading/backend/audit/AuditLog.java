package in.trading.backend.audit;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

/** Append-only record of every decision and broker call. Never log secrets here. */
@Component
public class AuditLog {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public AuditLog(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void record(String actor, String action, Map<String, ?> details) {
        jdbc.update("insert into audit_log (actor, action, details) values (?, ?, ?::jsonb)",
                actor, action, json.writeValueAsString(details));
    }
}
