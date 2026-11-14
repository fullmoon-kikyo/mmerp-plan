package com.factory.mes.technical.application;

import com.factory.mes.platform.web.BusinessException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Technical echo jobs only; real MRP/APS algorithms and business contracts are not implemented here. */
@Service
public class TechnicalJobService {
    public record Payload(int schemaVersion,String message,int durationMillis) {}
    public record Claim(long id,UUID leaseToken,Payload payload) {}
    public record View(long id,String state,int attempts,String errorCode,Instant heartbeatAt) {}
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public TechnicalJobService(JdbcTemplate jdbc,ObjectMapper json) { this.jdbc=jdbc;this.json=json; }

    @Transactional
    public long submit(UUID key,Payload payload) {
        if(payload.schemaVersion()!=1 || payload.message()==null || payload.message().isBlank() || payload.message().length()>120 || payload.durationMillis()<0 || payload.durationMillis()>30000)
            throw new BusinessException(HttpStatus.BAD_REQUEST,"技术任务输入无效");
        String encoded=json.writeValueAsString(payload);
        jdbc.update("INSERT INTO tech_validation_job(request_key,payload) VALUES (?,?::jsonb) ON CONFLICT(request_key) DO NOTHING",key,encoded);
        var row=jdbc.queryForMap("SELECT id,payload::text AS payload FROM tech_validation_job WHERE request_key=?",key);
        if(!json.readValue((String)row.get("payload"),Payload.class).equals(payload))
            throw new BusinessException(HttpStatus.CONFLICT,"相同请求键的任务内容不同");
        return ((Number)row.get("id")).longValue();
    }

    @Transactional
    public Optional<Claim> claim(String worker) {
        // Expiry recovery and claiming are short transactions, independent of computation.
        jdbc.update("""
            UPDATE tech_validation_job SET state=CASE WHEN attempts>=max_attempts THEN 'FAILED' ELSE 'PENDING' END,
              error_code='LEASE_EXPIRED',worker_id=NULL,lease_token=NULL,lease_until=NULL,
              available_at=CURRENT_TIMESTAMP+INTERVAL '1 second',
              finished_at=CASE WHEN attempts>=max_attempts THEN CURRENT_TIMESTAMP ELSE NULL END
            WHERE id IN (SELECT id FROM tech_validation_job WHERE state='RUNNING' AND lease_until<CURRENT_TIMESTAMP ORDER BY id FOR UPDATE SKIP LOCKED LIMIT 100)
            """);
        UUID token=UUID.randomUUID();
        var rows=jdbc.query("""
            WITH candidate AS (
              SELECT id FROM tech_validation_job WHERE state='PENDING' AND attempts<max_attempts AND available_at<=CURRENT_TIMESTAMP
              ORDER BY available_at,id FOR UPDATE SKIP LOCKED LIMIT 1
            )
            UPDATE tech_validation_job j SET state='RUNNING',attempts=attempts+1,worker_id=?,lease_token=?,
              heartbeat_at=CURRENT_TIMESTAMP,lease_until=CURRENT_TIMESTAMP+INTERVAL '5 seconds',error_code=NULL
            FROM candidate c WHERE j.id=c.id RETURNING j.id,j.payload::text
            """,(rs,n)->new Claim(rs.getLong("id"),token,json.readValue(rs.getString("payload"),Payload.class)),worker,token);
        return rows.stream().findFirst();
    }

    @Transactional
    public boolean heartbeat(Claim claim) {
        return jdbc.update("UPDATE tech_validation_job SET heartbeat_at=CURRENT_TIMESTAMP,lease_until=CURRENT_TIMESTAMP+INTERVAL '5 seconds' WHERE id=? AND state='RUNNING' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP",claim.id(),claim.leaseToken())==1;
    }

    @Transactional
    public boolean complete(Claim claim) {
        return jdbc.update("UPDATE tech_validation_job SET state='SUCCEEDED',result=?::jsonb,finished_at=CURRENT_TIMESTAMP WHERE id=? AND state='RUNNING' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP",
                json.writeValueAsString(claim.payload()),claim.id(),claim.leaseToken())==1;
    }

    @Transactional
    public boolean fail(Claim claim) {
        return jdbc.update("UPDATE tech_validation_job SET state=CASE WHEN attempts>=max_attempts THEN 'FAILED' ELSE 'PENDING' END,error_code='EXECUTION_FAILED',finished_at=CASE WHEN attempts>=max_attempts THEN CURRENT_TIMESTAMP ELSE NULL END,available_at=CURRENT_TIMESTAMP+INTERVAL '1 second',lease_token=NULL,lease_until=NULL,worker_id=NULL WHERE id=? AND state='RUNNING' AND lease_token=? AND lease_until>CURRENT_TIMESTAMP",claim.id(),claim.leaseToken())==1;
    }

    @Transactional(readOnly=true)
    public View view(long id) {
        return jdbc.queryForObject("SELECT id,state,attempts,error_code,heartbeat_at FROM tech_validation_job WHERE id=?",
                (rs,n)->new View(rs.getLong("id"),rs.getString("state"),rs.getInt("attempts"),rs.getString("error_code"),
                        rs.getTimestamp("heartbeat_at")==null?null:rs.getTimestamp("heartbeat_at").toInstant()),id);
    }
}
