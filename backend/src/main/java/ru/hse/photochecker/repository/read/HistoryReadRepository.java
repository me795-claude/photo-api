package ru.hse.photochecker.repository.read;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.cursor.Cursor;

import java.util.List;

import ru.hse.photochecker.dto.HistoryFilter;
import ru.hse.photochecker.dto.HistoryItemDto;
import ru.hse.photochecker.dto.HistoryStatsDto;

/** История запросов для веб-интерфейса; фильтры используют индексы из V1__init.sql. */
@Mapper
public interface HistoryReadRepository {

    String WHERE = """
            <where>
              <if test="f.systemId != null">AND r.client_system_id = #{f.systemId}</if>
              <if test="f.source != null">AND r.source = #{f.source}</if>
              <if test="f.status != null">AND r.status = #{f.status}</if>
              <if test="f.overall != null">AND r.overall = #{f.overall}</if>
              <if test="f.from != null">AND r.created_at &gt;= #{f.from}</if>
              <if test="f.to != null">AND r.created_at &lt; #{f.to}</if>
            </where>
            """;

    String ITEMS = """
            SELECT r.id, r.created_at, r.client_system_id AS system_id, s.code AS system_code, s.name AS system_name,
                   r.source, r.status, r.overall, r.duration_ms, r.file_name, r.file_size, r.error_message,
                   (SELECT string_agg(t.e ->> 'test_type', ',' ORDER BY t.ord)
                      FROM jsonb_array_elements(r.checks) WITH ORDINALITY AS t(e, ord)
                     WHERE t.e ->> 'result' = 'failed') AS failed_types_csv,
                   r.photo_ref IS NOT NULL AS has_photo
            FROM check_request r LEFT JOIN client_system s ON s.id = r.client_system_id
            """;

    @Select("<script>" + ITEMS + WHERE + " ORDER BY r.created_at DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<HistoryItemDto> find(@Param("f") HistoryFilter filter, @Param("limit") int limit, @Param("offset") long offset);

    @Select("<script>SELECT count(*) FROM check_request r " + WHERE + "</script>")
    long count(@Param("f") HistoryFilter filter);

    @Select("<script>" + """
            SELECT count(*) AS total,
                   count(*) FILTER (WHERE r.overall = 'successed') AS successed,
                   count(*) FILTER (WHERE r.overall = 'failed') AS failed,
                   count(*) FILTER (WHERE r.status = 'ERROR') AS errors,
                   round(avg(r.duration_ms) FILTER (WHERE r.status = 'SUCCESS'))::bigint AS avg_duration_ms
            FROM check_request r
            """ + WHERE + "</script>")
    HistoryStatsDto stats(@Param("f") HistoryFilter filter);

    /** Для выгрузки: построчно, без загрузки всей выборки в память. */
    @Select("<script>" + ITEMS + WHERE + " ORDER BY r.created_at DESC LIMIT #{limit}</script>")
    @Options(fetchSize = 500)
    Cursor<HistoryItemDto> stream(@Param("f") HistoryFilter filter, @Param("limit") int limit);
}
