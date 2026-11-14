package com.factory.mes.technical.infrastructure;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;

public interface TechnicalRecordMapper {
    @Insert("INSERT INTO tech_validation_record(workshop_id,title,description,created_by,updated_by) VALUES (#{workshop},#{title},'',1001,1001)")
    int insertForValidation(@Param("workshop") long workshop, @Param("title") String title);

    @Select("SELECT count(*) FROM tech_validation_record WHERE workshop_id=#{workshop} AND title ILIKE '%' || #{query} || '%'")
    long count(@Param("workshop") long workshop, @Param("query") String query);

    // Only fixed SQL tokens are selected. User input is never interpolated into SQL.
    @Select("""
            <script>
            SELECT id,title,description,version,updated_at FROM tech_validation_record
            WHERE workshop_id=#{workshop} AND title ILIKE '%' || #{query} || '%'
            ORDER BY
            <choose>
              <when test="sortBy == 'title'">title</when>
              <when test="sortBy == 'updatedAt'">updated_at</when>
              <otherwise>id</otherwise>
            </choose>
            <choose><when test="sortDirection == 'asc'">ASC</when><otherwise>DESC</otherwise></choose>
            <if test="sortBy != 'id'">
              , id <choose><when test="sortDirection == 'asc'">ASC</when><otherwise>DESC</otherwise></choose>
            </if>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String,Object>> list(@Param("workshop") long workshop, @Param("query") String query,
            @Param("limit") int limit, @Param("offset") long offset,
            @Param("sortBy") String sortBy, @Param("sortDirection") String sortDirection);
}
