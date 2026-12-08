package ru.hse.photochecker.typeHandler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import ru.hse.photochecker.dto.JsonText;

/** jsonb ⇄ JsonText: значение передаётся как OTHER, PostgreSQL приводит текст к jsonb сам. */
@MappedTypes(JsonText.class)
public class JsonTextTypeHandler extends BaseTypeHandler<JsonText> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, JsonText parameter, JdbcType jdbcType) throws SQLException {
        ps.setObject(i, parameter.value(), Types.OTHER);
    }

    @Override
    public JsonText getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return wrap(rs.getString(columnName));
    }

    @Override
    public JsonText getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return wrap(rs.getString(columnIndex));
    }

    @Override
    public JsonText getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return wrap(cs.getString(columnIndex));
    }

    private static JsonText wrap(String s) {
        return s == null ? null : new JsonText(s);
    }
}
