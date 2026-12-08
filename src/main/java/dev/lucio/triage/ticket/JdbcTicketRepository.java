package dev.lucio.triage.ticket;

import dev.lucio.triage.domain.Category;
import dev.lucio.triage.domain.Priority;
import dev.lucio.triage.domain.TicketStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
@ConditionalOnProperty(name = "triage.storage", havingValue = "postgres")
public class JdbcTicketRepository implements TicketRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcTicketRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Ticket save(Ticket ticket) {
        jdbcTemplate.update("""
                INSERT INTO tickets (id, subject, body, requester_email, category, priority, status,
                                     confidence, suggested_response, citations, guardrail_flags,
                                     needs_human_review, created_at, updated_at,
                                     reviewed_by, review_notes, reviewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET
                    status = EXCLUDED.status,
                    suggested_response = EXCLUDED.suggested_response,
                    updated_at = EXCLUDED.updated_at,
                    reviewed_by = EXCLUDED.reviewed_by,
                    review_notes = EXCLUDED.review_notes,
                    reviewed_at = EXCLUDED.reviewed_at
                """,
                ticket.getId(), ticket.getSubject(), ticket.getBody(), ticket.getRequesterEmail(),
                ticket.getCategory().name(), ticket.getPriority().name(), ticket.getStatus().name(),
                ticket.getConfidence(), ticket.getSuggestedResponse(),
                String.join(",", ticket.getCitations()), String.join(",", ticket.getGuardrailFlags()),
                ticket.isNeedsHumanReview(),
                Timestamp.from(ticket.getCreatedAt()), Timestamp.from(ticket.getUpdatedAt()),
                ticket.getReviewedBy(), ticket.getReviewNotes(),
                ticket.getReviewedAt() == null ? null : Timestamp.from(ticket.getReviewedAt()));
        return ticket;
    }

    @Override
    public Optional<Ticket> findById(String id) {
        List<Ticket> result = jdbcTemplate.query(
                "SELECT * FROM tickets WHERE id = ?",
                (rs, rowNum) -> new Ticket(
                        rs.getString("id"),
                        rs.getString("subject"),
                        rs.getString("body"),
                        rs.getString("requester_email"),
                        Category.valueOf(rs.getString("category")),
                        Priority.valueOf(rs.getString("priority")),
                        TicketStatus.valueOf(rs.getString("status")),
                        rs.getDouble("confidence"),
                        rs.getString("suggested_response"),
                        split(rs.getString("citations")),
                        split(rs.getString("guardrail_flags")),
                        rs.getBoolean("needs_human_review"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant(),
                        rs.getString("reviewed_by"),
                        rs.getString("review_notes"),
                        rs.getTimestamp("reviewed_at") == null
                                ? null : rs.getTimestamp("reviewed_at").toInstant()),
                id);
        return result.stream().findFirst();
    }

    private List<String> split(String value) {
        return value == null || value.isBlank() ? List.of() : Arrays.asList(value.split(","));
    }
}
