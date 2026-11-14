package com.factory.mes.technical.application;

import com.factory.mes.platform.web.BusinessException;
import com.factory.mes.technical.dto.TechnicalDtos;
import com.factory.mes.technical.infrastructure.TechnicalRecordMapper;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TechnicalRecordService {
    private final JdbcTemplate jdbc;
    private final TechnicalRecordMapper mapper;
    public TechnicalRecordService(JdbcTemplate jdbc, TechnicalRecordMapper mapper) {
        this.jdbc = jdbc; this.mapper = mapper;
    }

    @Transactional(readOnly=true)
    public TechnicalDtos.Page list(long workshop, String query, int page, int size, String sortBy, String sortDirection) {
        if (!("id".equals(sortBy) || "title".equals(sortBy) || "updatedAt".equals(sortBy))
                || !("asc".equals(sortDirection) || "desc".equals(sortDirection))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "排序字段或方向无效");
        }
        var items = mapper.list(workshop, query, size, (long)(page-1)*size, sortBy, sortDirection).stream().map(row ->
                new TechnicalDtos.Detail(row.get("id").toString(), (String)row.get("title"),
                    (String)row.get("description"), ((Number)row.get("version")).intValue(),
                    ((Timestamp)row.get("updated_at")).toInstant())).toList();
        return new TechnicalDtos.Page(items, mapper.count(workshop, query), page, size);
    }

    @Transactional(readOnly=true)
    public TechnicalDtos.Detail detail(long workshop, long id) {
        var rows = jdbc.query("SELECT id,title,description,version,updated_at FROM tech_validation_record WHERE workshop_id=? AND id=?",
                (rs,n) -> new TechnicalDtos.Detail(rs.getString("id"),rs.getString("title"),rs.getString("description"),
                    rs.getInt("version"),rs.getTimestamp("updated_at").toInstant()), workshop,id);
        return rows.stream().findFirst().orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "记录不存在"));
    }

    @Transactional
    public TechnicalDtos.Detail create(long workshop, long actor, TechnicalDtos.Save input) {
        Long id = jdbc.queryForObject("INSERT INTO tech_validation_record(workshop_id,title,description,created_by,updated_by) VALUES (?,?,?,?,?) RETURNING id",
                Long.class, workshop,input.title().strip(),input.description()==null?"":input.description(),actor,actor);
        audit(workshop,id,actor,"CREATE");
        return detail(workshop,id);
    }

    @Transactional
    public TechnicalDtos.Detail update(long workshop, long id, long actor, TechnicalDtos.Update input) {
        int changed = jdbc.update("UPDATE tech_validation_record SET title=?,description=?,updated_by=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE workshop_id=? AND id=? AND version=?",
                input.title().strip(),input.description()==null?"":input.description(),actor,workshop,id,input.version());
        if(changed==0) {
            detail(workshop,id);
            throw new BusinessException(HttpStatus.CONFLICT,"记录已被修改，请刷新后重试");
        }
        audit(workshop,id,actor,"UPDATE");
        return detail(workshop,id);
    }

    @Transactional(readOnly=true)
    public List<TechnicalDtos.Audit> audits(long workshop,long id) {
        detail(workshop,id);
        return jdbc.query("SELECT id,record_id,action,actor_id,occurred_at FROM tech_validation_audit WHERE workshop_id=? AND record_id=? ORDER BY id",
                (rs,n)->new TechnicalDtos.Audit(rs.getString("id"),rs.getString("record_id"),rs.getString("action"),
                    rs.getString("actor_id"),rs.getTimestamp("occurred_at").toInstant()),workshop,id);
    }

    private void audit(long workshop,long id,long actor,String action) {
        jdbc.update("INSERT INTO tech_validation_audit(workshop_id,record_id,action,actor_id) VALUES (?,?,?,?)",workshop,id,action,actor);
    }
}
