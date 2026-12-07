package ru.hse.photochecker.repository.read;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import ru.hse.photochecker.dto.AppUser;

@Mapper
public interface UserReadRepository {

    String COLUMNS = """
            id, login, full_name, password_hash, role, must_change_password, is_active AS active,
            failed_attempts, locked_until, created_at, created_by, last_login_at
            """;

    @Select("SELECT " + COLUMNS + " FROM app_user WHERE id = #{id}")
    Optional<AppUser> findById(long id);

    @Select("SELECT " + COLUMNS + " FROM app_user WHERE lower(login) = lower(#{login})")
    Optional<AppUser> findByLogin(String login);

    @Select("SELECT " + COLUMNS + " FROM app_user ORDER BY is_active DESC, lower(login)")
    List<AppUser> findAll();

    @Select("SELECT count(*) FROM app_user")
    long count();

    @Select("SELECT count(*) FROM app_user WHERE role = 'ADMIN' AND is_active")
    long countActiveAdmins();
}
