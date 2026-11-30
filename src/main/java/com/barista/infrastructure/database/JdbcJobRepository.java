package com.barista.infrastructure.database;

import com.barista.application.job.JobRepository;
import com.barista.job.Job;
import com.barista.job.JobStatus;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.type.TypeReference;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class JdbcJobRepository implements JobRepository {

        private final JdbcTemplate jdbcTemplate;
        private final JsonMapper jsonMapper;

        public JdbcJobRepository(
                        JdbcTemplate jdbcTemplate,
                        JsonMapper jsonMapper) {

                this.jdbcTemplate = jdbcTemplate;
                this.jsonMapper = jsonMapper;
        }

        @Override
        public void save(Job job) {

                String sql = """
                                INSERT INTO jobs
                                     (id, type, payload, status,
                                     attempts, max_attempts,
                                     created_at, available_at)
                                VALUES (?, ?, ?::jsonb, ?, ?, ?, ?, ?)
                                """;

                String payloadJson = jsonMapper.writeValueAsString(job.getPayload());

                jdbcTemplate.update(
                                sql,
                                job.getId(),
                                job.getType(),
                                payloadJson,
                                job.getStatus().name(),
                                job.getAttempts(),
                                job.getMaxAttempts(),
                                OffsetDateTime.ofInstant(
                                                job.getCreatedAt(), ZoneOffset.UTC),
                                OffsetDateTime.ofInstant(
                                                job.getAvailableAt(), ZoneOffset.UTC));
        }

        private Job mapJob(ResultSet rs, int rowNum) throws SQLException {

                UUID storedId = rs.getObject("id", UUID.class);

                String storedType = rs.getString("type");

                JobStatus storedStatus = JobStatus.valueOf(
                                rs.getString("status"));

                String storedJson = rs.getString("payload");

                Map<String, Object> storedPayload = jsonMapper.readValue(
                                storedJson,
                                new TypeReference<Map<String, Object>>() {
                                });

                int storedAttempts = rs.getInt("attempts");

                int storedMaxAttempts = rs.getInt("max_attempts");

                Instant storedCreatedAt = rs.getObject(
                                "created_at",
                                OffsetDateTime.class).toInstant();

                Instant storedAvailableAt = rs.getObject(
                                "available_at",
                                OffsetDateTime.class).toInstant();

                return Job.restore(
                                storedId,
                                storedType,
                                storedPayload,
                                storedStatus,
                                storedAttempts,
                                storedMaxAttempts,
                                storedCreatedAt,
                                storedAvailableAt);
        }

        @Override
        public Optional<Job> findById(UUID id) {

                String sql = """
                                SELECT *
                                FROM jobs
                                WHERE id = ?
                                """;

                List<Job> jobs = jdbcTemplate.query(
                                sql,
                                this::mapJob,
                                id);

                return jobs.stream().findFirst();
        }

        @Override
        public Optional<Job> findAndLockNextJob(Instant now, Set<String> supportedTypes) {

                Objects.requireNonNull(now);
                Objects.requireNonNull(supportedTypes);

                if (supportedTypes.isEmpty()) {
                        return Optional.empty();
                }

                String placeholders = String.join(
                                ", ",
                                Collections.nCopies(supportedTypes.size(), "?"));
                List<Object> parameters = new ArrayList<>();
                parameters.add(OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
                parameters.addAll(supportedTypes);

                String sql = """
                                SELECT *
                                FROM jobs
                                WHERE status IN ('PENDING', 'RETRYING')
                                AND available_at <= ?
                                AND attempts < max_attempts
                                AND type IN (%s)
                                ORDER BY created_at ASC, id ASC
                                LIMIT 1
                                FOR UPDATE SKIP LOCKED
                                """.formatted(placeholders);
                List<Job> jobs = jdbcTemplate.query(
                                sql,
                                this::mapJob,
                                parameters.toArray());

                return jobs.stream().findFirst();
        }

        @Override
        public void update(Job job) {
                Objects.requireNonNull(job);
                String sql = """
                                UPDATE jobs
                                SET status = ?,
                                    attempts = ?,
                                    available_at = ?
                                WHERE id = ?
                                """;
                int affectedRows = jdbcTemplate.update(
                                sql,
                                job.getStatus().name(),
                                job.getAttempts(),
                                OffsetDateTime.ofInstant(job.getAvailableAt(), ZoneOffset.UTC),
                                job.getId());
                if (affectedRows != 1) {
                        throw new IllegalStateException(
                                        "Expected to update exactly one job: " + job.getId());
                }

        }
}
